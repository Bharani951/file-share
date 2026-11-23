package com.example.fileshare.share;

/** The file's real content is not an allowed type, or doesn't match its name. → 415 */
public class FileRejectedException extends RuntimeException {

    private final String fileName;

    public FileRejectedException(String fileName, String reason) {
        super(reason);
        this.fileName = fileName;
    }

    public String getFileName() {
        return fileName;
    }
}