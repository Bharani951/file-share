package com.example.fileshare.share;

import com.example.fileshare.config.AppProperties;
import com.example.fileshare.share.dto.ShareInfoResponse;
import com.example.fileshare.share.dto.UploadResponse;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** Turns HTTP into service calls and results into HTTP. No business rules here. */
@RestController
@RequestMapping("/api/files")
public class ShareController {

    private final ShareService shares;
    private final AppProperties app;
    private final Clock clock;

    public ShareController(ShareService shares, AppProperties app, Clock clock) {
        this.shares = shares;
        this.app = app;
        this.clock = clock;
    }

    /** multipart/form-data: a "file" part plus two text fields. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "1d") String expiry,
            @RequestParam(defaultValue = "5") String maxDownloads) throws IOException {

        ShareService.Uploaded uploaded = shares.upload(file, expiry, maxDownloads);
        Share share = uploaded.share();
        return ResponseEntity
                .created(URI.create("/api/files/" + share.getCode())) // 201 + Location header
                .body(UploadResponse.from(share, uploaded.deleteCode(), app.frontendOrigin()));
    }

    @GetMapping("/{code}")
    public ShareInfoResponse info(@PathVariable String code) {
        return ShareInfoResponse.from(shares.info(code), clock.instant());
    }

    @GetMapping("/{code}/download")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable String code) {
        ShareService.Download download = shares.download(code); // counts it, or throws 404/410
        Share share = download.share();

        // Copies GridFS → network in small pieces. A 100 MB file never sits in memory.
        StreamingResponseBody body = out -> {
            try (InputStream in = download.content().getInputStream()) {
                in.transferTo(out);
            }
        };

        return ResponseEntity.ok()
                // The type Tika detected at upload, never what the uploader's browser claimed
                .contentType(MediaType.parseMediaType(share.getContentType()))
                .contentLength(share.getSizeBytes())
                // "attachment" = save it, don't open it in the browser
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(share.getOriginalName(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                // Don't let the browser guess another type from the content ("MIME sniffing")
                .header("X-Content-Type-Options", "nosniff")
                // Even if it were opened, run nothing: no scripts, no forms
                .header("Content-Security-Policy", "sandbox")
                .cacheControl(CacheControl.noStore())
                .body(body);
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT) // 204: done, nothing to send back
    public void delete(@PathVariable String code, @RequestHeader("X-Delete-Code") String deleteCode) {
        shares.delete(code, deleteCode);
    }
}