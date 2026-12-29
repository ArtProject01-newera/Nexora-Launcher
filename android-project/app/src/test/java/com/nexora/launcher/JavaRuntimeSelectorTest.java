package com.nexora.launcher;

import com.nexora.launcher.runtime.JavaRuntimeManager;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class JavaRuntimeSelectorTest {

    @Test
    public void recommendsCorrectJavaForMinecraftVersions() {
        assertEquals(8, JavaRuntimeManager.recommendJavaMajor("1.12.2"));
        assertEquals(8, JavaRuntimeManager.recommendJavaMajor("1.16.5"));
        assertEquals(17, JavaRuntimeManager.recommendJavaMajor("1.17.1"));
        assertEquals(17, JavaRuntimeManager.recommendJavaMajor("1.20.4"));
        assertEquals(21, JavaRuntimeManager.recommendJavaMajor("1.20.5"));
        assertEquals(21, JavaRuntimeManager.recommendJavaMajor("1.21.4"));
    }

    @Test
    public void enforcesHonestAbiSupportMatrix() {
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(8, "arm64-v8a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(17, "arm64-v8a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(21, "arm64-v8a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(25, "arm64-v8a"));

        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(8, "armeabi-v7a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(17, "armeabi-v7a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(21, "armeabi-v7a"));
        assertTrue(JavaRuntimeManager.isJavaSupportedOnAbi(25, "armeabi-v7a"));
        assertFalse(JavaRuntimeManager.isJavaSupportedOnAbi(21, "x86"));
    }
}
