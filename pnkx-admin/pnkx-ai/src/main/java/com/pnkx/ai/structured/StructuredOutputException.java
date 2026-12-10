package com.pnkx.ai.structured;

/**
 * Typed structured-output failure. Callers branch on the category instead of string matching:
 * FORMAT/VALIDATION keep the original input available for one bounded repair; business-level
 * rejections (unknown ids, missing owner) are never fed back as "repairable" hints.
 */
public class StructuredOutputException extends RuntimeException {
    public enum Category { TIMEOUT, FORMAT, VALIDATION, MODEL, IDENTITY, CANCELLED }

    private final Category category;

    public StructuredOutputException(Category category, String message) {
        super(message);
        this.category = category;
    }

    public StructuredOutputException(Category category, String message, Throwable cause) {
        super(message, cause);
        this.category = category;
    }

    public Category category() { return category; }
}
