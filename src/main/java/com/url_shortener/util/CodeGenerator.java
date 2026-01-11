package com.url_shortener.util;

import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Random;

@Component
public class CodeGenerator {
    private static final String BASE62_CHARS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int BASE = BASE62_CHARS.length();
    private final Random random = new SecureRandom();

    /**
     * Generates a deterministic code from a URL using SHA-256 hash.
     *
     * @param url the URL to encode
     * @param length desired code length
     * @return Base62 encoded string
     */
    public String generateCode(String url, int length) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(url.getBytes());

            // Convert hash to Base62
            long num = 0;
            for (int i = 0; i < Math.min(8, hash.length); i++) {
                num = (num << 8) | (hash[i] & 0xFF);
            }

            String base62 = toBase62(Math.abs(num), length);
            // ✅ Enforce EXACT length
            return base62.length() > length
                    ? base62.substring(0, length)
                    : base62;
        } catch (NoSuchAlgorithmException e) {
            // Fallback to random generation
            return generateRandomCode(length);
        }
    }

    /**
     * Generates a random code for collision resolution.
     *
     * @param length desired code length
     * @return random Base62 encoded string
     */
    public String generateRandomCode(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            code.append(BASE62_CHARS.charAt(random.nextInt(BASE)));
        }
        return code.toString();
    }

    /**
     * Generates a collision-safe code by appending random suffix.
     *
     * @param baseCode the original code
     * @param suffixLength length of random suffix to append
     * @return code with random suffix
     */
    public String generateCodeWithSuffix(String baseCode, int suffixLength) {
        return baseCode + generateRandomCode(suffixLength);
    }

    /**
     * Converts a number to Base62 representation.
     *
     * @param num the number to convert
     * @param minLength minimum length (pads with leading zeros)
     * @return Base62 string
     */
    private String toBase62(long num, int minLength) {
        if (num == 0) {
            return BASE62_CHARS.substring(0, 1).repeat(minLength);
        }

        StringBuilder sb = new StringBuilder();
        while (num > 0) {
            sb.append(BASE62_CHARS.charAt((int) (num % BASE)));
            num /= BASE;
        }

        // Pad with leading zeros if needed
        while (sb.length() < minLength) {
            sb.append(BASE62_CHARS.charAt(0));
        }

        return sb.reverse().toString();
    }

    /**
     * Validates if a code contains only Base62 characters.
     *
     * @param code the code to validate
     * @return true if valid
     */
    public boolean isValidCode(String code) {
        if (code == null || code.isEmpty()) {
            return false;
        }

        for (char c : code.toCharArray()) {
            if (BASE62_CHARS.indexOf(c) == -1) {
                return false;
            }
        }
        return true;
    }
}
