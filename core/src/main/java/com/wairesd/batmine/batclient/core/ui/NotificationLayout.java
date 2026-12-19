package com.wairesd.batmine.batclient.core.ui;

import java.util.List;

/**
 * Размещение компактной карточки уведомления об обновлении рядом с кнопкой
 * BatClient в главном меню (§11). Карточка никогда не перекрывает якорь и
 * известные препятствия (ванильные кнопки); если безопасного места нет,
 * размещение отсутствует — уведомление просто не рисуется.
 */
public final class NotificationLayout {

    public static final int CARD_WIDTH = 160;
    public static final int CARD_HEIGHT = 28;
    /** Зазор между карточкой и якорем. */
    public static final int GAP = 3;
    /** Минимальный отступ от краёв экрана. */
    public static final int MARGIN = 2;

    // ── Внутренняя геометрия карточки (от её верхнего левого угла) ────────────
    /** Пиктограмма обновления слева от заголовка. */
    public static final int ICON_X = 6;
    public static final int ICON_Y = 4;
    /** Заголовок «Обновление …». */
    public static final int TITLE_X = 18;
    public static final int TITLE_Y = 4;
    /** Крестик закрытия в правом верхнем углу. */
    public static final int CLOSE_W = 14;
    public static final int CLOSE_H = 14;
    /** Предельная ширина заголовка: до крестика минус зазор 2 px. */
    public static final int TITLE_MAX_W = CARD_WIDTH - TITLE_X - CLOSE_W - 2;
    /** Кнопка «Открыть» под заголовком. */
    public static final int ACTION_X = 6;
    public static final int ACTION_Y = 15;
    public static final int ACTION_W = CARD_WIDTH - 12;
    public static final int ACTION_H = 11;

    private NotificationLayout() {}

    /** Прямоугольник в координатах GUI. */
    public record Rect(int x, int y, int width, int height) {

        public Rect {
            if (width < 0 || height < 0) {
                throw new IllegalArgumentException("Отрицательный размер прямоугольника");
            }
        }

        public int right() { return x + width; }
        public int bottom() { return y + height; }

        /** Строгое пересечение: касание краями пересечением не считается. */
        public boolean intersects(Rect other) {
            if (other == null) return false;
            return x < other.right() && right() > other.x
                    && y < other.bottom() && bottom() > other.y;
        }
    }

    /** Верхний левый угол размещённой карточки. */
    public record Placement(int x, int y) {}

    public static Placement place(Rect anchor, List<Rect> obstacles, int screenW, int screenH) {
        return place(anchor, obstacles, screenW, screenH, CARD_WIDTH, CARD_HEIGHT);
    }

    /**
     * Пробует позиции справа, слева, снизу и сверху от якоря. Каждая
     * прижимается к отступам экрана, после чего проверяется на пересечение с
     * якорем и препятствиями. Возвращает первую безопасную или {@code null}.
     */
    public static Placement place(Rect anchor, List<Rect> obstacles, int screenW, int screenH,
                                  int cardW, int cardH) {
        if (anchor == null || screenW <= 0 || screenH <= 0 || cardW <= 0 || cardH <= 0) return null;
        int maxX = screenW - MARGIN - cardW;
        int maxY = screenH - MARGIN - cardH;
        if (maxX < MARGIN || maxY < MARGIN) return null;

        int midY = anchor.y() + anchor.height() / 2 - cardH / 2;
        int midX = anchor.x() + anchor.width() / 2 - cardW / 2;
        int[][] candidates = {
                { anchor.right() + GAP, midY },
                { anchor.x() - GAP - cardW, midY },
                { midX, anchor.bottom() + GAP },
                { midX, anchor.y() - GAP - cardH }
        };
        for (int[] candidate : candidates) {
            int x = clamp(candidate[0], MARGIN, maxX);
            int y = clamp(candidate[1], MARGIN, maxY);
            Rect rect = new Rect(x, y, cardW, cardH);
            if (rect.intersects(anchor)) continue;
            if (intersectsAny(rect, obstacles)) continue;
            return new Placement(x, y);
        }
        return null;
    }

    private static boolean intersectsAny(Rect rect, List<Rect> obstacles) {
        if (obstacles == null || obstacles.isEmpty()) return false;
        for (Rect obstacle : obstacles) {
            if (obstacle != null && rect.intersects(obstacle)) return true;
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }
}
