package com.nexora.launcher;

import com.google.gson.JsonObject;
import com.nexora.launcher.tasks.TaskItem;
import com.nexora.launcher.tasks.TaskStore;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class TaskManagerTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void taskItemJsonRoundTripsSha1DetailsAndPayload() {
        TaskItem original = new TaskItem();
        original.id = "mc_1.7.8";
        original.type = TaskItem.TaskType.MINECRAFT_INSTALL;
        original.title = "Minecraft 1.7.8";
        original.fileName = "jinput-2.0.5.jar";
        original.status = TaskItem.TaskStatus.FAILED;
        original.progressPercent = 42;
        original.bytesDownloaded = 1024L;
        original.totalBytes = 2048L;
        original.speedBytesPerSec = 512L;
        original.verifyStatus = "SHA-1 Mismatch";
        original.errorMessage = "SHA-1 verification failed for jinput-2.0.5.jar";
        original.failedFileName = "jinput-2.0.5.jar";
        original.expectedHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        original.actualHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        original.technicalDetail = "Corrupt temp file deleted.";
        original.payloadJson = "{\"versionId\":\"1.7.8\",\"versionUrl\":\"https://piston-meta.mojang.com/1.7.8.json\"}";
        original.attempts = 3;
        original.resumable = true;
        original.createdAtMs = 1000L;
        original.updatedAtMs = 2000L;

        JsonObject json = original.toJson();
        TaskItem restored = TaskItem.fromJson(json);

        assertNotNull(restored);
        assertEquals(original.id, restored.id);
        assertEquals(TaskItem.TaskType.MINECRAFT_INSTALL, restored.type);
        assertEquals(TaskItem.TaskStatus.FAILED, restored.status);
        assertEquals(42, restored.progressPercent);
        assertEquals("jinput-2.0.5.jar", restored.failedFileName);
        assertEquals(original.expectedHash, restored.expectedHash);
        assertEquals(original.actualHash, restored.actualHash);
        assertEquals(3, restored.attempts);
        assertTrue(restored.canRetry());
        assertFalse(restored.canPause());
        assertTrue(restored.canRemove());
        assertTrue(restored.hasErrorOrSha1Details());
    }

    @Test
    public void taskStoreRecoversInterruptedTasksOnRestart() {
        File storeFile = new File(tmp.getRoot(), "tasks/tasks.json");
        TaskStore store = new TaskStore(storeFile);

        TaskItem activeMc = new TaskItem();
        activeMc.id = "mc_1.21.4";
        activeMc.type = TaskItem.TaskType.MINECRAFT_INSTALL;
        activeMc.title = "Minecraft 1.21.4";
        activeMc.status = TaskItem.TaskStatus.DOWNLOADING;
        activeMc.progressPercent = 65;
        activeMc.speedBytesPerSec = 420000L;
        activeMc.resumable = true;

        TaskItem activeImport = new TaskItem();
        activeImport.id = "file_import_1";
        activeImport.type = TaskItem.TaskType.FILE_IMPORT;
        activeImport.title = "Import Mods";
        activeImport.status = TaskItem.TaskStatus.INSTALLING;
        activeImport.resumable = false;

        TaskItem completed = new TaskItem();
        completed.id = "mod_sodium";
        completed.type = TaskItem.TaskType.MOD_DOWNLOAD;
        completed.title = "Sodium";
        completed.status = TaskItem.TaskStatus.COMPLETED;
        completed.progressPercent = 100;

        store.saveAll(Arrays.asList(activeMc, activeImport, completed));
        List<TaskItem> recovered = store.loadAndRecover();

        assertEquals(3, recovered.size());
        assertEquals(TaskItem.TaskStatus.PAUSED, recovered.get(0).status);
        assertEquals(65, recovered.get(0).progressPercent);
        assertEquals(0L, recovered.get(0).speedBytesPerSec);
        assertTrue(recovered.get(0).canResume());

        assertEquals(TaskItem.TaskStatus.FAILED, recovered.get(1).status);
        assertFalse(recovered.get(1).errorMessage.isEmpty());

        assertEquals(TaskItem.TaskStatus.COMPLETED, recovered.get(2).status);
        assertEquals(100, recovered.get(2).progressPercent);
    }

    @Test
    public void handlesEmptyStoreAndByteFormattingSafely() {
        File missing = new File(tmp.getRoot(), "does-not-exist.json");
        TaskStore store = new TaskStore(missing);
        List<TaskItem> loaded = store.loadAndRecover();
        assertEquals(new ArrayList<TaskItem>(), loaded);

        assertEquals("—", TaskItem.formatBytes(-1L));
        assertEquals("512 B", TaskItem.formatBytes(512L));
        assertEquals("1.0 KB", TaskItem.formatBytes(1024L));
        assertEquals("1.00 MB", TaskItem.formatBytes(1024L * 1024L));
        assertEquals("", TaskItem.formatSpeed(0L));
        assertEquals("2.0 KB/s", TaskItem.formatSpeed(2048L));
    }
}
