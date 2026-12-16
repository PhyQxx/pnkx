package com.pnkx.web.service.agent;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AiModelCapabilityServiceTest {

    private static final Path MIGRATION_DIR = Path.of("src/main/resources/db/migration");
    private static final Pattern CREATE_MODE_LEN = Pattern.compile(
            "CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?px_ai_model_capability\\s*\\(.*?\\bmode\\s+VARCHAR\\((\\d+)\\)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ALTER_MODE_LEN = Pattern.compile(
            "ALTER\\s+TABLE\\s+px_ai_model_capability\\s+MODIFY\\s+(?:COLUMN\\s+)?mode\\s+VARCHAR\\((\\d+)\\)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    @Test
    void migrationModeColumnAccommodatesVerifiedModeValue() throws IOException {
        int effectiveModeLength = resolveEffectiveModeColumnLength();
        String verifiedMode = AiModelCapabilityService.VERIFIED_MODE;
        assertTrue(effectiveModeLength >= verifiedMode.length(),
                "px_ai_model_capability.mode VARCHAR(" + effectiveModeLength
                        + ") is too short for '" + verifiedMode + "' (" + verifiedMode.length() + " chars)");
    }

    private int resolveEffectiveModeColumnLength() throws IOException {
        List<Path> migrations;
        try (Stream<Path> stream = Files.list(MIGRATION_DIR)) {
            migrations = stream
                    .filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing(p -> versionKey(p.getFileName().toString())))
                    .toList();
        }
        int length = -1;
        for (Path migration : migrations) {
            String sql = Files.readString(migration, StandardCharsets.UTF_8);
            Matcher create = CREATE_MODE_LEN.matcher(sql);
            if (create.find()) {
                length = Integer.parseInt(create.group(1));
            }
            Matcher alter = ALTER_MODE_LEN.matcher(sql);
            while (alter.find()) {
                length = Integer.parseInt(alter.group(1));
            }
        }
        return length;
    }

    private String versionKey(String filename) {
        String version = filename.split("__", 2)[0].replaceFirst("^V", "");
        String[] parts = version.split("\\.");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            sb.append(String.format("%05d.", Integer.parseInt(part)));
        }
        return sb.toString();
    }
}
