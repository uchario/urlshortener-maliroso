package com.url_shortener.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.RepeatedTest;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

public class CodeGeneratorTest {
    private CodeGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new CodeGenerator();
    }

    @Test
    void generateCode_shouldProduceDeterministicOutput() {
        String url = "https://example.com/test";
        int length = 6;

        String code1 = generator.generateCode(url, length);
        String code2 = generator.generateCode(url, length);

        assertThat(code1)
                .isNotNull()
                .isEqualTo(code2)
                .hasSize(length);
    }

    @Test
    void generateCode_shouldProduceDifferentCodesForDifferentUrls() {
        String url1 = "https://example.com/page1";
        String url2 = "https://example.com/page2";
        int length = 6;

        String code1 = generator.generateCode(url1, length);
        String code2 = generator.generateCode(url2, length);

        assertThat(code1).isNotEqualTo(code2);
    }

    @Test
    void generateCode_shouldRespectLength() {
        String url = "https://example.com/test";

        assertThat(generator.generateCode(url, 4)).hasSize(4);
        assertThat(generator.generateCode(url, 6)).hasSize(6);
        assertThat(generator.generateCode(url, 8)).hasSize(8);
    }

    @Test
    void generateCode_shouldUseOnlyBase62Characters() {
        String url = "https://example.com/test";
        String code = generator.generateCode(url, 10);

        assertThat(code).matches("^[a-zA-Z0-9]+$");
    }

    @RepeatedTest(100)
    void generateRandomCode_shouldProduceValidCodes() {
        String code = generator.generateRandomCode(6);

        assertThat(code)
                .hasSize(6)
                .matches("^[a-zA-Z0-9]+$");
    }

    @Test
    void generateRandomCode_shouldProduceDifferentCodesOnMultipleCalls() {
        Set<String> codes = new HashSet<>();

        for (int i = 0; i < 100; i++) {
            codes.add(generator.generateRandomCode(6));
        }

        // Should generate at least 95% unique codes (allowing for rare collisions)
        assertThat(codes).hasSizeGreaterThan(95);
    }

    @Test
    void generateCodeWithSuffix_shouldAppendRandomSuffix() {
        String baseCode = "abc";
        String codeWithSuffix = generator.generateCodeWithSuffix(baseCode, 3);

        assertThat(codeWithSuffix)
                .startsWith(baseCode)
                .hasSize(6)
                .matches("^[a-zA-Z0-9]+$");
    }

    @Test
    void generateCodeWithSuffix_shouldGenerateDifferentSuffixes() {
        String baseCode = "abc";

        String code1 = generator.generateCodeWithSuffix(baseCode, 3);
        String code2 = generator.generateCodeWithSuffix(baseCode, 3);

        // Very unlikely to be equal (1 in 238,328 chance)
        assertThat(code1).isNotEqualTo(code2);
    }

    @Test
    void isValidCode_shouldAcceptValidBase62Codes() {
        assertThat(generator.isValidCode("abc123")).isTrue();
        assertThat(generator.isValidCode("ABC123")).isTrue();
        assertThat(generator.isValidCode("aB1")).isTrue();
        assertThat(generator.isValidCode("0123456789")).isTrue();
    }

    @Test
    void isValidCode_shouldRejectInvalidCodes() {
        assertThat(generator.isValidCode(null)).isFalse();
        assertThat(generator.isValidCode("")).isFalse();
        assertThat(generator.isValidCode("abc-123")).isFalse(); // hyphen
        assertThat(generator.isValidCode("abc_123")).isFalse(); // underscore
        assertThat(generator.isValidCode("abc 123")).isFalse(); // space
        assertThat(generator.isValidCode("abc!123")).isFalse(); // special char
    }

    @Test
    void generateCode_shouldHandleVeryLongUrls() {
        String veryLongUrl = "https://example.com/" + "a".repeat(2000);
        String code = generator.generateCode(veryLongUrl, 6);

        assertThat(code)
                .hasSize(6)
                .matches("^[a-zA-Z0-9]+$");
    }

    @Test
    void generateCode_shouldHandleSpecialCharactersInUrl() {
        String urlWithSpecialChars = "https://example.com/page?param=value&foo=bar#section";
        String code = generator.generateCode(urlWithSpecialChars, 6);

        assertThat(code)
                .hasSize(6)
                .matches("^[a-zA-Z0-9]+$");
    }
}