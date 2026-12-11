package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.physgun.BeamMath;
import com.wairesd.batmine.batclient.core.physgun.SliderValue;
import com.wairesd.batmine.batclient.core.physgun.ViewModelProfile;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Редактор положения рук от первого лица (/batview edit). Фон прозрачный и игра не ставится на паузу, поэтому
 * руку видно сразу, пока двигаешь слайдеры. Кнопка сверху переключает набор: физган или остальное.
 * Значения хранятся только у этого игрока (batclient.json).
 *
 * <p>Правила ползунка (диапазон, шаг, подпись) и соответствие «ось → поле» взяты из {@code core/physgun}:
 * тот же текст и та же квантовация, что и в {@code PhysgunViewCommand}. Сохранение отложено до закрытия —
 * {@code applyValue} вызывается на каждый кадр перетаскивания, поэтому здесь прямо {@code write} +
 * {@code save} в {@link #onClose()}, а не {@code cfg.update()} на каждое движение мыши.</p>
 */
public final class PhysgunViewScreen extends Screen {
    /** Нижняя метка fov-слайдера: на единицу ниже порога «как в игре», чтобы 0 падал обратно в неё. */
    private static final double FOV_SLIDER_MIN = BeamMath.FOV_MIN - 1;

    // Цвета взяты из UiTheme (общее для 1.21.11 и 26.x).
    private static final int C_SCRIM = UiTheme.SCRIM;
    private static final int C_TITLE = UiTheme.WHITE;
    private static final int C_HINT  = UiTheme.LABEL_MUTED;

    private static ViewModelProfile lastProfile = ViewModelProfile.PHYSGUN;

    private final Screen parent;
    private ViewModelProfile profile = lastProfile;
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
            profile = profile == ViewModelProfile.PHYSGUN ? ViewModelProfile.HAND : ViewModelProfile.PHYSGUN;
            lastProfile = profile;
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
        ViewModelProfile p = profile;
        addRenderableWidget(new ValueSlider(x, y + 26, w, "Вправо", -ViewModelProfile.OFFSET_LIMIT,
                ViewModelProfile.OFFSET_LIMIT, () -> p.x(cfg()), v -> p.write(cfg(), 'x', v)));
        addRenderableWidget(new ValueSlider(x, y + 50, w, "Вперёд", -ViewModelProfile.OFFSET_LIMIT,
                ViewModelProfile.OFFSET_LIMIT, () -> p.y(cfg()), v -> p.write(cfg(), 'y', v)));
        addRenderableWidget(new ValueSlider(x, y + 74, w, "Вверх", -ViewModelProfile.OFFSET_LIMIT,
                ViewModelProfile.OFFSET_LIMIT, () -> p.z(cfg()), v -> p.write(cfg(), 'z', v)));
        addRenderableWidget(new ValueSlider(x, y + 98, w, "FOV руки", FOV_SLIDER_MIN, ViewModelProfile.FOV_MAX,
                () -> p.fov(cfg()) < BeamMath.FOV_MIN ? FOV_SLIDER_MIN : p.fov(cfg()),
                v -> p.write(cfg(), 'f', ViewModelProfile.normalizeFov(v))));
        addRenderableWidget(Button.builder(Component.literal("Сброс"), b -> {
            p.reset(cfg());
            dirty = true;
            rebuildWidgets();
        }).bounds(x, y + 128, (w - 4) / 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x + (w + 4) / 2, y + 128, (w - 4) / 2, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // only a dark panel under the controls: the hand stays visible
        ctx.fill(6, 8, 198, 186, C_SCRIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, title, 12, 14, C_TITLE);
        ctx.text(font, Component.literal(profile.editHint()), 12, 190, C_HINT);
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

    private static ClientSettings cfg() {
        return BatClientConfig.get();
    }

    private final class ValueSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer set;

        ValueSlider(int x, int y, int w, String label, double min, double max, DoubleSupplier get, DoubleConsumer set) {
            super(x, y, w, 20, Component.empty(), SliderValue.toSlider(get.getAsDouble(), min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.set = set;
            updateMessage();
        }

        private double real() {
            return SliderValue.fromSlider(value, min, max);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + SliderValue.format(real(), max)));
        }

        @Override
        protected void applyValue() {
            set.accept(real());
            dirty = true;
        }
    }
}
