package com.wairesd.batmine.batclient.core.config;

import com.wairesd.batmine.batclient.core.render.HologramOcclusionMode;
import java.util.function.Consumer;

/**
 * Модель настроек клиента без единой зависимости от Minecraft.
 *
 * <p>Имена, порядок объявления и значения по умолчанию совпадают с прежним
 * {@code BatClientConfig}, поэтому уже написанный {@code batclient.json}
 * читается и перезаписывается без изменений. Поля оставлены открытыми
 * сознательно: их ~85 раз читают mixins и экраны каждый кадр, а getter-обёртки
 * добавили бы только шум. Менять их напрямую из UI больше не нужно — для этого
 * есть {@link #update}, который валидирует и сохраняет одним вызовом.</p>
 *
 * <p>Версионный слой ({@code BatClientConfig}) наследует этот класс, поэтому все
 * прежние вызовы {@code BatClientConfig.get().поле} продолжают работать.</p>
 */
public class ClientSettings {

    // ── Оптимизации рендера ────────────────────────────────────────────────────
    public boolean hologramOcclusion     = true;
    /** {@code LINE} | {@code WHOLE} | {@code PIXEL} — другие значения не подменяем, см. {@link #validate()}. */
    public String  hologramOcclusionMode = HologramOcclusionMode.DEFAULT;
    public boolean particleCulling       = true;
    public boolean packetDeduplication   = true;
    public boolean textRenderCache       = true;
    public boolean invisibleArmorStandSkip = true;

    // ── Физган ────────────────────────────────────────────────────────────────
    public boolean physgunScrollLock     = true;
    public boolean physgunBeam           = true;
    public boolean physgunRaiseArms        = false;
    // Ствол пушки относительно кисти в системе руки (пиксели модели): x вбок, y вдоль руки вниз, z вперёд.
    // Значения «из коробки» объявлены один раз: их используют и поля, и /batmuzzle reset,
    // иначе сброс тихонько разойдётся с дефолтом нового конфига.
    public static final double DEFAULT_PHYSGUN_HAND_X = -1.5;
    public static final double DEFAULT_PHYSGUN_HAND_Y = 24.0;
    public static final double DEFAULT_PHYSGUN_HAND_Z = -3.0;
    // Первое лицо: ствол относительно камеры (блоки): вправо / вниз / вперёд. Команда /batmuzzle fp.
    public static final double DEFAULT_PHYSGUN_FP_RIGHT = 0.30;
    public static final double DEFAULT_PHYSGUN_FP_DOWN = 0.25;
    public static final double DEFAULT_PHYSGUN_FP_FORWARD = 0.60;

    // Луч идёт от точки physgunHand* и двигается вместе с рукой. Подбирается командой /batmuzzle.
    public double  physgunHandX          = DEFAULT_PHYSGUN_HAND_X;
    public double  physgunHandY          = DEFAULT_PHYSGUN_HAND_Y;
    public double  physgunHandZ          = DEFAULT_PHYSGUN_HAND_Z;
    public double  physgunFpRight        = DEFAULT_PHYSGUN_FP_RIGHT;
    public double  physgunFpDown         = DEFAULT_PHYSGUN_FP_DOWN;
    public double  physgunFpForward      = DEFAULT_PHYSGUN_FP_FORWARD;
    // Запасная точка, если модель игрока в этом кадре не рисовалась: вбок / вперёд / вверх от ног (блоки).
    public double  physgunMuzzleSide     = 0.4;
    public double  physgunMuzzleForward  = 0.6;
    public double  physgunMuzzleHeight   = 0.0;

    // Viewmodel (как в CS): смещения рук от первого лица в блоках. 0 = позиции игры.
    // physgun* — когда в руках физган, hand* — всё остальное и пустая рука. fov 0 = дефолт игры.
    public double  physgunViewX = 0, physgunViewY = 0, physgunViewZ = 0, physgunViewFov = 0;
    public double  handViewX    = 0, handViewY    = 0, handViewZ    = 0, handViewFov    = 0;

    // ── Быстрый чат ───────────────────────────────────────────────────────────
    public String[]  quickChatCommands = new String[0];
    /** Номера клавиш в нумерации своей версии: GLFW в 1.21, SDL/InputConstants в 26.x. */
    public int[]     quickChatKeys     = new int[0];
    // Режим "зажать и спамить": пока клавиша слота зажата, команда повторяется.
    // Параллельный массив к quickChatCommands/quickChatKeys (по слотам).
    public boolean[] quickChatRepeat   = new boolean[0];
    // Как часто повторять команду при зажатии (в игровых тиках, 20 тиков = 1 сек).
    // Минимум зажимается в validate(), чтобы не спамить каждый тик и не ловить антифлуд.
    public int       quickChatRepeatIntervalTicks = 4;

    // ── Discord RPC ───────────────────────────────────────────────────────────
    public boolean discordRpcEnabled = true;
    public String  discordAppId      = "";   // Discord Application ID (оставить пустым = дефолт)
    public String  discordRpcDetails = "";   // Переопределить строку Details (пустое = авто)
    public String  discordRpcState   = "BatMine"; // Строка State

    // ── Проверка обновлений ───────────────────────────────────────────────────
    /** Сервер проверки обновлений по умолчанию. */
    public static final String DEFAULT_UPDATE_SERVER = "AUTO";
    public boolean updateAutoCheck    = true;
    public boolean updateNotifications = true;
    /** {@code AUTO} | {@code GLOBAL} | {@code RU}; неизвестное значение чинится в AUTO. */
    public String  updateServer       = DEFAULT_UPDATE_SERVER;

    /** Минимально допустимый интервал повтора, тиков. */
    public static final int MIN_REPEAT_INTERVAL_TICKS = 1;

    /** Куда уходит конфигурация; реализация владеет путём и диагностикой ошибок. */
    public interface Store {
        void write(ClientSettings settings);
        void read(ClientSettings settings);
    }

    /**
     * Пустое хранилище по умолчанию — чтобы {@link #save()} до инициализации был безвреден.
     *
     * <p>{@code transient} обязателен: без модификатора Gson считал поле частью
     * формата и писал в {@code batclient.json} ключ {@code "store": {}}, а прочитать
     * его обратно не мог (интерфейсы не инстанцируются). Любое служебное поле без
     * {@code transient} превращает первую же запись конфига в битый конфиг.</p>
     */
    private transient Store store = new Store() {
        @Override public void write(ClientSettings settings) {}
        @Override public void read(ClientSettings settings) {}
    };

    public void setStore(Store store) {
        this.store = store;
    }

    /** Сохранить текущие значения. Решения о валидации здесь нет — вызывающий обязан её выполнить. */
    public void save() {
        store.write(this);
    }

    /** Загрузить значения из хранилища (версионный слой читает свой файл). */
    public void load() {
        store.read(this);
    }

    /**
     * Единая точка изменения настройки из UI: правка + валидация + сохранение.
     *
     * <p>Заменяет обязательную пару «записать в поле, потом не забыть save()».</p>
     */
    public void update(Consumer<ClientSettings> change) {
        change.accept(this);
        validate();
        save();
    }

    /**
     * Приводит модель в согласованное состояние после произвольного JSON.
     *
     * <p>Чинит только то, что иначе упало бы: {@code null} в строках и массивах,
     * нулевой интервал повтора. Незнакомое значение {@code hologramOcclusionMode}
     * остаётся как есть — прежний код трактовал его как «не PIXEL», подмена
     * изменила бы поведение на отредактированном вручную конфиге.</p>
     */
    public void validate() {
        normalizeQuickChat();
        if (quickChatRepeatIntervalTicks < MIN_REPEAT_INTERVAL_TICKS) {
            quickChatRepeatIntervalTicks = MIN_REPEAT_INTERVAL_TICKS;
        }
        if (hologramOcclusionMode == null) hologramOcclusionMode = HologramOcclusionMode.DEFAULT;
        if (discordAppId      == null) discordAppId      = "";
        if (discordRpcDetails == null) discordRpcDetails = "";
        if (discordRpcState   == null) discordRpcState   = "BatMine";
        updateServer = normalizeUpdateServer(updateServer);
    }

    private static String normalizeUpdateServer(String raw) {
        if (raw == null) return DEFAULT_UPDATE_SERVER;
        String value = raw.trim();
        if (value.equalsIgnoreCase("AUTO")) return "AUTO";
        if (value.equalsIgnoreCase("GLOBAL")) return "GLOBAL";
        if (value.equalsIgnoreCase("RU")) return "RU";
        return DEFAULT_UPDATE_SERVER;
    }

    /**
     * Выравнивает длины параллельных массивов биндов (commands/keys/repeat).
     * За общую длину берётся минимум commands/keys; repeat дополняется false
     * (старые конфиги без этого поля), а лишние элементы обрезаются.
     */
    public void normalizeQuickChat() {
        if (quickChatCommands == null) quickChatCommands = new String[0];
        if (quickChatKeys     == null) quickChatKeys     = new int[0];
        if (quickChatRepeat   == null) quickChatRepeat   = new boolean[0];

        int len = Math.min(quickChatCommands.length, quickChatKeys.length);
        if (len == quickChatCommands.length && len == quickChatKeys.length
                && len == quickChatRepeat.length) {
            return;   // уже согласовано — не плодим новые массивы на каждый вызов
        }

        String[]  cmds = new String[len];
        int[]     keys = new int[len];
        boolean[] rep  = new boolean[len];
        System.arraycopy(quickChatCommands, 0, cmds, 0, len);
        System.arraycopy(quickChatKeys,     0, keys, 0, len);
        System.arraycopy(quickChatRepeat, 0, rep, 0, Math.min(len, quickChatRepeat.length));

        quickChatCommands = cmds;
        quickChatKeys     = keys;
        quickChatRepeat   = rep;
    }

    /**
     * Переносит значения другой копии в этот объект — чтобы версионный слой
     * загружал конфиг в уже живой синглтон, а не подменял его.
     */
    public void copyFrom(ClientSettings src) {
        if (src == null || src == this) return;
        hologramOcclusion        = src.hologramOcclusion;
        hologramOcclusionMode    = src.hologramOcclusionMode;
        particleCulling          = src.particleCulling;
        packetDeduplication      = src.packetDeduplication;
        textRenderCache          = src.textRenderCache;
        invisibleArmorStandSkip  = src.invisibleArmorStandSkip;
        physgunScrollLock        = src.physgunScrollLock;
        physgunBeam              = src.physgunBeam;
        physgunRaiseArms         = src.physgunRaiseArms;
        physgunHandX             = src.physgunHandX;
        physgunHandY             = src.physgunHandY;
        physgunHandZ             = src.physgunHandZ;
        physgunFpRight           = src.physgunFpRight;
        physgunFpDown            = src.physgunFpDown;
        physgunFpForward         = src.physgunFpForward;
        physgunMuzzleSide        = src.physgunMuzzleSide;
        physgunMuzzleForward     = src.physgunMuzzleForward;
        physgunMuzzleHeight      = src.physgunMuzzleHeight;
        physgunViewX             = src.physgunViewX;
        physgunViewY             = src.physgunViewY;
        physgunViewZ             = src.physgunViewZ;
        physgunViewFov           = src.physgunViewFov;
        handViewX                = src.handViewX;
        handViewY                = src.handViewY;
        handViewZ                = src.handViewZ;
        handViewFov              = src.handViewFov;
        quickChatCommands        = src.quickChatCommands;
        quickChatKeys            = src.quickChatKeys;
        quickChatRepeat          = src.quickChatRepeat;
        quickChatRepeatIntervalTicks = src.quickChatRepeatIntervalTicks;
        discordRpcEnabled        = src.discordRpcEnabled;
        discordAppId             = src.discordAppId;
        discordRpcDetails        = src.discordRpcDetails;
        discordRpcState          = src.discordRpcState;
        updateAutoCheck          = src.updateAutoCheck;
        updateNotifications      = src.updateNotifications;
        updateServer             = src.updateServer;
    }

    /** Сброс viewmodel физгана к позициям игры. */
    public void resetPhysgunView() {
        physgunViewX = physgunViewY = physgunViewZ = physgunViewFov = 0;
    }

    /** Сброс viewmodel остальных предметов / пустой руки. */
    public void resetHandView() {
        handViewX = handViewY = handViewZ = handViewFov = 0;
    }

    /**
     * Сброс точки выхода луча к значениям из коробки — команда {@code /batmuzzle reset}.
     *
     * <p>Только правка полей; сохранением и валидацией занимается
     * {@link #update}.</p>
     */
    public void resetMuzzle() {
        physgunHandX    = DEFAULT_PHYSGUN_HAND_X;
        physgunHandY    = DEFAULT_PHYSGUN_HAND_Y;
        physgunHandZ    = DEFAULT_PHYSGUN_HAND_Z;
        physgunFpRight  = DEFAULT_PHYSGUN_FP_RIGHT;
        physgunFpDown   = DEFAULT_PHYSGUN_FP_DOWN;
        physgunFpForward = DEFAULT_PHYSGUN_FP_FORWARD;
    }
}
