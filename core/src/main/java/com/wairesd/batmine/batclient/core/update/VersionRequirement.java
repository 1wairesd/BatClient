package com.wairesd.batmine.batclient.core.update;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Проверка версии зависимости по объявленному требованию Fabric.
 *
 * <p>Поддерживаются {@code *}, точная версия, операторы {@code = >= <= > < ~ ^},
 * несколько условий через пробел или запятую, а также шаблоны вида {@code 0.19.x}.
 * Некорректное требование или версия считаются несовместимыми: лучше не предложить
 * обновление, чем предложить заведомо нерабочее.</p>
 */
public final class VersionRequirement {

    private static final int MAX_LENGTH = 64;

    private final boolean any;
    private final List<Clause> clauses;

    private VersionRequirement(boolean any, List<Clause> clauses) {
        this.any = any;
        this.clauses = clauses;
    }

    private enum Op { EQ, GE, GT, LE, LT, TILDE, CARET, PREFIX }

    private record Clause(Op op, SemVer version, int prefixParts) {
        Clause(Op op, SemVer version) { this(op, version, 3); }
    }

    /** Разбирает требование; синтаксическая ошибка даёт требование, не подходящее ни к чему. */
    public static VersionRequirement parse(String raw) {
        if (raw == null) return new VersionRequirement(true, List.of());
        String value = raw.trim();
        if (value.isEmpty() || value.equals("*")) {
            return new VersionRequirement(true, List.of());
        }
        if (value.length() > MAX_LENGTH) return new VersionRequirement(false, List.of());

        String normalized = value.replace(',', ' ');
        String[] tokens = normalized.trim().split("\\s+");
        List<Clause> clauses = new ArrayList<>();
        for (String token : tokens) {
            if (token.isEmpty()) continue;
            // Пробел между оператором и версией: ">= 0.19.2".
            if (isBareOperator(token)) {
                return new VersionRequirement(false, List.of());
            }
            Clause clause = parseToken(token);
            if (clause == null) return new VersionRequirement(false, List.of());
            clauses.add(clause);
        }
        if (clauses.isEmpty()) return new VersionRequirement(true, List.of());
        return new VersionRequirement(false, List.copyOf(clauses));
    }

    private static boolean isBareOperator(String token) {
        return switch (token) {
            case "=", ">=", "<=", ">", "<", "~", "^" -> true;
            default -> false;
        };
    }

    private static Clause parseToken(String token) {
        Op op = Op.EQ;
        String rest = token;
        if (token.startsWith(">=")) { op = Op.GE; rest = token.substring(2); }
        else if (token.startsWith("<=")) { op = Op.LE; rest = token.substring(2); }
        else if (token.startsWith(">")) { op = Op.GT; rest = token.substring(1); }
        else if (token.startsWith("<")) { op = Op.LT; rest = token.substring(1); }
        else if (token.startsWith("=")) { op = Op.EQ; rest = token.substring(1); }
        else if (token.startsWith("~")) { op = Op.TILDE; rest = token.substring(1); }
        else if (token.startsWith("^")) { op = Op.CARET; rest = token.substring(1); }
        rest = rest.trim();
        if (rest.isEmpty()) return null;

        String lower = rest.toLowerCase(Locale.ROOT);
        if (lower.contains("x") || lower.contains("*")) {
            Clause prefix = parsePrefix(rest);
            if (prefix == null) return null;
            return prefix;
        }
        if (lower.startsWith("v")) rest = rest.substring(1);
        SemVer version = SemVer.tryParse(rest);
        if (version == null) return null;
        return new Clause(op, version);
    }

    /** Шаблон с x/*: 1.x -> major 1 (глубина 1); 0.19.x -> 0.19 (глубина 2). */
    private static Clause parsePrefix(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length < 1 || parts.length > 3) return null;
        int[] nums = new int[3];
        int depth = 0;
        boolean wildcardSeen = false;
        for (int i = 0; i < 3; i++) {
            if (i >= parts.length) {
                wildcardSeen = true;
                nums[i] = 0;
                continue;
            }
            String p = parts[i].toLowerCase(Locale.ROOT);
            if (p.equals("x") || p.equals("*")) {
                wildcardSeen = true;
                nums[i] = 0;
                continue;
            }
            if (wildcardSeen) return null;   // "1.x.5" — некорректно
            if (!p.matches("0|[1-9][0-9]{0,8}")) return null;
            nums[i] = Integer.parseInt(p);
            depth = i + 1;
        }
        if (depth == 0) return null;
        if (!wildcardSeen) return null;
        SemVer base = SemVer.tryParse(nums[0] + "." + nums[1] + "." + nums[2]);
        if (base == null) return null;
        return new Clause(Op.PREFIX, base, depth);
    }

    /** True, если требование принимает любую версию. */
    public boolean isAny() {
        return any;
    }

    /**
     * Подходит ли установленная версия под требование.
     * Некорректная версия или требование — false.
     */
    public boolean matches(String installedVersion) {
        if (any) return true;
        if (clauses.isEmpty()) return false;
        SemVer installed = SemVer.tryParse(installedVersion);
        if (installed == null) return false;
        for (Clause clause : clauses) {
            if (!matchesClause(installed, clause)) return false;
        }
        return true;
    }

    private static boolean matchesClause(SemVer installed, Clause clause) {
        SemVer target = clause.version();
        int cmp = installed.compareTo(target);
        return switch (clause.op()) {
            case EQ -> cmp == 0;
            case GE -> cmp >= 0;
            case GT -> cmp > 0;
            case LE -> cmp <= 0;
            case LT -> cmp < 0;
            case TILDE -> cmp >= 0 && installed.major() == target.major()
                    && installed.minor() == target.minor();
            case CARET -> {
                if (cmp < 0) yield false;
                if (target.major() > 0) yield installed.major() == target.major();
                if (target.minor() > 0) yield installed.major() == 0 && installed.minor() == target.minor();
                yield installed.major() == 0 && installed.minor() == 0
                        && installed.patch() == target.patch();
            }
            case PREFIX -> {
                if (installed.major() != target.major()) yield false;
                if (clause.prefixParts() >= 2 && installed.minor() != target.minor()) yield false;
                if (clause.prefixParts() >= 3 && installed.patch() != target.patch()) yield false;
                yield true;
            }
        };
    }

    /** Строковое представление для диагностики. */
    @Override
    public String toString() {
        if (any) return "*";
        return clauses.toString();
    }
}
