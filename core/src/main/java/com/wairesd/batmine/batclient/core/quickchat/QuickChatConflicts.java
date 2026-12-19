package com.wairesd.batmine.batclient.core.quickchat;

import java.util.List;
import java.util.function.IntPredicate;

/**
 * Занятость клавиши бинда — правило подсветки в редакторе QuickChat.
 *
 * <p>Как в ванильном экране управления: клавиша «занята», если тот же код уже
 * назначен другому билду списка или какому-либо управлению игры. Проверка
 * «занято ли игрой» версионная (у каждой версии свой реестр назначений),
 * поэтому приходит предикатом; модель биндов и само правило — общие.</p>
 */
public final class QuickChatConflicts {

    private QuickChatConflicts() {}

    /**
     * Занят ли код слота {@code slot}: встречается у другого билда или назначен
     * игре. Неназначенный бинд ({@link BindCode#UNSET}) не занят никогда — даже
     * если предикат игры отвечает иначе; несуществующий слот тоже «не занят».
     */
    public static boolean isOccupied(List<QuickChatBind> binds, int slot, IntPredicate usedByGame) {
        if (binds == null || slot < 0 || slot >= binds.size()) return false;
        int code = binds.get(slot).code();
        if (BindCode.isUnset(code)) return false;
        for (int i = 0; i < binds.size(); i++) {
            if (i != slot && binds.get(i).code() == code) return true;
        }
        return usedByGame != null && usedByGame.test(code);
    }
}
