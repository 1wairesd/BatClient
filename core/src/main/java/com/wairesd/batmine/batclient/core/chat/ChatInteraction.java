package com.wairesd.batmine.batclient.core.chat;

/**
 * Runtime-состояние перетаскивания и изменения размера чат-окна.
 *
 * <p>Раньше эти поля жили прямо в {@code ChatManager} (12 мутабельных public-полей)
 * и изменялись из миксина. Теперь арифметика жеста замкнута здесь: миксин только
 * сообщает координаты, а {@link #move(int, int, int, int)} сам решает, что менять
 * и как прижать окно к границам экрана ({@link ChatGeometry#place}).</p>
 */
public final class ChatInteraction {

    /** Толщина зоны захвата края окна. */
    public static final int EDGE = 4;
    /** Зазор до края экрана, в пределах которого окно прилипает к краю. */
    private static final int SNAP = ChatGeometry.EDGE_SNAP;

    private ChatWindow target;
    private boolean dragging;
    private boolean resizing;
    private boolean resizeRight;
    private boolean resizeTop;
    private int offsetX;
    private int offsetY;
    private int startWidth;
    private int startHeight;
    private int startMouseX;
    private int startMouseY;

    /** Окно, за которое сейчас держатся, либо {@code null}. */
    public ChatWindow target() {
        return target;
    }

    /** Идёт ли сейчас перетаскивание окна. */
    public boolean isDragging() {
        return dragging;
    }

    /** Идёт ли сейчас изменение размера окна. */
    public boolean isResizing() {
        return resizing;
    }

    /**
     * Начало перетаскивания за шапку.
     *
     * <p>{@code leftX}/{@code bottomY} — фактический левый и нижний края окна на
     * экране (из {@link ChatGeometry#place}): для окна, привязанного к правому или
     * верхнему краю, сохранённые {@code win.x/win.y} устарели, и смещение захвата
     * считается именно от показанной позиции.</p>
     */
    public void beginDrag(ChatWindow win, double mouseX, double mouseY, int leftX, int bottomY) {
        target      = win;
        dragging    = true;
        resizing    = false;
        resizeRight = false;
        resizeTop   = false;
        offsetX     = (int) mouseX - leftX;
        offsetY     = (int) mouseY - bottomY;
    }

    /** Начало ресайза за край. */
    public void beginResize(ChatWindow win, boolean right, boolean top, double mouseX, double mouseY) {
        target       = win;
        dragging     = false;
        resizing     = true;
        resizeRight  = right;
        resizeTop    = top;
        startWidth   = win.width;
        startHeight  = win.height;
        startMouseX  = (int) mouseX;
        startMouseY  = (int) mouseY;
    }

    /**
     * Применяет позицию мыши; вызывается каждый кадр, пока кнопка удерживается.
     * Окно при этом прижимается к границам экрана: утащить его за край или
     * растянуть шире/выше экрана нельзя. Окно, доведённое до правого или верхнего
     * края, прилипает к нему ({@link ChatWindow#anchorRight} / {@link ChatWindow#anchorTop})
     * и дальше следует за краем при изменении размера окна игры.
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     */
    public void move(int mouseX, int mouseY, int screenWidth, int screenHeight) {
        ChatWindow win = target;
        if (win == null) return;

        if (dragging) {
            // Ручное перетаскивание снимает привязку: позицию снова ведёт мышь.
            win.anchorRight = false;
            win.anchorTop = false;
            win.x = mouseX - offsetX;
            // новый нижний край = mouseY - offsetY; win.y = screenHeight - bottom
            win.y = screenHeight - (mouseY - offsetY);
            // Прижимаем к экрану: шапка и область сообщений остаются видимыми.
            ChatGeometry.Placement p = ChatGeometry.place(win, screenWidth, screenHeight);
            win.x = p.x();
            win.y = p.y();

            // Магнит: окно у самой границы экрана прилипает к ней и запоминает привязку.
            if (p.x() > SNAP && screenWidth - (p.x() + p.width()) <= SNAP) {
                win.x = Math.max(0, screenWidth - p.width());
                win.anchorRight = true;
            }
            int topGap = p.headerTop(screenHeight, ChatGeometry.HEADER_HEIGHT);
            if (p.y() > SNAP && topGap <= SNAP) {
                win.y = p.y() + topGap;
                win.anchorTop = true;
            }
        } else if (resizing) {
            int dx = mouseX - startMouseX;
            int dy = mouseY - startMouseY;
            if (resizeRight) {
                // Левый край фиксируем по фактической (прижатой) позиции, правый не
                // выпускаем за экран — окно растёт и ужимается только внутри него.
                // Пока правый край ведёт мышь, привязка к правому краю снята
                // (вернётся, если отпустить у самой границы — магнит ниже).
                ChatGeometry.Placement p = ChatGeometry.place(win, screenWidth, screenHeight);
                win.anchorRight = false;
                win.x = p.x();
                int maxW = Math.max(1, screenWidth - win.x);
                int minW = Math.min(ChatGeometry.MIN_WIDTH, maxW);
                win.width = ChatGeometry.clamp(startWidth + dx, minW, maxW);
                if (win.x > SNAP && screenWidth - (win.x + win.width) <= SNAP) {
                    win.width = maxW;
                    win.anchorRight = true;
                }
            }
            if (resizeTop) {
                // Низ окна остаётся на месте; для окна, прижатого к верху, берём его
                // фактическую позицию из place(), иначе нижний край прыгал бы к win.y.
                if (win.anchorTop) {
                    win.y = ChatGeometry.place(win, screenWidth, screenHeight).y();
                    win.anchorTop = false;
                }
                win.height = Math.max(ChatGeometry.MIN_HEIGHT, startHeight - dy);
                // Верх окна (шапка) не может уйти за верхнюю границу экрана.
                ChatGeometry.Placement p = ChatGeometry.place(win, screenWidth, screenHeight);
                win.y = p.y();
                win.height = p.height();
                int topGap = p.headerTop(screenHeight, ChatGeometry.HEADER_HEIGHT);
                if (p.y() > SNAP && topGap <= SNAP) {
                    win.y = p.y() + topGap;
                    win.anchorTop = true;
                }
            }
        }
    }

    /**
     * Отпускает хват.
     *
     * @return true, если до этого что-то двигали — геометрию окна нужно сохранить
     */
    public boolean release() {
        boolean hadTarget = target != null;
        target      = null;
        dragging    = false;
        resizing    = false;
        resizeRight = false;
        resizeTop   = false;
        return hadTarget;
    }
}
