package com.homeread.common.enums;

import java.util.Locale;
import java.util.Optional;

public enum BookFormat {
    EPUB,
    PDF,
    MOBI,
    AZW3,
    TXT;

    public static Optional<BookFormat> fromExtension(String ext) {
        if (ext == null || ext.isBlank()) {
            return Optional.empty();
        }
        String normalized = ext.startsWith(".") ? ext.substring(1) : ext;
        return switch (normalized.toUpperCase(Locale.ROOT)) {
            case "EPUB" -> Optional.of(EPUB);
            case "PDF" -> Optional.of(PDF);
            case "MOBI", "PRC" -> Optional.of(MOBI);
            case "AZW3", "KF8" -> Optional.of(AZW3);
            case "TXT" -> Optional.of(TXT);
            default -> Optional.empty();
        };
    }
}
