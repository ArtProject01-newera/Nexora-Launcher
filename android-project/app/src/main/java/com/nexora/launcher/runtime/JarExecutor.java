package com.nexora.launcher.runtime;

import android.content.Context;

import com.nexora.launcher.launch.LaunchConfig;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Executes a user-selected JAR file using a compatible installed Java runtime.
 * Uses explicit ProcessBuilder argument arrays (no shell interpolation), sets proper
 * JAVA_HOME / LD_LIBRARY_PATH / TMPDIR, streams stdout/stderr, and returns honest errors.
 */
public final class JarExecutor {

    public static class ExecutionResult {
        public final boolean started;
        public final int exitCode;
        public final String output;
        public final String error;

        public ExecutionResult(boolean started, int exitCode, String output, String error) {
            this.started = started;
            this.exitCode = exitCode;
            this.output = output;
            this.error = error;
        }
    }

    public interface OutputListener {
        void onLine(String line);
    }

    private JarExecutor() {}

    public static ExecutionResult executeJar(
            Context context,
            JavaRuntimeManager.RuntimeEntry runtime,
            File jarFile,
            String customJvmArgs,
            String programArgs,
            int timeoutSeconds,
            AtomicBoolean cancelled,
            OutputListener listener
    ) {
        if (runtime == null || !runtime.complete || !runtime.compatibleWithDevice) {
            return new ExecutionResult(false, -1, "", "Selected runtime is missing or incompatible with this device.");
        }
        RuntimeArchiveUtils.JarInfo info = RuntimeArchiveUtils.inspectJarManifest(jarFile);
        if (!info.validJar) {
            return new ExecutionResult(false, -1, "", info.error != null ? info.error : "Invalid JAR file.");
        }
        if (info.mainClass == null || info.mainClass.trim().isEmpty()) {
            return new ExecutionResult(false, -1, "",
                    "JAR manifest does not define a Main-Class attribute. Choose an executable JAR.");
        }

        File javaBin = new File(runtime.directory, "bin/java");
        if (!javaBin.exists()) {
            return new ExecutionResult(false, -1, "", "bin/java not found in " + runtime.displayName + ".");
        }
        //noinspection ResultOfMethodCallIgnored
        javaBin.setExecutable(true, false);

        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(context);
        List<String> cmd = new ArrayList<>();
        cmd.add(javaBin.getAbsolutePath());
        cmd.add("-Djava.io.tmpdir=" + context.getCacheDir().getAbsolutePath());
        cmd.add("-Djava.awt.headless=true");

        String cleanedJvm = LaunchConfig.sanitizeJvmArgs(customJvmArgs);
        if (!cleanedJvm.isEmpty()) {
            for (String tok : cleanedJvm.split("\\s+")) {
                if (!tok.isEmpty()) cmd.add(tok);
            }
        }
        cmd.add("-jar");
        cmd.add(jarFile.getAbsolutePath());

        String cleanedArgs = LaunchConfig.sanitizeJvmArgs(programArgs);
        if (!cleanedArgs.isEmpty()) {
            for (String tok : cleanedArgs.split("\\s+")) {
                if (!tok.isEmpty()) cmd.add(tok);
            }
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(jarFile.getParentFile() != null ? jarFile.getParentFile() : context.getFilesDir());
        pb.redirectErrorStream(true);

        Map<String, String> env = pb.environment();
        String jrePath = runtime.directory.getAbsolutePath();
        String vmDir = jrePath + "/" + (caps.is64Bit ? "lib/server" : "lib/client");
        String legacyVmDir = jrePath + "/lib/" + (caps.is64Bit ? "aarch64/server" : "aarch32/client");
        String legacyJliDir = jrePath + "/lib/" + (caps.is64Bit ? "aarch64/jli" : "aarch32/jli");
        env.put("JAVA_HOME", jrePath);
        env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
        env.put("PATH", jrePath + "/bin:/system/bin");
        env.put("LD_LIBRARY_PATH", jrePath + "/lib:" + vmDir + ":" + legacyVmDir + ":" + legacyJliDir
                + ":/system/lib" + (caps.is64Bit ? "64" : ""));

        StringBuilder out = new StringBuilder();
        Process proc = null;
        try {
            proc = pb.start();
            final Process activeProc = proc;
            final int maxOutputChars = 32000;
            final AtomicBoolean timedOut = new AtomicBoolean(false);

            Thread readerThread = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(activeProc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (out.length() < maxOutputChars) {
                            out.append(line).append('\n');
                        }
                        if (listener != null) listener.onLine(line);
                    }
                } catch (IOException ignored) {
                    // Stream closed on process termination
                }
            }, "nexora-jar-out");
            readerThread.start();

            long deadline = System.currentTimeMillis() + Math.max(5, timeoutSeconds) * 1000L;
            while (true) {
                if (cancelled != null && cancelled.get()) {
                    proc.destroy();
                    return new ExecutionResult(true, -2, out.toString(), "Execution cancelled by user.");
                }
                if (System.currentTimeMillis() > deadline) {
                    timedOut.set(true);
                    proc.destroy();
                    break;
                }
                try {
                    int code = proc.exitValue();
                    readerThread.join(1000L);
                    return new ExecutionResult(true, code, out.toString(),
                            code == 0 ? null : "Process exited with code " + code);
                } catch (IllegalThreadStateException stillRunning) {
                    Thread.sleep(150L);
                }
            }
            readerThread.join(1000L);
            if (timedOut.get()) {
                return new ExecutionResult(true, -3, out.toString(),
                        "Timed out after " + timeoutSeconds + " seconds.");
            }
            return new ExecutionResult(true, proc.waitFor(), out.toString(), null);
        } catch (IOException e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            if (msg.contains("Permission denied") || msg.contains("error=13")) {
                msg += "\n\nAndroid may restrict executing binaries directly from app data on this OS version. "
                        + "A native JNI JVM bridge (libpojavexec.so) is required for in-process execution.";
            }
            return new ExecutionResult(false, -1, out.toString(), "Failed to start Java runtime: " + msg);
        } catch (InterruptedException e) {
            if (proc != null) proc.destroy();
            Thread.currentThread().interrupt();
            return new ExecutionResult(false, -1, out.toString(), "Execution interrupted.");
        }
    }
}
