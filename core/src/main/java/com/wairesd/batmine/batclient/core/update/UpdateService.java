package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Оркестратор проверки обновлений: асинхронные запросы, выбор зеркала с
 * fallback только в режиме AUTO, таймер не чаще раза в 6 часов, защита от
 * параллельных проверок, уведомления и их сохранение.
 *
 * <p>Все сетевые операции идут вне потока рендера. Слушатели получают
 * обновления через переданный {@link Executor}, который версионный слой
 * направляет в игровой поток.</p>
 */
public final class UpdateService {

    private final Supplier<UpdatePreferences> preferencesSupplier;
    private final Supplier<UpdateEnvironment> environmentSupplier;
    private final UpdateApiClient apiClient;
    private final UpdateStore store;
    private final Clock clock;
    private final UpdateTiming timing;
    private final Executor mainExecutor;
    private final ScheduledExecutorService scheduler;
    private final List<Consumer<UpdateSnapshot>> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    private volatile UpdateSnapshot snapshot;
    private volatile boolean stopped;

    private UpdatePersistentState persisted;
    private boolean started;
    private long lastManualStartMs = Long.MIN_VALUE;
    private long activeCheckId;
    private long nextCheckId;
    private CompletableFuture<UpdateCheckResult> currentFuture;
    private ScheduledFuture<?> scheduledAuto;
    private final Map<String, Long> cooldownUntil = new HashMap<>();
    private String sessionAnnouncedVersion;
    private String sessionDismissedVersion;

    public UpdateService(Supplier<UpdatePreferences> preferencesSupplier,
                         Supplier<UpdateEnvironment> environmentSupplier,
                         UpdateApiClient apiClient,
                         UpdateStore store,
                         Clock clock,
                         UpdateTiming timing,
                         Executor mainExecutor,
                         ScheduledExecutorService scheduler) {
        this.preferencesSupplier = Objects.requireNonNull(preferencesSupplier, "preferencesSupplier");
        this.environmentSupplier = Objects.requireNonNull(environmentSupplier, "environmentSupplier");
        this.apiClient = Objects.requireNonNull(apiClient, "apiClient");
        this.store = Objects.requireNonNull(store, "store");
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.timing = timing == null ? UpdateTiming.defaults() : timing;
        this.mainExecutor = mainExecutor == null ? Runnable::run : mainExecutor;
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.persisted = store.load();
        this.snapshot = UpdateSnapshot.initial(persisted.lastSuccessfulCheckMs());
    }

    /** Именованный фоновый планировщик; останавливается в {@link #shutdown()}. */
    public static ScheduledExecutorService newScheduler() {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "BatClient-Update");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static UpdateService create(Supplier<UpdatePreferences> preferencesSupplier,
                                       Supplier<UpdateEnvironment> environmentSupplier,
                                       UpdateApiClient apiClient,
                                       UpdateStore store,
                                       Clock clock,
                                       UpdateTiming timing,
                                       Executor mainExecutor) {
        return new UpdateService(preferencesSupplier, environmentSupplier, apiClient, store,
                clock, timing, mainExecutor, newScheduler());
    }

    public void addListener(Consumer<UpdateSnapshot> listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(Consumer<UpdateSnapshot> listener) {
        if (listener != null) listeners.remove(listener);
    }

    public UpdateSnapshot snapshot() {
        return snapshot;
    }

    /** Запускает таймер авто-проверки; при выключенной авто-проверке запросов нет. */
    public void start() {
        boolean notify = false;
        synchronized (lock) {
            if (started || stopped) return;
            started = true;
            UpdatePreferences prefs = prefs();
            if (!prefs.autoCheck()) {
                if (snapshot.status() == UpdateStatus.NOT_CHECKED) {
                    snapshot = new UpdateSnapshot(UpdateStatus.AUTO_CHECK_DISABLED, null, null, null, 0L,
                            persisted.lastSuccessfulCheckMs(), false, false, UpdateFailure.NONE, null, 0L);
                    notify = true;
                }
            } else {
                scheduleAutoLocked(timing.initialDelayMs());
            }
        }
        if (notify) notifyListeners();
    }

    /** Вызывается версионным слоем после смены настроек авто-проверки или сервера. */
    public void refreshAutoCheck() {
        boolean notify = false;
        synchronized (lock) {
            if (stopped) return;
            UpdatePreferences prefs = prefs();
            if (!prefs.autoCheck()) {
                cancelAutoLocked();
                if (snapshot.status() == UpdateStatus.NOT_CHECKED) {
                    snapshot = new UpdateSnapshot(UpdateStatus.AUTO_CHECK_DISABLED, null, null, null, 0L,
                            persisted.lastSuccessfulCheckMs(), false, false, UpdateFailure.NONE, null, 0L);
                    notify = true;
                }
            } else if (started && activeCheckId == 0 && scheduledAuto == null
                    && snapshot.status() == UpdateStatus.AUTO_CHECK_DISABLED) {
                snapshot = UpdateSnapshot.initial(persisted.lastSuccessfulCheckMs());
                scheduleAutoLocked(timing.initialDelayMs());
                notify = true;
            }
        }
        if (notify) notifyListeners();
    }

    /**
     * Ручная проверка. Возвращает false, если проверка уже идёт или сработала
     * защита от частых нажатий.
     */
    public boolean checkNow() {
        boolean notify = false;
        synchronized (lock) {
            if (stopped || activeCheckId != 0) return false;
            long now = clock.millis();
            if (lastManualStartMs != Long.MIN_VALUE && now >= lastManualStartMs
                    && now - lastManualStartMs < timing.manualCooldownMs()) {
                return false;
            }
            lastManualStartMs = now;
            cancelAutoLocked();
            startCheckLocked(true);
            notify = true;
        }
        if (notify) notifyListeners();
        return true;
    }

    /** Скрыть уведомление на 24 часа; сохраняется между запусками. */
    public boolean snoozeCurrent() {
        synchronized (lock) {
            UpdateSnapshot current = snapshot;
            if (!current.hasAvailableUpdate()) return false;
            long until = clock.millis() + timing.snoozeMs();
            persisted = persisted.withSnoozeUntil(until);
            store.save(persisted);
            sessionAnnouncedVersion = null;
            sessionDismissedVersion = null;
            return true;
        }
    }

    /** Пропустить именно эту версию; более новая совместимая снова покажется. */
    public boolean skipCurrentVersion() {
        synchronized (lock) {
            UpdateSnapshot current = snapshot;
            if (!current.hasAvailableUpdate()) return false;
            persisted = persisted.withSkippedVersion(current.release().version());
            store.save(persisted);
            sessionAnnouncedVersion = null;
            sessionDismissedVersion = null;
            return true;
        }
    }

    /**
     * Закрыть всплывающее уведомление до следующего запуска (не постоянный отказ).
     */
    public void dismissNotification() {
        synchronized (lock) {
            UpdateSnapshot current = snapshot;
            if (current.hasAvailableUpdate()) {
                sessionDismissedVersion = current.release().version();
            }
        }
    }

    /**
     * Выдаёт уведомление один раз за сессию для текущего доступного обновления,
     * если уведомления включены, snooze истёк и версия не пропущена.
     */
    public UpdateSnapshot claimPendingNotification() {
        synchronized (lock) {
            if (stopped) return null;
            UpdatePreferences prefs = prefs();
            if (!prefs.notifications()) return null;
            UpdateSnapshot current = snapshot;
            if (!current.hasAvailableUpdate()) return null;
            String version = current.release().version();
            long now = clock.millis();
            if (persisted.snoozeUntilMs() > now) return null;
            if (isSuppressedBySkip(version)) return null;
            if (version.equals(sessionAnnouncedVersion) || version.equals(sessionDismissedVersion)) {
                return null;
            }
            sessionAnnouncedVersion = version;
            return current;
        }
    }

    /** Проверка, что уже показанная карточка всё ещё актуальна и не скрыта. */
    public boolean isNotificationActive(String version) {
        synchronized (lock) {
            if (stopped || version == null) return false;
            UpdatePreferences prefs = prefs();
            if (!prefs.notifications()) return false;
            if (version.equals(sessionDismissedVersion)) return false;
            UpdateSnapshot current = snapshot;
            if (!current.hasAvailableUpdate() || !version.equals(current.release().version())) return false;
            long now = clock.millis();
            if (persisted.snoozeUntilMs() > now) return false;
            return !isSuppressedBySkip(version);
        }
    }

    /**
     * Видно ли постоянное напоминание об обновлении (точка на кнопке BatClient
     * в главном меню и на вкладке «Обновление»): уведомления включены, обновление
     * есть, snooze истёк и версия не пропущена. Закрытие карточки на сессию
     * напоминание не скрывает — в отличие от {@link #isNotificationActive}.
     */
    public boolean isUpdateIndicatorVisible() {
        synchronized (lock) {
            if (stopped) return false;
            UpdatePreferences prefs = prefs();
            if (!prefs.notifications()) return false;
            UpdateSnapshot current = snapshot;
            if (!current.hasAvailableUpdate()) return false;
            long now = clock.millis();
            if (persisted.snoozeUntilMs() > now) return false;
            return !isSuppressedBySkip(current.release().version());
        }
    }

    private boolean isSuppressedBySkip(String version) {
        String skipped = persisted.skippedVersion();
        if (skipped == null) return false;
        SemVer offered = SemVer.tryParse(version);
        SemVer skippedSem = SemVer.tryParse(skipped);
        if (offered != null && skippedSem != null) {
            return offered.compareTo(skippedSem) <= 0;
        }
        return version.equals(skipped);
    }

    private void startCheckLocked(boolean manual) {
        UpdatePreferences prefs = prefs();
        UpdateEnvironment env = env();
        long now = clock.millis();
        long checkId = ++nextCheckId;
        activeCheckId = checkId;
        if (env == null) {
            snapshot = new UpdateSnapshot(UpdateStatus.SERVICE_UNAVAILABLE, null, null, null, now,
                    persisted.lastSuccessfulCheckMs(), manual, false, UpdateFailure.INVALID_RESPONSE, null, 0L);
            finishCheckLocked();
            return;
        }
        snapshot = new UpdateSnapshot(UpdateStatus.CHECKING, null, null, null, now,
                persisted.lastSuccessfulCheckMs(), manual, false, UpdateFailure.NONE, null, 0L);
        List<String> candidates = candidatesLocked(prefs);
        if (candidates.isEmpty()) {
            finishFailureLocked(prefs, manual, UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L));
            return;
        }
        attemptLocked(checkId, candidates, 0, manual, env, prefs, null);
    }

    private List<String> candidatesLocked(UpdatePreferences prefs) {
        UpdateMirror mode = prefs.mirror();
        if (mode == UpdateMirror.GLOBAL) return List.of(UpdateMirror.GLOBAL_ORIGIN);
        if (mode == UpdateMirror.RU) return List.of(UpdateMirror.RU_ORIGIN);
        List<String> candidates = new ArrayList<>(2);
        UpdateMirror remembered = UpdateMirror.fromSetting(persisted.rememberedMirror());
        if (remembered != UpdateMirror.AUTO) candidates.add(remembered.origin());
        for (String origin : UpdateMirror.OFFICIAL_ORIGINS) {
            if (!candidates.contains(origin)) candidates.add(origin);
        }
        return candidates;
    }

    /** Возвращает true, если запрос запущен; false — если все кандидаты в cooldown и проверка завершена. */
    private boolean attemptLocked(long checkId,
                                  List<String> candidates,
                                  int index,
                                  boolean manual,
                                  UpdateEnvironment env,
                                  UpdatePreferences prefs,
                                  UpdateCheckResult lastFailure) {
        long now = clock.millis();
        while (index < candidates.size()) {
            String origin = candidates.get(index);
            Long until = cooldownUntil.get(origin);
            if (until != null && until > now) {
                long remaining = until - now;
                UpdateCheckResult cooled = UpdateCheckResult.failure(
                        UpdateFailure.RATE_LIMITED, "COOLDOWN", remaining);
                if (lastFailure == null || lastFailure.failure() != UpdateFailure.RATE_LIMITED
                        || remaining < lastFailure.retryAfterMs()) {
                    lastFailure = cooled;
                }
                index++;
                if (prefs.mirror() != UpdateMirror.AUTO) break;
                continue;
            }
            CompletableFuture<UpdateCheckResult> future;
            try {
                future = apiClient.checkLatest(origin, env.minecraftVersion());
            } catch (RuntimeException e) {
                future = CompletableFuture.completedFuture(
                        UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L));
            }
            if (future == null) {
                future = CompletableFuture.completedFuture(
                        UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L));
            }
            currentFuture = future;
            final int currentIndex = index;
            final UpdateCheckResult previousFailure = lastFailure;
            future.whenComplete((result, error) ->
                    onAttemptComplete(checkId, origin, currentIndex, candidates, manual, env, prefs,
                            result, error, previousFailure));
            return true;
        }
        UpdateCheckResult failure = lastFailure != null ? lastFailure
                : UpdateCheckResult.failure(UpdateFailure.NETWORK, null, 0L);
        finishFailureLocked(prefs, manual, failure);
        return false;
    }

    private void onAttemptComplete(long checkId,
                                   String origin,
                                   int index,
                                   List<String> candidates,
                                   boolean manual,
                                   UpdateEnvironment env,
                                   UpdatePreferences prefs,
                                   UpdateCheckResult result,
                                   Throwable error,
                                   UpdateCheckResult previousFailure) {
        boolean notify = false;
        synchronized (lock) {
            if (stopped || checkId != activeCheckId) return;
            currentFuture = null;
            if (error != null || result == null) {
                result = UpdateCheckResult.failure(UpdateFailure.NETWORK, null, 0L);
            }
            long now = clock.millis();
            switch (result.kind()) {
                case FAILURE -> {
                    if (result.failure() == UpdateFailure.CANCELLED) {
                        finishFailureLocked(prefs, manual, result);
                        notify = true;
                        break;
                    }
                    if (result.failure() == UpdateFailure.RATE_LIMITED) {
                        long retry = clampRetryAfter(result.retryAfterMs());
                        if (retry > 0) cooldownUntil.put(origin, now + retry);
                    }
                    boolean canFallback = prefs.mirror() == UpdateMirror.AUTO && index + 1 < candidates.size();
                    if (canFallback) {
                        boolean startedNext = attemptLocked(checkId, candidates, index + 1, manual, env, prefs, result);
                        if (!startedNext) notify = true;
                        break;
                    }
                    finishFailureLocked(prefs, manual, result);
                    notify = true;
                }
                case NO_COMPATIBLE_RELEASE -> {
                    rememberSuccessLocked(origin, now);
                    snapshot = new UpdateSnapshot(UpdateStatus.NO_COMPATIBLE_RELEASE, null, null, origin, now,
                            now, manual, false, UpdateFailure.NONE, result.errorCode(), 0L);
                    finishCheckLocked();
                    notify = true;
                }
                case RELEASE -> {
                    rememberSuccessLocked(origin, now);
                    UpdateEvaluator.Evaluation evaluation = UpdateEvaluator.evaluate(result.release(), env);
                    UpdateSnapshot next = switch (evaluation.outcome()) {
                        case UPDATE_AVAILABLE -> new UpdateSnapshot(UpdateStatus.UPDATE_AVAILABLE,
                                result.release(), evaluation.artifact(), origin, now, now, manual, false,
                                UpdateFailure.NONE, null, 0L);
                        case UP_TO_DATE -> new UpdateSnapshot(UpdateStatus.UP_TO_DATE, null, null, origin, now,
                                now, manual, evaluation.installedNewer(), UpdateFailure.NONE, null, 0L);
                        case NO_COMPATIBLE_RELEASE -> new UpdateSnapshot(UpdateStatus.NO_COMPATIBLE_RELEASE,
                                null, null, origin, now, now, manual, false, UpdateFailure.NONE, null, 0L);
                    };
                    snapshot = next;
                    finishCheckLocked();
                    notify = true;
                }
            }
        }
        if (notify) notifyListeners();
    }

    private void rememberSuccessLocked(String origin, long now) {
        UpdateMirror concrete = UpdateMirror.forOrigin(origin);
        String mirror = concrete == null ? persisted.rememberedMirror() : concrete.settingName();
        persisted = persisted.withSuccessfulCheck(now, mirror);
        store.save(persisted);
    }

    private void finishFailureLocked(UpdatePreferences prefs, boolean manual, UpdateCheckResult failure) {
        long retryAfter = failure.failure() == UpdateFailure.RATE_LIMITED
                ? clampRetryAfter(failure.retryAfterMs()) : 0L;
        snapshot = new UpdateSnapshot(UpdateStatus.SERVICE_UNAVAILABLE, null, null, null,
                clock.millis(), persisted.lastSuccessfulCheckMs(), manual, false,
                failure.failure(), failure.errorCode(), retryAfter);
        finishCheckLocked();
    }

    private void finishCheckLocked() {
        activeCheckId = 0;
        currentFuture = null;
        if (started && !stopped && prefs().autoCheck()) {
            scheduleAutoLocked(timing.autoIntervalMs() + randomJitter());
        } else {
            cancelAutoLocked();
        }
    }

    private void scheduleAutoLocked(long delayMs) {
        cancelAutoLocked();
        if (!started || stopped || scheduler.isShutdown()) return;
        long delay = Math.max(0L, delayMs);
        try {
            scheduledAuto = scheduler.schedule(this::onAutoTick, delay, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void cancelAutoLocked() {
        if (scheduledAuto != null) {
            scheduledAuto.cancel(false);
            scheduledAuto = null;
        }
    }

    private long randomJitter() {
        long jitter = timing.autoJitterMs();
        if (jitter <= 0L) return 0L;
        return ThreadLocalRandom.current().nextLong(jitter + 1L);
    }

    private void onAutoTick() {
        boolean notify = false;
        synchronized (lock) {
            scheduledAuto = null;
            if (stopped || !started) return;
            if (!prefs().autoCheck()) return;
            if (activeCheckId != 0) return;   // текущая проверка сама назначит следующую
            startCheckLocked(false);
            notify = true;
        }
        if (notify) notifyListeners();
    }

    private UpdatePreferences prefs() {
        try {
            UpdatePreferences prefs = preferencesSupplier.get();
            return prefs == null ? UpdatePreferences.defaults() : prefs;
        } catch (RuntimeException e) {
            return UpdatePreferences.defaults();
        }
    }

    private UpdateEnvironment env() {
        try {
            return environmentSupplier.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private long clampRetryAfter(long ms) {
        if (ms <= 0L) return 0L;
        return Math.min(ms, timing.retryAfterMaxMs());
    }

    private void notifyListeners() {
        if (stopped || listeners.isEmpty()) return;
        try {
            mainExecutor.execute(() -> {
                if (stopped) return;
                UpdateSnapshot current = snapshot;
                for (Consumer<UpdateSnapshot> listener : listeners) {
                    try {
                        listener.accept(current);
                    } catch (RuntimeException ignored) {
                    }
                }
            });
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Останавливает таймер, отменяет текущий запрос, дожидается завершения
     * планировщика и закрывает HTTP-клиент. Идемпотентно.
     */
    public void shutdown() {
        CompletableFuture<UpdateCheckResult> toCancel;
        synchronized (lock) {
            if (stopped) return;
            stopped = true;
            started = false;
            activeCheckId = 0;
            cancelAutoLocked();
            toCancel = currentFuture;
            currentFuture = null;
        }
        if (toCancel != null) toCancel.cancel(true);
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
                scheduler.awaitTermination(1, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
        }
        try {
            apiClient.close();
        } catch (RuntimeException ignored) {
        }
    }
}
