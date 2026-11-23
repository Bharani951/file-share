package com.example.fileshare.share;

/** The file is over app.max-file-size. → 413 */
public class FileTooLargeException extends RuntimeException {

    public FileTooLargeException(String message) {
        super(message);
    }
}