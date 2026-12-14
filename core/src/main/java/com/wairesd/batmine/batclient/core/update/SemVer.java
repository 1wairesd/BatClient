package com.wairesd.batmine.batclient.core.update;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Версия по SemVer 2.0.0: major.minor.patch[-prerelease][+build].
 *
 * <p>Сравнение учитывает prerelease-идентификаторы по правилам спецификации,
 * build-метаданные в приоритет не входят. Лексикографическое и дробное
 * сравнение запрещено: 1.10.0 новее 1.9.0, а 1.0.0-rc.1 старее 1.0.0.</p>
 */
public final class SemVer implements Comparable<SemVer> {

    private static final int MAX_LENGTH = 64;
    private static final int MAX_PRE_IDENTIFIERS = 16;
    private static final Pattern PATTERN = Pattern.compile(
            "^(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})"
                    + "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?"
                    + "(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?$");

    private final int major;
    private final int minor;
    private final int patch;
    private final List<String> prerelease;
    private final String canonical;

    private SemVer(int major, int minor, int patch, List<String> prerelease, String canonical) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.prerelease = prerelease;
        this.canonical = canonical;
    }

    /**
     * Разбирает версию.
     *
     * @throws IllegalArgumentException если строка не является корректной SemVer
     */
    public static SemVer parse(String raw) {
        if (raw == null) throw new IllegalArgumentException("Версия не задана");
        String value = raw.trim();
        if (value.isEmpty() || value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Некорректная версия: " + raw);
        }
        Matcher m = PATTERN.matcher(value);
        if (!m.matches()) {
            throw new IllegalArgumentException("Некорректная версия: " + raw);
        }
        int major;
        int minor;
        int patch;
        try {
            major = Integer.parseInt(m.group(1));
            minor = Integer.parseInt(m.group(2));
            patch = Integer.parseInt(m.group(3));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Некорректная версия: " + raw);
        }
        List<String> pre = List.of();
        String preRaw = m.group(4);
        if (preRaw != null && !preRaw.isEmpty()) {
            String[] parts = preRaw.split("\\.");
            if (parts.length > MAX_PRE_IDENTIFIERS) {
                throw new IllegalArgumentException("Слишком много prerelease-идентификаторов");
            }
            List<String> ids = new ArrayList<>(parts.length);
            for (String part : parts) {
                if (part.isEmpty()) throw new IllegalArgumentException("Пустой prerelease-идентификатор");
                // Числовые идентификаторы не могут иметь ведущий ноль.
                if (isNumeric(part) && part.length() > 1 && part.charAt(0) == '0') {
                    throw new IllegalArgumentException("Ведущий ноль в prerelease: " + raw);
                }
                ids.add(part);
            }
            pre = List.copyOf(ids);
        }
        String build = m.group(5);
        StringBuilder canonical = new StringBuilder();
        canonical.append(major).append('.').append(minor).append('.').append(patch);
        if (!pre.isEmpty()) canonical.append('-').append(String.join(".", pre));
        if (build != null && !build.isEmpty()) canonical.append('+').append(build);
        return new SemVer(major, minor, patch, pre, canonical.toString());
    }

    /** Возвращает {@code null} вместо исключения — для необязательных данных. */
    public static SemVer tryParse(String raw) {
        try {
            return parse(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean isNumeric(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return !s.isEmpty();
    }

    public int major() { return major; }
    public int minor() { return minor; }
    public int patch() { return patch; }
    public boolean isPrerelease() { return !prerelease.isEmpty(); }
    public List<String> prerelease() { return prerelease; }

    /** Каноническая запись (с build-метаданными, если они были). */
    public String canonical() { return canonical; }

    @Override
    public int compareTo(SemVer other) {
        int core = Integer.compare(major, other.major);
        if (core != 0) return core;
        core = Integer.compare(minor, other.minor);
        if (core != 0) return core;
        core = Integer.compare(patch, other.patch);
        if (core != 0) return core;
        boolean aPre = isPrerelease();
        boolean bPre = other.isPrerelease();
        if (!aPre && !bPre) return 0;
        if (!aPre) return 1;   // stable выше prerelease
        if (!bPre) return -1;
        int n = Math.min(prerelease.size(), other.prerelease.size());
        for (int i = 0; i < n; i++) {
            int cmp = compareIdentifier(prerelease.get(i), other.prerelease.get(i));
            if (cmp != 0) return cmp;
        }
        return Integer.compare(prerelease.size(), other.prerelease.size());
    }

    private static int compareIdentifier(String a, String b) {
        boolean an = isNumeric(a);
        boolean bn = isNumeric(b);
        if (an && bn) {
            // Числа без ведущих нулей: сначала по длине, затем лексикографически.
            int len = Integer.compare(a.length(), b.length());
            return len != 0 ? len : a.compareTo(b);
        }
        if (an) return -1;   // числовой идентификатор ниже буквенного
        if (bn) return 1;
        return a.compareTo(b);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SemVer other)) return false;
        return compareTo(other) == 0;
    }

    @Override
    public int hashCode() {
        int h = major;
        h = 31 * h + minor;
        h = 31 * h + patch;
        h = 31 * h + prerelease.hashCode();
        return h;
    }

    @Override
    public String toString() {
        return canonical;
    }
}
