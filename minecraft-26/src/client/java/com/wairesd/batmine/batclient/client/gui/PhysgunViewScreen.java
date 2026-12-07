package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.PhysgunViewModel.Profile;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Редактор положения рук от первого лица (/batview edit). Фон прозрачный и игра не ставится на паузу, поэтому
 * руку видно сразу, пока двигаешь слайдеры. Кнопка сверху переключает набор: физган или остальное.
 * Значения хранятся только у этого игрока (batclient.json).
 */
public final class PhysgunViewScreen extends Screen {
    private static Profile lastProfile = Profile.PHYSGUN;

    private final Screen parent;
    private Profile profile = lastProfile;
    private boolean dirty;

    public PhysgunViewScreen(Screen parent) {
        super(Component.literal("Положение рук"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = 180;
        int x = 12;
        int y = 30;
        addRenderableWidget(Button.builder(Component.literal("Набор: " + profile.title), b -> {
            profile = profile == Profile.PHYSGUN ? Profile.HAND : Profile.PHYSGUN;
            lastProfile = profile;
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
        Profile p = profile;
        addRenderableWidget(new ValueSlider(x, y + 26, w, "Вправо", -1, 1, p::x, v -> p.set('x', v)));
        addRenderableWidget(new ValueSlider(x, y + 50, w, "Вперёд", -1, 1, p::y, v -> p.set('y', v)));
        addRenderableWidget(new ValueSlider(x, y + 74, w, "Вверх", -1, 1, p::z, v -> p.set('z', v)));
        addRenderableWidget(new ValueSlider(x, y + 98, w, "FOV руки", 29, 120,
                () -> p.fov() < 30 ? 29 : p.fov(), v -> p.set('f', v < 30 ? 0 : v)));
        addRenderableWidget(Button.builder(Component.literal("Сброс"), b -> {
            p.reset();
            dirty = true;
            rebuildWidgets();
        }).bounds(x, y + 128, (w - 4) / 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x + (w + 4) / 2, y + 128, (w - 4) / 2, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // only a dark panel under the controls: the hand stays visible
        ctx.fill(6, 8, 198, 186, 0x90000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, title, 12, 14, 0xFFFFFFFF);
        String hint = profile == Profile.PHYSGUN ? "Возьми физган в руку" : "Возьми любой предмет или пустую руку";
        ctx.text(font, Component.literal(hint), 12, 190, 0xFFAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (dirty) {
            BatClientConfig.get().save();
        }
        if (minecraft != null) {
            minecraft.gui.setScreen(parent);
        }
    }

    private final class ValueSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer set;

        ValueSlider(int x, int y, int w, String label, double min, double max, DoubleSupplier get, DoubleConsumer set) {
            super(x, y, w, 20, Component.empty(), (clamp(get.getAsDouble(), min, max) - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.set = set;
            updateMessage();
        }

        private double real() {
            double v = min + value * (max - min);
            // fov in whole degrees, offsets in hundredths of a block
            return max > 2 ? Math.round(v) : Math.round(v * 100) / 100.0;
        }

        @Override
        protected void updateMessage() {
            double v = real();
            String text = max > 2
                    ? (v < 30 ? "как в игре" : String.format(Locale.ROOT, "%.0f", v))
                    : String.format(Locale.ROOT, "%.2f", v);
            setMessage(Component.literal(label + ": " + text));
        }

        @Override
        protected void applyValue() {
            set.accept(real());
            dirty = true;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}