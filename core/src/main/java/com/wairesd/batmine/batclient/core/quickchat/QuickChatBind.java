package com.wairesd.batmine.batclient.core.quickchat;

/**
 * Один бинд быстрого чата: текст команды, код триггера и режим «зажать и спамить».
 *
 * <p>Заменяет три параллельных массива настроек ({@code quickChatCommands},
 * {@code quickChatKeys}, {@code quickChatRepeat}) на единую модель: слот больше
 * нельзя рассогласовать, а {@link QuickChatBinds} переводит модель в массивы и
 * обратно только на границе с форматом конфига (обратная совместимость — §8).</p>
 *
 * <p>Поля изменяемы: редактор биндов правит их на месте по мере ввода.</p>
 */
public final class QuickChatBind {

    private String command;
    private int code;
    private boolean repeat;

    public QuickChatBind(String command, int code, boolean repeat) {
        this.command = command;
        this.code = code;
        this.repeat = repeat;
    }

    /** Новый слот из UI: пустая команда, бинд не назначен, спам выключен. */
    public static QuickChatBind empty() {
        return new QuickChatBind("", BindCode.UNSET, false);
    }

    public String command() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    /** Код бинда в схеме {@link BindCode}. */
    public int code() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    /** true — удерживание триггера повторяет команду с интервалом. */
    public boolean repeat() {
        return repeat;
    }

    public void setRepeat(boolean repeat) {
        this.repeat = repeat;
    }

    public boolean toggleRepeat() {
        repeat = !repeat;
        return repeat;
    }

    /** Команда не задана — слот ничего не отправляет и скрыт в редакторе. */
    public boolean isEmpty() {
        return command == null || command.isBlank();
    }
}
