package com.example.fileshare.share;

import java.util.Locale;

/** Makes an uploaded file's name safe to store and to send back in a header. */
public final class FileNames {

    private static final int MAX_LENGTH = 200;

    private FileNames() {
    }

    public static String clean(String original) {
        String name = original == null ? "" : original;

        // Keep only the last part of a path: "../../secret.txt" or "C:\\Users\\me\\a.txt" → "secret.txt", "a.txt"
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(slash + 1);

        // No control characters (a "\r\n" in a header could inject a fake header) and no double quotes
        name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();

        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "file";
        }
        if (name.length() > MAX_LENGTH) {
            String extension = extension(name);
            name = extension.isEmpty()
                    ? name.substring(0, MAX_LENGTH)
                    : name.substring(0, MAX_LENGTH - extension.length() - 1) + "." + extension;
        }
        return name;
    }

    /** "Q3-Report.PDF" → "pdf". No dot, or an odd 11+ character "extension" → "". */
    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1 || name.length() - dot - 1 > 10) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}