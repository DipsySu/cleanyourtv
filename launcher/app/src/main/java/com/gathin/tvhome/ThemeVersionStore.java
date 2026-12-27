package com.gathin.tvhome;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Stable identity for installed theme files, independent of ZIP metadata and entry order. */
final class ThemeVersionStore {
    private ThemeVersionStore() { }

    static String digest(File directory) throws IOException {
        if (directory == null || !directory.isDirectory()) throw new IOException("theme directory is missing");
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IOException("SHA-256 unavailable", impossible); }
        ArrayList<File> files = new ArrayList<>();
        collect(directory, directory, files);
        files.sort(Comparator.comparing(file -> relative(directory, file)));
        byte[] buffer = new byte[8192];
        for (File file : files) {
            byte[] name = relative(directory, file).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            updateLength(digest, name.length); digest.update(name); updateLength(digest, file.length());
            try (FileInputStream input = new FileInputStream(file)) {
                for (int read; (read = input.read(buffer)) != -1;) digest.update(buffer, 0, read);
            }
        }
        return hex(digest.digest());
    }

    static List<File> directories(File idDirectory) {
        File[] children = idDirectory == null ? null : idDirectory.listFiles(File::isDirectory);
        return children == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(children));
    }

    private static void collect(File root, File directory, List<File> files) throws IOException {
        File[] children = directory.listFiles();
        if (children == null) throw new IOException("cannot read theme directory");
        for (File child : children) {
            if (!child.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator))
                throw new IOException("theme file escapes directory");
            if (child.isDirectory()) collect(root, child, files);
            else if (child.isFile()) {
                files.add(child);
            } else throw new IOException("theme contains an unsupported file");
        }
    }

    private static String relative(File root, File file) {
        try { return root.getCanonicalFile().toPath().relativize(file.getCanonicalFile().toPath()).toString().replace(File.separatorChar, '/'); }
        catch (IOException badPath) { throw new IllegalArgumentException(badPath); }
    }

    private static void updateLength(MessageDigest digest, long value) {
        for (int shift = 56; shift >= 0; shift -= 8) digest.update((byte) (value >>> shift));
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return out.toString();
    }
}
