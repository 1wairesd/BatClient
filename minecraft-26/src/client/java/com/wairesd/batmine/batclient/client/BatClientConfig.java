package com.wairesd.batmine.batclient.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.wairesd.batmine.batclient.core.config.ClientConfigStore;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Версионная обвязка конфигурации 26.3: где лежит {@code batclient.json}, как
 * выглядит собственный флаг миграции биндов и что делать при сбое чтения.
 *
 * <p>Модель настроек, валидация, согласование массивов биндов и форма JSON живут в
 * {@link ClientSettings} и {@link ClientConfigStore}; этот класс наследует модель,
 * поэтому прежние вызовы {@code BatClientConfig.get().поле} не изменились.</p>
 *
 * <p>Повреждённый конфиг не перезаписывается: в памяти остаются значения по
 * умолчанию, а файл сохраняется — пользователь может починить его руками (§10).</p>
 */
public final class BatClientConfig extends ClientSettings {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Config");
    private static final Path   PATH   = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient.json");

    /** Ключ только этого файла: true = {@code quickChatKeys} уже в нумерации 26.x. */
    private static final String BINDS_MIGRATED_KEY = "bindsMigrated26";

    private static BatClientConfig INSTANCE;

    /**
     * Ленивый синглтон. {@code synchronized} потому, что {@link #get()} зовут и из
     * фоновых потоков (Discord RPC, проверка обновлений): без блокировки конфиг
     * успевал загрузиться дважды, причём оба раза с ошибкой чтения.
     */
    public static synchronized BatClientConfig get() {
        if (INSTANCE == null) {
            BatClientConfig cfg = new BatClientConfig();
            cfg.setStore(new Store());
            cfg.load();
            INSTANCE = cfg;
        }
        return INSTANCE;
    }

    private BatClientConfig() {}

    /** Путь, формат версионного ключа и диагностика — ответственность версии. */
    private static final class Store implements ClientSettings.Store {

        @Override
        public void write(ClientSettings settings) {
            try {
                JsonObject tree = ClientConfigStore.toTree(settings);
                // false не пишется никогда: повторная конвертация уже новых кодов
                // сломала бы бинды. Миграция выполняется сразу после чтения.
                tree.addProperty(BINDS_MIGRATED_KEY, true);
                ClientConfigStore.writeJson(PATH, tree);
            } catch (Exception e) {
                LOGGER.error("[BatClient] Не удалось сохранить конфигурацию: {}", e.toString());
            }
        }

        @Override
        public void read(ClientSettings settings) {
            JsonObject tree;
            try {
                tree = ClientConfigStore.readTree(PATH);
            } catch (JsonParseException e) {
                LOGGER.error("[BatClient] Конфиг {} повреждён, беру значения по умолчанию и не трогаю файл: {}",
                        PATH, e.getMessage());
                return;
            } catch (IOException e) {
                LOGGER.error("[BatClient] Не удалось прочитать {}: {}", PATH, e.toString());
                return;
            }

            if (tree == null) {
                // Файла нет или он пустой — терять нечего, создаём стартовый конфиг.
                settings.validate();
                settings.save();
                return;
            }

            try {
                ClientConfigStore.apply(tree, settings, key ->
                        LOGGER.warn("[BatClient] Ключ «{}» в конфиге {} не читается — это поле "
                                + "остаётся значением по умолчанию, остальные сохранены",
                                key, PATH.getFileName()));
            } catch (RuntimeException e) {
                LOGGER.error("[BatClient] В конфиге {} значения не того типа, беру значения по умолчанию: {}",
                        PATH, e.getMessage());
                return;
            }

            if (!ClientConfigStore.optBoolean(tree, BINDS_MIGRATED_KEY, false)) {
                migrateBinds(settings);
            }
        }

        /** Разовая конвертация старых GLFW-кодов биндов в нумерацию 26.x. */
        private static void migrateBinds(ClientSettings settings) {
            int[] keys = settings.quickChatKeys;
            for (int i = 0; i < keys.length; i++) {
                keys[i] = BindCodec.fromLegacy(keys[i]);
            }
            settings.save();
        }
    }
}
