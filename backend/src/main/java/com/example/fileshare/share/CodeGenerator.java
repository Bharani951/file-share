package com.example.fileshare.share;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Random 10-character link codes from 62 characters: 62^10 ≈ 8 × 10^17 possibilities.
 * Longer than P02's 7: here a guessed code opens someone's private FILE, not just a public URL.
 */
@Component
public class CodeGenerator {

    private static final String ALPHABET =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    static final int LENGTH = 10;

    private final SecureRandom random = new SecureRandom(); // not Random: codes must be unpredictable

    public String next() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}