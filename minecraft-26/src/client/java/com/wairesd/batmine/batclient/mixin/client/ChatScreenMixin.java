package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.MouseButtonTracker;
import com.wairesd.batmine.batclient.client.chat.BatChatRenderer;
import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.client.chat.ChatTab;
import com.wairesd.batmine.batclient.client.chat.ChatWindow;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {

    // При закрытии чата сбрасываем прокрутку к низу — как ванильный ChatHud.resetScroll().
    // Иначе после пролистывания вверх и закрытия чат остаётся на старой позиции
    // и новые сообщения не видны.
    @Inject(method = "removed", at = @At("HEAD"))
    private void batclient$resetScrollOnClose(CallbackInfo ci) {
        ChatManager mgr = ChatManager.get();
        if (mgr.enabled) mgr.resetScroll();
    }

    private static final int MIN_W = 100;
    private static final int MIN_H = 30;
    private static final int EDGE  = 4;

    /** Абсолютный Y нижнего края окна (win.y = расстояние от низа экрана). */
    private static int winBottom(ChatWindow win) {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight() - win.y;
    }

    // ── Клик: старт drag / resize / выбор вкладки ─────────────────────────────
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void batclient$mouseClicked(MouseButtonEvent click, boolean bl,
                                        CallbackInfoReturnable<Boolean> cir) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;

        double mx = click.x(), my = click.y();
        // 26.x: нумерация кнопок SDL — ЛКМ=1, ПКМ=3 (ванильный isValidClickButton сравнивает с 1).
        int button = click.button();

        // ── ПКМ = копирование сообщения ───────────────────────────────────────
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (mgr.copyEnabled && BatChatRenderer.get().handleCopyClick(mx, my)) {
                cir.setReturnValue(true);
                return;
            }
            return;
        }

        // Дальше — только ЛКМ
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;

        // 1. Клик по вкладке
        if (BatChatRenderer.get().handleTabClick(mx, my)) {
            cir.setReturnValue(true);
            return;
        }

        var windows = mgr.getWindows();

        // 2. Клик по title bar → перетаскивание окна (работает всегда, даже с текстом)
        for (int i = windows.size() - 1; i >= 0; i--) {
            ChatWindow win = windows.get(i);
            int[] tb = BatChatRenderer.titleBarBounds(win);
            if (mx >= tb[0] && mx <= tb[2] && my >= tb[1] && my <= tb[3]) {
                mgr.dragging = true; mgr.activeWindow = win;
                mgr.dragOffX = (int) mx - win.x;
                int y2 = winBottom(win);
                mgr.dragOffY = (int) my - y2;
                cir.setReturnValue(true);
                return;
            }
        }

        // 3. Клик по стилю в теле чата (кнопка/ссылка/команда)
        if (BatChatRenderer.get().handleStyleClick(mx, my)) {
            cir.setReturnValue(true);
            return;
        }

        // 4. Resize за края окна
        for (int i = windows.size() - 1; i >= 0; i--) {
            ChatWindow win = windows.get(i);
            int x1 = win.x, x2 = win.x + win.width;
            int y2 = winBottom(win);
            int y1 = y2 - (int)(win.height * win.scale);
            if (mx < x1 - EDGE || mx > x2 + EDGE || my < y1 - EDGE || my > y2 + EDGE) continue;

            boolean onRight = mx >= x2 - EDGE;
            boolean onTop   = my <= y1 + EDGE;
            if (onRight || onTop) {
                mgr.resizing = true; mgr.activeWindow = win;
                mgr.resizeRight = onRight; mgr.resizeTop = onTop;
                mgr.startW = win.width; mgr.startH = win.height;
                mgr.startMX = (int) mx; mgr.startMY = (int) my;
                cir.setReturnValue(true);
                return;
            }
        }
    }

    // ── extractRenderState: drag/resize каждый кадр ────────────────────────────
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void batclient$render(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                                   float delta, CallbackInfo ci) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;
        ChatWindow win = mgr.activeWindow;
        if (win == null) return;

        // 26.x: glfw-поллинга нет — состояние ЛКМ копит MouseButtonTrackerMixin.
        boolean down = MouseButtonTracker.isPressed(InputConstants.MOUSE_BUTTON_LEFT);
        if (!down) {
            mgr.dragging = false; mgr.resizing = false; mgr.activeWindow = null;
            mgr.save();
            return;
        }

        int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();

        if (mgr.dragging) {
            win.x = mouseX - mgr.dragOffX;
            // новый нижний край = mouseY - dragOffY; win.y = screenH - bottom
            int newBottom = mouseY - mgr.dragOffY;
            win.y = screenH - newBottom;
        } else if (mgr.resizing) {
            int dw = mouseX - mgr.startMX;
            int dh = mouseY - mgr.startMY;
            if (mgr.resizeRight) win.width  = Math.max(MIN_W, mgr.startW + dw);
            if (mgr.resizeTop)   win.height = Math.max(MIN_H, mgr.startH - dh);
        }
    }

    // ── extractRenderState TAIL: hover-подсказки (tooltip ссылки/предмета) ──────
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void batclient$renderHover(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                                        float delta, CallbackInfo ci) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;
        BatChatRenderer.get().renderHover(ctx, mouseX, mouseY);
    }

    // ── Скролл истории (по несколько строк, как в клиентах) ────────────────────
    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void batclient$mouseScrolled(double mx, double my,
                                          double hAmt, double vAmt,
                                          CallbackInfoReturnable<Boolean> cir) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;

        // Shift замедляет до 1 строки (как ванила), иначе 4 строки за прокрутку
        boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                     || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        int step = shift ? 1 : 4;

        for (ChatWindow win : mgr.getWindows()) {
            int x1 = win.x, x2 = win.x + win.width;
            int y2 = winBottom(win);
            int y1 = y2 - (int)(win.height * win.scale);
            if (mx >= x1 && mx <= x2 && my >= y1 && my <= y2) {
                ChatTab tab = win.getSelectedTab();
                if (tab != null) {
                    int dir = (int) Math.signum(vAmt);
                    tab.scroll = Math.max(0, tab.scroll + dir * step);
                }
                cir.setReturnValue(true);
                return;
            }
        }
    }
}
