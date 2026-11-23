package com.example.fileshare.share;

import com.example.fileshare.config.AppProperties;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import org.apache.tika.Tika;
import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Component;

/**
 * Decides whether a file may be shared by reading its CONTENT, never trusting its name.
 *
 * Step 1: the name's extension must be on the allowlist (pdf, jpg, png, ...).
 * Step 2: Apache Tika reads the first bytes ("magic bytes") and says what the file really is.
 *         That must match the extension. A program renamed to cv.pdf is caught here.
 * Step 3: Word, Excel and PowerPoint files are ZIP archives inside. Tika (tika-core) only sees
 *         "a ZIP", so we look inside for the part every real Office file has.
 */
@Component
public class FileTypeChecker {

    static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    /** Extension → the content type the file must really be. */
    private static final Map<String, String> KNOWN = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp",
            "docx", DOCX,
            "xlsx", XLSX,
            "pptx", PPTX,
            "txt", "text/plain");

    /** What Tika may call a ZIP-based file when it only reads the first bytes. */
    private static final Set<String> ZIP_FAMILY = Set.of(
            "application/zip", "application/x-zip-compressed", "application/x-tika-ooxml", DOCX, XLSX, PPTX);

    /** The part every real Office file contains. A plain ZIP renamed to .docx doesn't have it. */
    private static final Map<String, String> OFFICE_MAIN_PART = Map.of(
            "docx", "word/document.xml",
            "xlsx", "xl/workbook.xml",
            "pptx", "ppt/presentation.xml");

    private final Tika tika = new Tika(); // thread-safe, create once
    private final Set<String> allowed;

    public FileTypeChecker(AppProperties app) {
        // Only extensions we know how to check can be switched on in application.properties.
        this.allowed = app.allowedExtensions().stream()
                .map(extension -> extension.trim().toLowerCase(Locale.ROOT))
                .filter(KNOWN::containsKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Returns the content type to store with the file, or throws FileRejectedException. */
    public String check(InputStreamSource file, String fileName) throws IOException {
        String extension = FileNames.extension(fileName);
        if (!allowed.contains(extension)) {
            throw new FileRejectedException(fileName, extension.isEmpty()
                    ? "Files without an extension can't be shared."
                    : "Files ending in ." + extension + " can't be shared.");
        }
        String expected = KNOWN.get(extension);
        String claimed = extension.toUpperCase(Locale.ROOT);

        // Detect from the CONTENT only: we deliberately don't pass the file name to Tika.
        String detected;
        try (InputStream in = new BufferedInputStream(file.getInputStream())) { // Tika needs mark/reset
            detected = baseType(tika.detect(in));
        }

        if (OFFICE_MAIN_PART.containsKey(extension)) {
            if (!ZIP_FAMILY.contains(detected)) {
                throw mismatch(fileName, claimed, describe(detected));
            }
            String problem = officeProblem(file, extension);
            if (problem != null) {
                throw mismatch(fileName, claimed, problem);
            }
            return expected;
        }

        if (!detected.equals(expected)) {
            throw mismatch(fileName, claimed, describe(detected));
        }
        return expected;
    }

    /** null if it's a real Office file of this kind; otherwise what it really is. */
    private static String officeProblem(InputStreamSource file, String extension) throws IOException {
        // java.util.zip.ZipFile reads only the ZIP's table of contents (it doesn't unpack anything),
        // but it needs a real file on disk, so we copy the upload to a temporary file first.
        Path copy = Files.createTempFile("fileshare-check-", ".zip");
        try {
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, copy, StandardCopyOption.REPLACE_EXISTING);
            }
            try (ZipFile zip = new ZipFile(copy.toFile())) {
                if (zip.getEntry("[Content_Types].xml") == null
                        || zip.getEntry(OFFICE_MAIN_PART.get(extension)) == null) {
                    return "a ZIP archive";
                }
                if (zip.stream().anyMatch(entry -> entry.getName().endsWith("vbaProject.bin"))) {
                    return "an Office file with macros (code that can run)";
                }
                return null;
            } catch (ZipException e) {
                return "a damaged ZIP archive";
            }
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    private static FileRejectedException mismatch(String fileName, String claimed, String actual) {
        return new FileRejectedException(fileName, "Its name says " + claimed + ", but its content is " + actual + ".");
    }

    /** "text/plain; charset=UTF-8" → "text/plain" */
    private static String baseType(String type) {
        return type.split(";")[0].trim().toLowerCase(Locale.ROOT);
    }

    private static String describe(String type) {
        return switch (type) {
            case "application/x-msdownload", "application/x-dosexec", "application/x-msdos-program",
                 "application/x-ms-installer" -> "a Windows program";
            case "application/x-executable", "application/x-elf", "application/x-sharedlib",
                 "application/x-mach-o-executable" -> "a program";
            case "text/html", "application/xhtml+xml" -> "a web page (HTML)";
            case "image/svg+xml" -> "an SVG image, which can contain scripts";
            case "application/javascript", "text/javascript", "application/x-javascript" -> "JavaScript code";
            case "application/zip", "application/x-zip-compressed" -> "a ZIP archive";
            case "application/pdf" -> "a PDF";
            case "image/jpeg" -> "a JPEG image";
            case "image/png" -> "a PNG image";
            case "image/webp" -> "a WebP image";
            case "text/plain" -> "plain text";
            case "application/octet-stream" -> "unrecognised binary data";
            default -> "something else (" + type + ")";
        };
    }
}