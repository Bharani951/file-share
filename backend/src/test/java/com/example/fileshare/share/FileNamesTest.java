package com.example.fileshare.share;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FileNamesTest {

    @Test
    void dropsFolderPathsAndControlCharacters() {
        assertThat(FileNames.clean("../../evil\r\n.txt")).isEqualTo("evil.txt");
        assertThat(FileNames.clean("C:\\Users\\me\\report.pdf")).isEqualTo("report.pdf");
        assertThat(FileNames.clean("say \"hi\".txt")).isEqualTo("say hi.txt");
    }

    @Test
    void emptyOrMissingNamesBecomeFile() {
        assertThat(FileNames.clean(null)).isEqualTo("file");
        assertThat(FileNames.clean("..")).isEqualTo("file");
    }

    @Test
    void longNamesAreCutButKeepTheirExtension() {
        String cleaned = FileNames.clean("a".repeat(300) + ".pdf");
        assertThat(cleaned).hasSize(200).endsWith(".pdf");
    }

    @Test
    void extensionIsLowerCase() {
        assertThat(FileNames.extension("Q3-Report.PDF")).isEqualTo("pdf");
        assertThat(FileNames.extension("README")).isEmpty();
    }
}