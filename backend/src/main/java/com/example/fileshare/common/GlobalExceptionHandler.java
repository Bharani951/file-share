package com.example.fileshare.common;

import com.example.fileshare.config.AppProperties;
import com.example.fileshare.share.BadUploadException;
import com.example.fileshare.share.FileRejectedException;
import com.example.fileshare.share.FileTooLargeException;
import com.example.fileshare.share.ShareGoneException;
import com.example.fileshare.share.ShareNotFoundException;
import com.example.fileshare.share.StorageFullException;
import com.example.fileshare.share.WrongDeleteCodeException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/** Turns exceptions thrown anywhere into clean JSON errors (Problem Details, RFC 9457). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private final AppProperties app;

    public GlobalExceptionHandler(AppProperties app) {
        this.app = app;
    }

    @ExceptionHandler(ShareNotFoundException.class)
    public ProblemDetail notFound(ShareNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Link not found", e.getMessage());
    }

    @ExceptionHandler(ShareGoneException.class)
    public ProblemDetail gone(ShareGoneException e) {
        return problem(HttpStatus.GONE, "Link expired", e.getMessage());
    }

    @ExceptionHandler(FileRejectedException.class)
    public ProblemDetail rejected(FileRejectedException e) {
        ProblemDetail problem = problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "File type not allowed", e.getMessage());
        problem.setProperty("fileName", e.getFileName()); // the frontend shows "setup.pdf can't be shared"
        return problem;
    }

    @ExceptionHandler(FileTooLargeException.class)
    public ProblemDetail tooLarge(FileTooLargeException e) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "File too large", e.getMessage());
    }

    /** Thrown by Spring itself, before our controller runs, when the upload is over the limit. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail tooLargeForSpring(MaxUploadSizeExceededException e) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "File too large",
                "The limit is " + app.maxFileSize().toMegabytes() + " MB per file.");
    }

    @ExceptionHandler(StorageFullException.class)
    public ProblemDetail storageFull(StorageFullException e) {
        return problem(HttpStatus.INSUFFICIENT_STORAGE, "Storage is full", e.getMessage());
    }

    @ExceptionHandler(WrongDeleteCodeException.class)
    public ProblemDetail wrongCode(WrongDeleteCodeException e) {
        return problem(HttpStatus.FORBIDDEN, "Wrong delete code", e.getMessage());
    }

    @ExceptionHandler(BadUploadException.class)
    public ProblemDetail badUpload(BadUploadException e) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid upload", e.getMessage());
    }

    /** No "file" part, no X-Delete-Code header, ... */
    @ExceptionHandler({MissingServletRequestPartException.class, MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class})
    public ProblemDetail missing(Exception e) {
        return problem(HttpStatus.BAD_REQUEST, "Missing input", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}