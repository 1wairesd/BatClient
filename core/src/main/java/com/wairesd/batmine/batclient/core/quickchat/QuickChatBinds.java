package com.wairesd.batmine.batclient.core.quickchat;

import com.wairesd.batmine.batclient.core.config.ClientSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Перевод между моделью биндов ({@link QuickChatBind}) и форматом настроек —
 * тремя параллельными массивами {@code quickChatCommands}/{@code quickChatKeys}/
 * {@code quickChatRepeat}.
 *
 * <p>Массивы в конфиге сохранены намеренно (§8 — обратная совместимость
 * существующих конфигураций): весь остальной код работает со списком биндов,
 * а форма хранения известна в единственном месте.</p>
 *
 * <p>Поллинг ввода идёт по <b>сырым</b> слотам ({@link #slotCount} и
 * {@link #commandAt}), а не по отфильтрованному списку: состояние повторов
 * привязано к индексу массива, и сдвиг индексов из-за пустой команды мог бы
 * дать лишний или пропущенный выстрел — прежний код вёл себя именно так.</p>
 */
public final class QuickChatBinds {

    private QuickChatBinds() {}

    /** Количество согласованных слотов: минимум команд и клавиш (как до рефакторинга). */
    public static int slotCount(ClientSettings s) {
        String[] cmds = s.quickChatCommands;
        int[]    keys = s.quickChatKeys;
        if (cmds == null || keys == null) return 0;
        return Math.min(cmds.length, keys.length);
    }

    /** Команда слота или {@code null}, если слота нет (выход за массив — прежняя проверка). */
    public static String commandAt(ClientSettings s, int slot) {
        String[] cmds = s.quickChatCommands;
        if (cmds == null || slot < 0 || slot >= cmds.length) return null;
        return cmds[slot];
    }

    /** Слотов с непустой командой — для счётчиков и предпросмотра в UI. */
    public static int countFilled(ClientSettings s) {
        int count = slotCount(s);
        String[] cmds = s.quickChatCommands;
        int n = 0;
        for (int i = 0; i < count; i++) {
            String cmd = cmds[i];
            if (cmd != null && !cmd.isBlank()) n++;
        }
        return n;
    }

    /**
     * Список биндов для редактора: пустые команды в конфиге не показываются
     * (прежнее поведение экрана), код и repeat берутся из того же индекса,
     * repeat дополняется {@code false}, если массив короче.
     */
    public static List<QuickChatBind> read(ClientSettings s) {
        List<QuickChatBind> binds = new ArrayList<>();
        int count = slotCount(s);
        String[] cmds = s.quickChatCommands;
        int[]    keys = s.quickChatKeys;
        boolean[] rep = s.quickChatRepeat;
        for (int i = 0; i < count; i++) {
            String cmd = cmds[i];
            if (cmd == null || cmd.isBlank()) continue;
            boolean repeat = rep != null && i < rep.length && rep[i];
            binds.add(new QuickChatBind(cmd, keys[i], repeat));
        }
        return binds;
    }

    /**
     * Разовая запись всех биндов в настройки. Вызывать только внутри
     * {@link ClientSettings#update} — отдельная точка записи (§10).
     */
    public static void write(ClientSettings s, List<QuickChatBind> binds) {
        int size = binds.size();
        String[]  cmds = new String[size];
        int[]     keys = new int[size];
        boolean[] rep  = new boolean[size];
        for (int i = 0; i < size; i++) {
            QuickChatBind bind = binds.get(i);
            cmds[i] = bind.command();
            keys[i] = bind.code();
            rep[i]  = bind.repeat();
        }
        s.quickChatCommands = cmds;
        s.quickChatKeys     = keys;
        s.quickChatRepeat   = rep;
    }
}
