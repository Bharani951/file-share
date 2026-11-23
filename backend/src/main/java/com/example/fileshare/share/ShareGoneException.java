package com.example.fileshare.share;

/** The link existed, but its time or downloads ran out, or it was deleted. → 410 Gone */
public class ShareGoneException extends RuntimeException {

    public ShareGoneException(String code) {
        super("The link '" + code + "' has expired and the file was deleted");
    }
}