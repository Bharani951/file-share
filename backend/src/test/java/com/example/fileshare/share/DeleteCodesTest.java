package com.example.fileshare.share;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DeleteCodesTest {

    private final DeleteCodes deleteCodes = new DeleteCodes();

    @Test
    void looksLikeThreeGroupsOfFour() {
        assertThat(deleteCodes.generate()).matches("[A-HJKMNP-Z2-9]{4}-[A-HJKMNP-Z2-9]{4}-[A-HJKMNP-Z2-9]{4}");
    }

    @Test
    void theRightCodeMatchesItsHashEvenTypedLoosely() {
        String code = deleteCodes.generate();
        String hash = deleteCodes.hash(code);

        assertThat(hash).hasSize(64).doesNotContain(code); // a SHA-256 hex string, not the code
        assertThat(deleteCodes.matches(code, hash)).isTrue();
        assertThat(deleteCodes.matches(code.toLowerCase().replace("-", " "), hash)).isTrue();
    }

    @Test
    void aWrongOrMissingCodeDoesNotMatch() {
        String hash = deleteCodes.hash("K7QM-29XD-HP4R");

        assertThat(deleteCodes.matches("K7QM-29XD-HP4S", hash)).isFalse();
        assertThat(deleteCodes.matches(null, hash)).isFalse();
    }
}