package com.wairesd.batmine.batclient.core.update;

/**
 * Очистка недоверенного текста (changelog, заголовок) перед показом в GUI.
 * Никакой Markdown/HTML/команды не интерпретируются: это обычный текст.
 */
public final class ChangelogSanitizer {

    public static final int MAX_CHANGELOG_CHARS = 8000;
    public static final int MAX_TITLE_CHARS = 160;

    private ChangelogSanitizer() {}

    public static String sanitizeChangelog(String raw) {
        return sanitize(raw, MAX_CHANGELOG_CHARS, true);
    }

    public static String sanitizeTitle(String raw) {
        String value = sanitize(raw, MAX_TITLE_CHARS, false);
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c == '\n' || c == '\r' ? ' ' : c);
        }
        return sb.toString().trim();
    }

    private static String sanitize(String raw, int maxChars, boolean keepNewlines) {
        if (raw == null) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder(Math.min(normalized.length(), maxChars + 3));
        int pendingNewlines = 0;
        boolean lastWasSpace = false;
        for (int i = 0; i < normalized.length() && out.length() < maxChars; i++) {
            char c = normalized.charAt(i);
            if (c == '\n') {
                if (!keepNewlines) {
                    if (!lastWasSpace && out.length() > 0) {
                        out.append(' ');
                        lastWasSpace = true;
                    }
                    continue;
                }
                trimTrailingSpaces(out);
                if (out.length() == 0) continue;
                if (pendingNewlines < 2) pendingNewlines++;
                lastWasSpace = false;
                continue;
            }
            if (c == '\t') {
                if (pendingNewlines > 0) appendNewlines(out, pendingNewlines);
                pendingNewlines = 0;
                if (out.length() + 2 <= maxChars) out.append("  ");
                lastWasSpace = true;
                continue;
            }
            if (isUnsafe(c)) continue;
            if (c == ' ') {
                if (lastWasSpace || pendingNewlines > 0 || out.length() == 0) continue;
                lastWasSpace = true;
                if (out.length() < maxChars) out.append(c);
                continue;
            }
            if (pendingNewlines > 0) {
                appendNewlines(out, pendingNewlines);
                pendingNewlines = 0;
            }
            lastWasSpace = false;
            if (out.length() < maxChars) out.append(c);
        }
        String result = out.toString().trim();
        if (normalized.length() > maxChars && result.length() >= maxChars) {
            int cut = Math.max(0, maxChars - 3);
            result = result.substring(0, Math.min(result.length(), cut)) + "...";
        }
        return result;
    }

    private static void appendNewlines(StringBuilder out, int count) {
        for (int i = 0; i < count && out.length() < MAX_CHANGELOG_CHARS; i++) out.append('\n');
    }

    private static void trimTrailingSpaces(StringBuilder out) {
        while (out.length() > 0 && out.charAt(out.length() - 1) == ' ') {
            out.setLength(out.length() - 1);
        }
    }

    private static boolean isUnsafe(char c) {
        if (c == '\u00A7') return true;   // § — форматирование текста Minecraft
        if (c < 0x20 || c == 0x7F) return true;
        int type = Character.getType(c);
        // Управляющие, форматирующие (bidi/zero-width), суррогатные и приватные символы.
        return type == Character.CONTROL
                || type == Character.FORMAT
                || type == Character.SURROGATE
                || type == Character.PRIVATE_USE
                || type == Character.UNASSIGNED;
    }
}
