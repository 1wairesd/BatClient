package com.wairesd.batmine.batclient.client.update;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.core.update.JdkHttpTransport;
import com.wairesd.batmine.batclient.core.update.UpdateApiClient;
import com.wairesd.batmine.batclient.core.update.UpdateMirror;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdatePreferences;
import com.wairesd.batmine.batclient.core.update.UpdateService;
import com.wairesd.batmine.batclient.core.update.UpdateSnapshot;
import com.wairesd.batmine.batclient.core.update.UpdateStore;
import com.wairesd.batmine.batclient.core.update.UpdateTiming;
import com.wairesd.batmine.batclient.core.update.UpdateUrls;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;

/**
 * Версионная обвязка проверки обновлений 1.21.11: метаданные Fabric, путь к
 * файлу состояния, доставка событий в игровой поток и открытие официального
 * сайта системным браузером. Вся логика проверки — в ядре ({@link UpdateService}).
 */
public final class UpdateManager {

    private static final String STATE_FILE = "batclient-updates.json";
    private static final String MOD_ID = "batclient";

    private final UpdateEnvironment environment;
    private final UpdateTiming timing;
    private final UpdateService service;
    private volatile UpdatePreferences preferences;

    private UpdateManager() {
        this.preferences = readPreferences();
        this.environment = readEnvironment();
        this.timing = UpdateTiming.defaults();
        UpdateStore store = new UpdateStore(configDir().resolve(STATE_FILE));
        UpdateApiClient api = UpdateApiClient.official(
                new JdkHttpTransport(), timing, Duration.ofSeconds(8));
        this.service = UpdateService.create(
                this::preferences,
                () -> this.environment,
                api,
                store,
                Clock.systemUTC(),
                timing,
                this::runOnGameThread);
    }

    private static final class Holder {
        static final UpdateManager INSTANCE = new UpdateManager();
    }

    public static UpdateManager get() {
        return Holder.INSTANCE;
    }

    private static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    private static UpdatePreferences readPreferences() {
        try {
            BatClientConfig cfg = BatClientConfig.get();
            return UpdatePreferences.of(cfg.updateAutoCheck, cfg.updateNotifications, cfg.updateServer);
        } catch (RuntimeException e) {
            return UpdatePreferences.defaults();
        }
    }

    /**
     * Версия BatClient и окружение берутся из фактических метаданных Fabric и
     * Runtime, а не из констант; при отсутствии обязательных данных проверка
     * невозможна и вернёт «сервис недоступен».
     */
    private static UpdateEnvironment readEnvironment() {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            Optional<ModContainer> self = loader.getModContainer(MOD_ID);
            Optional<ModContainer> minecraft = loader.getModContainer("minecraft");
            Optional<ModContainer> fabric = loader.getModContainer("fabricloader");
            if (self.isEmpty() || minecraft.isEmpty() || fabric.isEmpty()) return null;
            String installed = self.get().getMetadata().getVersion().getFriendlyString();
            String mcVersion = minecraft.get().getMetadata().getVersion().getFriendlyString();
            String loaderVersion = fabric.get().getMetadata().getVersion().getFriendlyString();
            if (installed.isBlank() || mcVersion.isBlank() || loaderVersion.isBlank()) return null;
            Map<String, String> mods = new LinkedHashMap<>();
            for (ModContainer mod : loader.getAllMods()) {
                try {
                    mods.put(mod.getMetadata().getId(), mod.getMetadata().getVersion().getFriendlyString());
                } catch (RuntimeException ignored) {
                }
            }
            return new UpdateEnvironment(installed, mcVersion, loaderVersion,
                    Runtime.version().feature(), mods);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Слушатели GUI вызываются только в потоке игры. */
    private void runOnGameThread(Runnable task) {
        if (task == null) return;
        try {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) return;
            client.execute(task);
        } catch (RuntimeException ignored) {
        }
    }

    public void start() {
        this.preferences = readPreferences();
        service.start();
    }

    public void shutdown() {
        service.shutdown();
    }

    public void refreshPreferences() {
        this.preferences = readPreferences();
        service.refreshAutoCheck();
    }

    public UpdatePreferences preferences() {
        return preferences;
    }

    public UpdateSnapshot snapshot() {
        return service.snapshot();
    }

    public void addListener(Consumer<UpdateSnapshot> listener) {
        service.addListener(listener);
    }

    public void removeListener(Consumer<UpdateSnapshot> listener) {
        service.removeListener(listener);
    }

    public boolean checkNow() {
        return service.checkNow();
    }

    public boolean snoozeCurrent() {
        return service.snoozeCurrent();
    }

    public boolean skipCurrentVersion() {
        return service.skipCurrentVersion();
    }

    public void dismissNotification() {
        service.dismissNotification();
    }

    public UpdateSnapshot claimPendingNotification() {
        return service.claimPendingNotification();
    }

    public boolean isNotificationActive(String version) {
        return service.isNotificationActive(version);
    }

    /** Видно ли постоянное напоминание об обновлении (бейдж на кнопке и вкладке). */
    public boolean isUpdateIndicatorVisible() {
        return service.isUpdateIndicatorVisible();
    }

    public String installedVersion() {
        return environment == null ? null : environment.installedVersion();
    }

    public String minecraftVersion() {
        return environment == null ? null : environment.minecraftVersion();
    }

    /**
     * Открывает страницу нужного релиза на официальном зеркале, которое
     * успешно отдало данные. Страница не запускает скачивание сама; JAR
     * автоматически не скачивается и не заменяется.
     */
    public boolean openDetailsPage() {
        UpdateSnapshot snap = service.snapshot();
        if (!snap.hasAvailableUpdate() || environment == null) return false;
        String origin = resolveOrigin(snap);
        if (origin == null) return false;
        try {
            URI uri = UpdateUrls.detailsPage(origin, snap.release().version(), environment.minecraftVersion());
            Util.getOperatingSystem().open(uri);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String resolveOrigin(UpdateSnapshot snap) {
        if (UpdateMirror.isOfficialOrigin(snap.origin())) return snap.origin();
        UpdateMirror chosen = preferences.mirror();
        if (chosen == UpdateMirror.GLOBAL || chosen == UpdateMirror.RU) return chosen.origin();
        return UpdateMirror.GLOBAL_ORIGIN;
    }
}
