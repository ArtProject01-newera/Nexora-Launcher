package com.nexora.launcher.tasks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Atomic JSON persistence for TaskManager records.
 * On load, any interrupted in-flight tasks are safely restored to PAUSED (if resumable)
 * or FAILED (if non-resumable) so users never see stuck spinners after app restart.
 */
public class TaskStore {

    private static final int SCHEMA_VERSION = 1;

    private final File storeFile;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public TaskStore(File storeFile) {
        this.storeFile = storeFile;
    }

    public synchronized List<TaskItem> loadAndRecover() {
        List<TaskItem> list = new ArrayList<>();
        if (storeFile == null || !storeFile.exists() || !storeFile.isFile()) {
            return list;
        }
        boolean mutated = false;
        try (FileInputStream fis = new FileInputStream(storeFile);
             InputStreamReader reader = new InputStreamReader(fis, StandardCharsets.UTF_8)) {
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            if (root != null && root.has("tasks") && root.get("tasks").isJsonArray()) {
                JsonArray arr = root.getAsJsonArray("tasks");
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    TaskItem item = TaskItem.fromJson(el.getAsJsonObject());
                    if (item == null || item.id.isEmpty()) continue;
                    if (item.isActive()) {
                        mutated = true;
                        item.speedBytesPerSec = 0L;
                        item.updatedAtMs = System.currentTimeMillis();
                        if (item.resumable) {
                            item.status = TaskItem.TaskStatus.PAUSED;
                            item.verifyStatus = "Interrupted — ready to resume";
                        } else {
                            item.status = TaskItem.TaskStatus.FAILED;
                            item.errorMessage = "Interrupted when launcher closed. Tap Retry to restart.";
                            item.verifyStatus = "Interrupted";
                        }
                    }
                    list.add(item);
                }
            }
        } catch (Exception ignored) {
            // Corrupt tasks.json should never crash launcher startup
            return new ArrayList<>();
        }
        if (mutated) {
            saveAll(list);
        }
        return list;
    }

    public synchronized void saveAll(List<TaskItem> tasks) {
        if (storeFile == null) return;
        File parent = storeFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        JsonArray arr = new JsonArray();
        if (tasks != null) {
            for (TaskItem item : tasks) {
                if (item != null) {
                    arr.add(item.toJson());
                }
            }
        }
        root.add("tasks", arr);

        File tmp = new File(parent, storeFile.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp);
             OutputStreamWriter writer = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
            gson.toJson(root, writer);
            writer.flush();
            fos.getFD().sync();
        } catch (IOException ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }

        if (storeFile.exists() && !storeFile.delete()) {
            // Fallback copy if rename cannot replace directly
            copyFileAndDeleteSource(tmp, storeFile);
            return;
        }
        if (!tmp.renameTo(storeFile)) {
            copyFileAndDeleteSource(tmp, storeFile);
        }
    }

    private void copyFileAndDeleteSource(File src, File dst) {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.getFD().sync();
        } catch (IOException ignored) {
            // Keep existing file if copy fails
        } finally {
            //noinspection ResultOfMethodCallIgnored
            src.delete();
        }
    }
}
