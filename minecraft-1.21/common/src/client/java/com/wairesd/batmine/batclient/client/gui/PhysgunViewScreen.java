package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.PhysgunViewModel.Profile;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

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
        super(Text.literal("Положение рук"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = 180;
        int x = 12;
        int y = 30;
        addDrawableChild(ButtonWidget.builder(Text.literal("Набор: " + profile.title), b -> {
            profile = profile == Profile.PHYSGUN ? Profile.HAND : Profile.PHYSGUN;
            lastProfile = profile;
            clearAndInit();
        }).dimensions(x, y, w, 20).build());
        Profile p = profile;
        addDrawableChild(new ValueSlider(x, y + 26, w, "Вправо", -1, 1, p::x, v -> p.set('x', v)));
        addDrawableChild(new ValueSlider(x, y + 50, w, "Вперёд", -1, 1, p::y, v -> p.set('y', v)));
        addDrawableChild(new ValueSlider(x, y + 74, w, "Вверх", -1, 1, p::z, v -> p.set('z', v)));
        addDrawableChild(new ValueSlider(x, y + 98, w, "FOV руки", 29, 120,
                () -> p.fov() < 30 ? 29 : p.fov(), v -> p.set('f', v < 30 ? 0 : v)));
        addDrawableChild(ButtonWidget.builder(Text.literal("Сброс"), b -> {
            p.reset();
            dirty = true;
            clearAndInit();
        }).dimensions(x, y + 128, (w - 4) / 2, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> close())
                .dimensions(x + (w + 4) / 2, y + 128, (w - 4) / 2, 20).build());
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // only a dark panel under the controls: the hand stays visible
        ctx.fill(6, 8, 198, 186, 0x90000000);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawTextWithShadow(textRenderer, title, 12, 14, 0xFFFFFFFF);
        String hint = profile == Profile.PHYSGUN ? "Возьми физган в руку" : "Возьми любой предмет или пустую руку";
        ctx.drawTextWithShadow(textRenderer, Text.literal(hint), 12, 190, 0xFFAAAAAA);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        if (dirty) {
            BatClientConfig.get().save();
        }
        if (client != null) {
            client.setScreen(parent);
        }
    }

    private final class ValueSlider extends SliderWidget {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer set;

        ValueSlider(int x, int y, int w, String label, double min, double max, DoubleSupplier get, DoubleConsumer set) {
            super(x, y, w, 20, Text.empty(), (clamp(get.getAsDouble(), min, max) - min) / (max - min));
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
            setMessage(Text.literal(label + ": " + text));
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