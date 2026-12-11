package com.wairesd.batmine.batclient.core.quickchat;

import com.wairesd.batmine.batclient.core.config.ClientSettings;

/**
 * Состояние повторов биндов: переход «отпущено → нажато» и режим
 * «зажать и спамить».
 *
 * <p>Владеет всем состоянием опроса ({@code wasPressed}, {@code repeatCooldown}),
 * поэтому версионный адаптер обязан лишь сообщить, что сейчас зажато, и принять
 * сигнал выстрела. Порядок операций и индексы сохранены побуквенно: состояние
 * привязано к индексу слота в массивах настроек, и его перестановка изменила бы
 * поведение на живом конфиге (§8: не менять поведение биндов без необходимости).</p>
 */
public final class QuickChatRepeats {

    /** Верхняя граница интервала в редакторе (нижняя — {@link ClientSettings#MIN_REPEAT_INTERVAL_TICKS}). */
    public static final int UI_INTERVAL_MAX = 100;

    /** Опрос ввода конкретной платформы: клавиатура и кнопки мыши (колесо — событием). */
    public interface InputProbe {
        boolean keyDown(int keyCode);
        boolean mouseDown(int button);
    }

    /** Сигнал «сработал слот i» — отправка остаётся у вызывающего. */
    public interface Sink {
        void fire(int slot);
    }

    // wasPressed: предыдущее состояние «нажато» для edge-detection (клавиши и кнопки мыши).
    private boolean[] wasPressed = new boolean[0];
    // repeatCooldown: сколько тиков осталось до следующего повтора в режиме «зажать и спамить».
    private int[] repeatCooldown = new int[0];

    /**
     * Один тик поллинга: вызывается из {@code ClientTickEvents.END_CLIENT_TICK}.
     * Проверки «в игре ли игрок» и «открыт ли экран» остаются у адаптера.
     */
    public void tick(ClientSettings s, InputProbe probe, Sink sink) {
        int count = QuickChatBinds.slotCount(s);

        // Расширяем массивы состояний, если биндов стало больше
        if (wasPressed.length < count) {
            boolean[] resized = new boolean[count];
            System.arraycopy(wasPressed, 0, resized, 0, wasPressed.length);
            wasPressed = resized;
        }
        if (repeatCooldown.length < count) {
            int[] resized = new int[count];
            System.arraycopy(repeatCooldown, 0, resized, 0, repeatCooldown.length);
            repeatCooldown = resized;
        }

        // Интервал повтора в тиках (защита от нуля/отрицательных значений).
        int interval = effectiveInterval(s.quickChatRepeatIntervalTicks);
        int[]    keys  = s.quickChatKeys;
        boolean[] rep  = s.quickChatRepeat;

        for (int i = 0; i < count; i++) {
            int code = keys[i];
            if (BindCode.isUnset(code) || BindCode.isScroll(code)) {
                // Колёсико обрабатывается событием (fireScroll), не поллингом.
                wasPressed[i] = false;
                repeatCooldown[i] = 0;
                continue;
            }

            boolean pressed = BindCode.isMouse(code)
                ? probe.mouseDown(BindCode.mouseButton(code))
                : probe.keyDown(code);

            boolean repeat = rep != null && i < rep.length && rep[i];

            if (pressed && !wasPressed[i]) {
                // Переход «отпущено -> нажато»: всегда стреляем сразу.
                sink.fire(i);
                repeatCooldown[i] = interval;
            } else if (pressed && repeat) {
                // Клавиша удерживается и включён режим спама: повтор по интервалу.
                if (--repeatCooldown[i] <= 0) {
                    sink.fire(i);
                    repeatCooldown[i] = interval;
                }
            }

            wasPressed[i] = pressed;
        }
    }

    /**
     * Прокрутка колеса: стреляют все слоты, назначенные на это направление.
     * {@code vertical > 0} — вверх.
     */
    public void fireScroll(ClientSettings s, double vertical, Sink sink) {
        int target = BindCode.scrollCode(vertical);
        if (target == BindCode.UNSET) return;
        int count = QuickChatBinds.slotCount(s);
        int[] keys = s.quickChatKeys;
        for (int i = 0; i < count; i++) {
            if (keys[i] == target) {
                sink.fire(i);
            }
        }
    }

    /** Интервал, использованный на практике: не меньше {@link ClientSettings#MIN_REPEAT_INTERVAL_TICKS}. */
    public static int effectiveInterval(int configuredTicks) {
        return Math.max(ClientSettings.MIN_REPEAT_INTERVAL_TICKS, configuredTicks);
    }

    /** Границы шага (−/+) в редакторе интервала, общие для обеих версий. */
    public static int clampInterval(int ticks) {
        return Math.min(UI_INTERVAL_MAX, effectiveInterval(ticks));
    }
}
