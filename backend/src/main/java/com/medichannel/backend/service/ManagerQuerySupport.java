package com.medichannel.backend.service;

import java.util.Locale;

/**
 * Shared query normalization helpers for manager search endpoints.
 */
final class ManagerQuerySupport {

    private ManagerQuerySupport() {
    }

    static boolean hasSearchText(String search) {
        return search != null && !search.isBlank();
    }

    static String toLikePattern(String search) {
        if (!hasSearchText(search)) {
            return "%";
        }
        String escaped = search.trim()
                .toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
