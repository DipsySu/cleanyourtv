package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

public class ThemeVersionStoreTest {
    @Test public void identityIsStableAcrossCreationOrder() throws Exception {
        File first = Files.createTempDirectory("theme-one").toFile(), second = Files.createTempDirectory("theme-two").toFile();
        try {
            write(first, "config.json", "{}"); write(first, "wallpapers/a.jpg", "one");
            write(second, "wallpapers/a.jpg", "one"); write(second, "config.json", "{}");
            assertEquals(ThemeVersionStore.digest(first), ThemeVersionStore.digest(second));
        } finally { delete(first); delete(second); }
    }
    @Test public void identityChangesForContentAndPath() throws Exception {
        File first = Files.createTempDirectory("theme-one").toFile(), second = Files.createTempDirectory("theme-two").toFile();
        try {
            write(first, "config.json", "{}"); write(second, "config.json", "{ }");
            assertNotEquals(ThemeVersionStore.digest(first), ThemeVersionStore.digest(second));
            write(second, "config.json", "{}"); write(second, "preview.jpg", "same bytes in another path");
            assertNotEquals(ThemeVersionStore.digest(first), ThemeVersionStore.digest(second));
        } finally { delete(first); delete(second); }
    }
    private static void write(File root, String name, String content) throws Exception {
        File file = new File(root, name), parent = file.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new AssertionError("cannot create test folder");
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
    private static void delete(File file) { File[] children = file.listFiles(); if (children != null) for (File child : children) delete(child); file.delete(); }
}
