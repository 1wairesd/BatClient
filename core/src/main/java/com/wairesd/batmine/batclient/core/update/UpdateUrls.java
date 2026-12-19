package com.wairesd.batmine.batclient.core.update;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Построение ссылок на официальный сайт. Origin обязан быть из строгого
 * allowlist, версия — корректной SemVer, Minecraft — безопасным идентификатором.
 */
public final class UpdateUrls {

    private static final String MINECRAFT_PATTERN = "[0-9A-Za-z][0-9A-Za-z._-]{0,31}";

    private UpdateUrls() {}

    /**
     * Страница нужного релиза и версии Minecraft на официальном зеркале:
     * {@code /client/versions?version=1.1.0&minecraft=1.21.11}.
     */
    public static URI detailsPage(String origin, String version, String minecraft) {
        if (!UpdateMirror.isOfficialOrigin(origin)) {
            throw new IllegalArgumentException("Недопустимый домен сайта: " + origin);
        }
        if (version == null || SemVer.tryParse(version) == null) {
            throw new IllegalArgumentException("Некорректная версия релиза");
        }
        String mc = minecraft == null ? "" : minecraft.trim();
        if (!mc.matches(MINECRAFT_PATTERN)) {
            throw new IllegalArgumentException("Некорректная версия Minecraft");
        }
        String v = URLEncoder.encode(version.trim(), StandardCharsets.UTF_8);
        String m = URLEncoder.encode(mc, StandardCharsets.UTF_8);
        return URI.create(origin + "/client/versions?version=" + v + "&minecraft=" + m);
    }

    /**
     * Прямая ссылка на JAR артефакта на официальном зеркале: origin из allowlist
     * плюс проверенный относительный путь загрузки API.
     */
    public static URI artifactDownload(String origin, String downloadUrl) {
        if (!UpdateMirror.isOfficialOrigin(origin)) {
            throw new IllegalArgumentException("Недопустимый домен сайта: " + origin);
        }
        if (!UpdateJsonParser.isSafeDownloadUrl(downloadUrl)) {
            throw new IllegalArgumentException("Недопустимая ссылка на артефакт");
        }
        return URI.create(origin + downloadUrl);
    }
}
