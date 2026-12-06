package com.example.fileshare.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.fileshare.config.AppProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.unit.DataSize;

/** Unit tests with tiny hand-made files: no Spring, no database. */
class FileTypeCheckerTest {

    private final FileTypeChecker checker = new FileTypeChecker(new AppProperties(
            "http://localhost:3000", DataSize.ofMegabytes(100), DataSize.ofMegabytes(400),
            List.of("pdf", "jpg", "jpeg", "png", "webp", "docx", "xlsx", "pptx", "txt"), Duration.ofHours(1)));

    @Test
    void acceptsARealPdf() throws IOException {
        byte[] pdf = "%PDF-1.7\n%\u00e2\u00e3\u00cf\u00d3\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(checker.check(new ByteArrayResource(pdf), "report.pdf")).isEqualTo("application/pdf");
    }

    @Test
    void acceptsARealPng() throws IOException {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R', 0, 0, 0, 1};
        assertThat(checker.check(new ByteArrayResource(png), "photo.png")).isEqualTo("image/png");
    }

    @Test
    void acceptsPlainText() throws IOException {
        byte[] text = "Meeting notes\n- ship P03\n".getBytes(StandardCharsets.UTF_8);
        assertThat(checker.check(new ByteArrayResource(text), "notes.txt")).isEqualTo("text/plain");
    }

    @Test
    void rejectsAWindowsProgramRenamedToPdf() {
        assertThatThrownBy(() -> checker.check(new ByteArrayResource(windowsProgram()), "setup.pdf"))
                .isInstanceOf(FileRejectedException.class)
                .hasMessageStartingWith("Its name says PDF, but its content is");
    }

    @Test
    void rejectsAWebPageRenamedToTxt() {
        byte[] html = "<!DOCTYPE html>\n<html><head><script>alert(1)</script></head><body></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> checker.check(new ByteArrayResource(html), "page.txt"))
                .isInstanceOf(FileRejectedException.class)
                .hasMessageContaining("Its name says TXT");
    }

    @Test
    void acceptsARealWordFile() throws IOException {
        byte[] docx = zip("[Content_Types].xml", "_rels/.rels", "word/document.xml");
        assertThat(checker.check(new ByteArrayResource(docx), "letter.docx")).isEqualTo(FileTypeChecker.DOCX);
    }

    @Test
    void rejectsAPlainZipRenamedToDocx() throws IOException {
        byte[] zip = zip("photos/one.jpg", "photos/two.jpg");
        assertThatThrownBy(() -> checker.check(new ByteArrayResource(zip), "letter.docx"))
                .isInstanceOf(FileRejectedException.class)
                .hasMessage("Its name says DOCX, but its content is a ZIP archive.");
    }

    @Test
    void rejectsOfficeFilesWithMacros() throws IOException {
        byte[] docm = zip("[Content_Types].xml", "word/document.xml", "word/vbaProject.bin");
        assertThatThrownBy(() -> checker.check(new ByteArrayResource(docm), "letter.docx"))
                .isInstanceOf(FileRejectedException.class)
                .hasMessageContaining("macros");
    }

    @Test
    void rejectsExtensionsThatAreNotAllowed() {
        assertThatThrownBy(() -> checker.check(new ByteArrayResource(new byte[] {1, 2, 3}), "archive.zip"))
                .isInstanceOf(FileRejectedException.class)
                .hasMessage("Files ending in .zip can't be shared.");
    }

    /** The first bytes of a real Windows .exe: "MZ", a pointer at 0x3C, and "PE\0\0" where it points. */
    private static byte[] windowsProgram() {
        byte[] exe = new byte[512];
        exe[0] = 'M';
        exe[1] = 'Z';
        exe[0x3C] = (byte) 0x80; // the PE header starts at byte 128
        byte[] stub = "This program cannot be run in DOS mode.".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(stub, 0, exe, 0x4E, stub.length);
        exe[0x80] = 'P';
        exe[0x81] = 'E';
        return exe;
    }

    private static byte[] zip(String... entryNames) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : entryNames) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write("<x/>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}