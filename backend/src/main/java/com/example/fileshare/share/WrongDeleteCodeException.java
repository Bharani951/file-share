package com.example.fileshare.share;

/** The X-Delete-Code header doesn't match this file. → 403 */
public class WrongDeleteCodeException extends RuntimeException {

    public WrongDeleteCodeException() {
        super("That code doesn't match this file, so nothing was deleted.");
    }
}