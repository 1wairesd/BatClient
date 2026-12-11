package com.wairesd.batmine.batclient.core.chat;

/**
 * Runtime-состояние перетаскивания и изменения размера чат-окна.
 *
 * <p>Раньше эти поля жили прямо в {@code ChatManager} (12 мутабельных public-полей)
 * и изменялись из миксина. Теперь арифметика жеста замкнута здесь: миксин только
 * сообщает координаты, а {@link #move(int, int, int)} сам решает, что менять.</p>
 */
public final class ChatInteraction {

    /** Минимальная ширина окна при ресайзе. */
    public static final int MIN_WIDTH = 100;
    /** Минимальная высота окна при ресайзе. */
    public static final int MIN_HEIGHT = 30;
    /** Толщина зоны захвата края окна. */
    public static final int EDGE = 4;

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

    public boolean isDragging() {
        return dragging;
    }

    public boolean isResizing() {
        return resizing;
    }

    /** Начало перетаскивания за шапку. {@code bottomY} — абсолютный нижний край окна. */
    public void beginDrag(ChatWindow win, double mouseX, double mouseY, int bottomY) {
        target      = win;
        dragging    = true;
        resizing    = false;
        resizeRight = false;
        resizeTop   = false;
        offsetX     = (int) mouseX - win.x;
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
     *
     * @param screenHeight высота экрана в масштабированных пикселях
     */
    public void move(int mouseX, int mouseY, int screenHeight) {
        ChatWindow win = target;
        if (win == null) return;

        if (dragging) {
            win.x = mouseX - offsetX;
            // новый нижний край = mouseY - offsetY; win.y = screenHeight - bottom
            win.y = screenHeight - (mouseY - offsetY);
        } else if (resizing) {
            int dx = mouseX - startMouseX;
            int dy = mouseY - startMouseY;
            if (resizeRight) win.width  = Math.max(MIN_WIDTH, startWidth + dx);
            if (resizeTop)   win.height = Math.max(MIN_HEIGHT, startHeight - dy);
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
