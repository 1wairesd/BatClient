package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Тексты и форматирование для интерфейса проверки обновлений без привязки к
 * Minecraft: ключи локализации и аргументы, даты, размеры, подписи состояний.
 *
 * <p>Формат даты собирается вручную через {@link String#format}: конструктор
 * {@code DateTimeFormatter.ofPattern} в public-методе ядра запрещён проверкой
 * горячего пути (§13), а форматирование вызывается при отрисовке.</p>
 */
public final class UpdatePresentation {

    /** Строка для {@code Text.translatable(key, args...)}: ключ и подстановки. */
    public record Line(String key, List<String> args) {

        public Line {
            if (key == null) throw new IllegalArgumentException("Ключ перевода не задан");
            args = args == null ? List.of() : List.copyOf(args);
        }
    }

    private UpdatePresentation() {}

    public static Line line(String key, String... args) {
        return new Line(key, args == null ? List.of() : List.of(args));
    }

    /** Строка состояния для настроек и экрана обновления. */
    public static Line status(UpdateSnapshot snapshot) {
        UpdateStatus status = snapshot == null ? UpdateStatus.NOT_CHECKED : snapshot.status();
        return switch (status) {
            case NOT_CHECKED -> line("batclient.update.status.not_checked");
            case CHECKING -> line("batclient.update.status.checking");
            case UP_TO_DATE -> snapshot.installedNewer()
                    ? line("batclient.update.status.installed_newer")
                    : line("batclient.update.status.up_to_date");
            case UPDATE_AVAILABLE -> line("batclient.update.status.update_available",
                    versionText(snapshot.release()));
            case NO_COMPATIBLE_RELEASE -> line("batclient.update.status.no_compatible");
            case SERVICE_UNAVAILABLE -> line("batclient.update.status.service_unavailable");
            case AUTO_CHECK_DISABLED -> line("batclient.update.status.auto_disabled");
        };
    }

    /**
     * Подробность сетевой/серверной ошибки; {@code null}, если проверка не
     * завершилась ошибкой или детали нет. Никогда не подменяет «обновлений нет».
     */
    public static Line failureDetail(UpdateSnapshot snapshot) {
        if (snapshot == null || snapshot.status() != UpdateStatus.SERVICE_UNAVAILABLE) return null;
        UpdateFailure failure = snapshot.failure();
        if (failure == null) return null;
        return switch (failure) {
            case NONE -> null;
            case NETWORK -> line("batclient.update.failure.network");
            case TIMEOUT -> line("batclient.update.failure.timeout");
            case RATE_LIMITED -> retryMinutes(snapshot.retryAfterMs()) > 0
                    ? line("batclient.update.failure.rate_limited_retry",
                            Long.toString(retryMinutes(snapshot.retryAfterMs())))
                    : line("batclient.update.failure.rate_limited");
            case SERVER_ERROR -> line("batclient.update.failure.server_error");
            case INVALID_RESPONSE -> line("batclient.update.failure.invalid_response");
            case REDIRECT_BLOCKED -> line("batclient.update.failure.redirect_blocked");
            case BODY_TOO_LARGE -> line("batclient.update.failure.body_too_large");
            case CANCELLED -> line("batclient.update.failure.cancelled");
        };
    }

    /** Канал релиза: стабильный, пререлиз или исходное значение. */
    public static Line channel(String channel) {
        if (channel == null || channel.isBlank()) return line("batclient.update.value.unknown");
        if (isStableChannel(channel)) return line("batclient.update.channel.stable");
        if ("prerelease".equalsIgnoreCase(channel.trim())) return line("batclient.update.channel.prerelease");
        return line("batclient.update.channel.other", channel.trim());
    }

    /** Настройка сервера обновлений. */
    public static Line server(UpdateMirror mirror) {
        UpdateMirror mode = mirror == null ? UpdateMirror.AUTO : mirror;
        return switch (mode) {
            case AUTO -> line("batclient.update.server.auto");
            case GLOBAL -> line("batclient.update.server.global");
            case RU -> line("batclient.update.server.ru");
        };
    }

    /** Заголовок карточки уведомления: «Обновление 1.1.0». */
    public static Line notificationTitle(String version) {
        return line("batclient.update.notification.title", version == null ? "" : version);
    }

    /** Надпись на кнопке действия карточки уведомления. */
    public static Line notificationAction() {
        return line("batclient.update.notification.action");
    }

    /** Надпись на главной кнопке скачивания: скачать, идёт загрузка или открыть папку. */
    public static Line downloadButton(UpdateDownloadState state) {
        UpdateDownloadState.Status status = state == null ? UpdateDownloadState.Status.IDLE : state.status();
        return switch (status) {
            case DOWNLOADING -> line("batclient.update.download.downloading");
            case DONE -> line("batclient.update.download.open_folder");
            case IDLE, FAILED -> line("batclient.update.screen.download");
        };
    }

    /** Строка состояния загрузки; {@code null}, пока скачивание не начиналось. */
    public static Line downloadDetail(UpdateDownloadState state) {
        if (state == null) return null;
        return switch (state.status()) {
            case IDLE -> null;
            case DOWNLOADING -> line("batclient.update.download.status.downloading");
            case DONE -> line("batclient.update.download.status.done");
            case FAILED -> downloadFailure(state.failure());
        };
    }

    /** Путь сохранённого JAR; только после успешной загрузки. */
    public static Line downloadPath(UpdateDownloadState state) {
        if (state == null || state.status() != UpdateDownloadState.Status.DONE) return null;
        if (state.file() == null) return null;
        return line("batclient.update.download.saved", state.file().toString());
    }

    /** Подсказка, что делать дальше: после успеха или после ошибки. */
    public static Line downloadHint(UpdateDownloadState state) {
        if (state == null) return null;
        return switch (state.status()) {
            case DONE -> line("batclient.update.download.hint");
            case FAILED -> line("batclient.update.download.retry");
            case IDLE, DOWNLOADING -> null;
        };
    }

    /** Причина ошибки скачивания; {@code null} для {@code NONE}. */
    public static Line downloadFailure(UpdateDownloadState.Failure failure) {
        if (failure == null) return null;
        return switch (failure) {
            case NONE -> null;
            case NETWORK -> line("batclient.update.download.failure.network");
            case TIMEOUT -> line("batclient.update.download.failure.timeout");
            case RATE_LIMITED -> line("batclient.update.download.failure.rate_limited");
            case SERVER_ERROR -> line("batclient.update.download.failure.server_error");
            case NOT_FOUND -> line("batclient.update.download.failure.not_found");
            case INVALID_RESPONSE -> line("batclient.update.download.failure.invalid_response");
            case REDIRECT_BLOCKED -> line("batclient.update.download.failure.redirect_blocked");
            case TOO_LARGE -> line("batclient.update.download.failure.too_large");
            case SIZE_MISMATCH -> line("batclient.update.download.failure.size_mismatch");
            case CHECKSUM_MISMATCH -> line("batclient.update.download.failure.checksum_mismatch");
            case IO_ERROR -> line("batclient.update.download.failure.io_error");
            case CANCELLED -> line("batclient.update.download.failure.cancelled");
        };
    }

    /** Подпись последней успешной проверки; {@code <= 0} — ещё не проверялось. */
    public static Line lastCheck(long lastSuccessfulMs, ZoneId zone) {
        if (lastSuccessfulMs <= 0L) return line("batclient.update.last_check.never");
        return line("batclient.update.last_check.at", formatDateTime(lastSuccessfulMs, zone));
    }

    /** Размер JAR в человекочитаемых единицах. */
    public static Line size(long bytes) {
        if (bytes <= 0L) return line("batclient.update.size.unknown");
        if (bytes < 1024L) return line("batclient.update.size.bytes", Long.toString(bytes));
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return line("batclient.update.size.kb", String.format(Locale.ROOT, "%.1f", kb));
        }
        double mb = kb / 1024.0;
        return line("batclient.update.size.mb", String.format(Locale.ROOT, "%.1f", mb));
    }

    /** Требования артефакта: Java и минимальная версия Fabric Loader. */
    public static Line requirements(UpdateArtifact artifact) {
        if (artifact == null) return line("batclient.update.value.unknown");
        String loader = artifact.minimumLoaderVersion();
        if (loader == null || loader.isBlank()) {
            return line("batclient.update.screen.requirements_java",
                    Integer.toString(artifact.javaMajor()));
        }
        return line("batclient.update.screen.requirements",
                Integer.toString(artifact.javaMajor()), loader.trim());
    }

    /** Список поддерживаемых версий Minecraft через запятую; пусто, если данных нет. */
    public static String minecraftList(UpdateArtifact artifact) {
        if (artifact == null || artifact.minecraftVersions().isEmpty()) return "";
        return String.join(", ", artifact.minecraftVersions());
    }

    /** Бейдж версии в шапке меню: «v1.0.6»; пустая строка, если версия неизвестна. */
    public static String versionBadge(String installedVersion) {
        if (installedVersion == null) return "";
        String trimmed = installedVersion.trim();
        return trimmed.isEmpty() ? "" : "v" + trimmed;
    }

    /** Дата публикации в UTC как {@code ДД.ММ.ГГГГ}; пустая строка, если даты нет. */
    public static String formatDate(Instant instant) {
        if (instant == null) return "";
        ZonedDateTime z = instant.atZone(ZoneOffset.UTC);
        return String.format(Locale.ROOT, "%02d.%02d.%04d",
                z.getDayOfMonth(), z.getMonthValue(), z.getYear());
    }

    /** Дата и время в часовом поясе экрана как {@code ДД.ММ.ГГГГ ЧЧ:ММ}; пусто при отсутствии. */
    public static String formatDateTime(long epochMs, ZoneId zone) {
        if (epochMs <= 0L) return "";
        ZoneId effective = zone == null ? ZoneOffset.UTC : zone;
        ZonedDateTime z = Instant.ofEpochMilli(epochMs).atZone(effective);
        return String.format(Locale.ROOT, "%02d.%02d.%04d %02d:%02d",
                z.getDayOfMonth(), z.getMonthValue(), z.getYear(), z.getHour(), z.getMinute());
    }

    public static boolean isStableChannel(String channel) {
        return channel != null && "stable".equalsIgnoreCase(channel.trim());
    }

    private static String versionText(UpdateRelease release) {
        if (release == null || release.version() == null) return "";
        return release.version();
    }

    /** Минуты до повтора после 429; 0, если пауза не задана. */
    private static long retryMinutes(long retryAfterMs) {
        if (retryAfterMs <= 0L) return 0L;
        long minutes = retryAfterMs / 60_000L;
        if (retryAfterMs % 60_000L != 0L) minutes++;
        return Math.max(1L, minutes);
    }
}
