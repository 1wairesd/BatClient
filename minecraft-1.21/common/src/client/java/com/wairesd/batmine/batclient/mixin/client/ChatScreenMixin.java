package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.chat.BatChatRenderer;
import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.core.chat.ChatGeometry;
import com.wairesd.batmine.batclient.core.chat.ChatInteraction;
import com.wairesd.batmine.batclient.core.chat.ChatTab;
import com.wairesd.batmine.batclient.core.chat.ChatWindow;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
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

    // Геометрия окна и состояние жеста живут в ядре (ChatGeometry / ChatInteraction) —
    // здесь только сопоставление событий мыши с этими действиями.

    // ── Клик: старт drag / resize / выбор вкладки ─────────────────────────────
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void batclient$mouseClicked(Click click, boolean bl,
                                        CallbackInfoReturnable<Boolean> cir) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;

        double mx = click.x(), my = click.y();
        int button = click.button();

        // ── ПКМ = копирование сообщения ───────────────────────────────────────
        if (button == 1) {
            if (mgr.copyEnabled && BatChatRenderer.get().handleCopyClick(mx, my)) {
                cir.setReturnValue(true);
                return;
            }
            return;
        }

        // Дальше — только ЛКМ
        if (button != 0) return;

        // 1. Клик по вкладке: миксин лишь находит вкладку, выбором занимается менеджер
        BatChatRenderer.TabHit clicked = BatChatRenderer.get().tabAt(mx, my);
        if (clicked != null) {
            mgr.selectTab(clicked.window, clicked.index);
            cir.setReturnValue(true);
            return;
        }

        var windows = mgr.getWindows();
        int screenW = MinecraftClient.getInstance().getWindow().getScaledWidth();
        int screenH = MinecraftClient.getInstance().getWindow().getScaledHeight();
        ChatInteraction gesture = mgr.interaction();

        // 2. Клик по title bar → перетаскивание окна (работает всегда, даже с текстом)
        for (int i = windows.size() - 1; i >= 0; i--) {
            ChatWindow win = windows.get(i);
            ChatGeometry.Placement place = ChatGeometry.place(win, screenW, screenH);
            int[] tb = place.titleBar(screenH, BatChatRenderer.TITLE_H);
            if (ChatGeometry.contains(tb, mx, my)) {
                gesture.beginDrag(win, mx, my, place.x(), place.bottom(screenH));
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
            int[] content = ChatGeometry.place(win, screenW, screenH).content(screenH);
            if (!ChatGeometry.contains(content, mx, my, ChatInteraction.EDGE)) continue;

            ChatGeometry.Edges edges = ChatGeometry.resizeEdges(content, mx, my, ChatInteraction.EDGE);
            if (edges.any()) {
                gesture.beginResize(win, edges.right(), edges.top(), mx, my);
                cir.setReturnValue(true);
                return;
            }
        }
    }

    // ── render: drag/resize каждый кадр ────────────────────────────────────────
    @Inject(method = "render", at = @At("HEAD"))
    private void batclient$render(DrawContext ctx, int mouseX, int mouseY,
                                   float delta, CallbackInfo ci) {
        ChatManager mgr = ChatManager.get();
        if (!mgr.enabled) return;
        ChatInteraction gesture = mgr.interaction();
        if (gesture.target() == null) return;

        long handle = MinecraftClient.getInstance().getWindow().getHandle();
        boolean down = org.lwjgl.glfw.GLFW.glfwGetMouseButton(handle,
                       org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        if (!down) {
            // отпускание кнопки = конец жеста; сохранение геометрии решает менеджер
            mgr.releaseInteraction();
            return;
        }

        var window = MinecraftClient.getInstance().getWindow();
        gesture.move(mouseX, mouseY, window.getScaledWidth(), window.getScaledHeight());
    }

    // ── render TAIL: hover-подсказки (tooltip ссылки/предмета) ─────────────────
    @Inject(method = "render", at = @At("TAIL"))
    private void batclient$renderHover(DrawContext ctx, int mouseX, int mouseY,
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
        long handle = MinecraftClient.getInstance().getWindow().getHandle();
        boolean shift = org.lwjgl.glfw.GLFW.glfwGetKey(handle,
                org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        int step = shift ? 1 : 4;

        int scrollScreenW = MinecraftClient.getInstance().getWindow().getScaledWidth();
        int scrollScreenH = MinecraftClient.getInstance().getWindow().getScaledHeight();
        for (ChatWindow win : mgr.getWindows()) {
            ChatGeometry.Placement place = ChatGeometry.place(win, scrollScreenW, scrollScreenH);
            // Колесо над шапкой прокручивает полосу вкладок, над телом — историю сообщений.
            if (ChatGeometry.contains(place.titleBar(scrollScreenH, BatChatRenderer.TITLE_H), mx, my)) {
                BatChatRenderer.get().scrollTabs(win, vAmt < 0 ? 1 : -1);
                cir.setReturnValue(true);
                return;
            }
            if (ChatGeometry.contains(place.content(scrollScreenH), mx, my)) {
                ChatTab tab = win.getSelectedTab();
                if (tab != null) {
                    int dir = (int) Math.signum(vAmt);
                    tab.scrollBy(dir * step);
                }
                cir.setReturnValue(true);
                return;
            }
        }
    }
}
