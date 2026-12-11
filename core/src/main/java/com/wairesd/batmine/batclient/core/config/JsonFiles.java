package com.wairesd.batmine.batclient.core.config;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Загрузка/запись JSON-файлов настроек без зависимости от Minecraft.
 *
 * <p>Запись выполняется через временный файл и атомарный {@code move}: процесс может
 * упасть посреди записи, и тогда пользователь должен сохранить предыдущую
 * конфигурацию, а не получить обрезанный файл.
 */
public final class JsonFiles {

    private static final String TMP_SUFFIX = ".tmp";

    private JsonFiles() {}

    /**
     * Атомарно перезаписывает {@code target} содержимым {@code content} в UTF-8.
     *
     * @throws IOException если каталог или файл незаписываемы
     */
    public static void writeAtomic(Path target, String content) throws IOException {
        Path directory = target.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path temporary = directory.resolve(target.getFileName().toString() + TMP_SUFFIX);

        try (FileChannel channel = FileChannel.open(temporary,
                StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }

        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // Некоторые файловые системы (сеть, отдельные контейнеры) не умеют атомарный
            // move — AtomicMoveNotSupportedException является IOException. Обычная замена
            // хуже, но лучше потерянного конфига.
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Читает файл как UTF-8.
     *
     * @return {@code null}, если файла нет; пустая строка возвращается как есть —
     *         вызывающий трактует её как «битый конфиг»
     */
    public static String readOrNull(Path source) throws IOException {
        if (!Files.isRegularFile(source)) return null;
        return Files.readString(source, StandardCharsets.UTF_8);
    }

    /** True, если файл существует и непустой — то есть есть что мигрировать. */
    public static boolean hasContent(Path source) {
        File file = source.toFile();
        return file.isFile() && file.length() > 0L;
    }
}
