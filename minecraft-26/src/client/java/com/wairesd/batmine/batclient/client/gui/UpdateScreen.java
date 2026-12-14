package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.PanelLayout;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.wairesd.batmine.batclient.core.update.ChangelogSanitizer;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import com.wairesd.batmine.batclient.core.update.UpdatePresentation;
import com.wairesd.batmine.batclient.core.update.UpdateSnapshot;
import com.wairesd.batmine.batclient.core.update.UpdateStatus;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/**
 * Экран подробностей обновления BatClient (26.3): установленная и доступная
 * версии, дата публикации, канал, совместимость, размер JAR и прокручиваемый
 * список изменений как обычный текст. Скачивание не выполняется — основная
 * кнопка открывает страницу нужного релиза на официальном сайте в браузере.
 */
public class UpdateScreen extends Screen {

    private static final int HEADER_H = 38;
    private static final int FOOTER_H = 60;
    private static final int PAD = 12;
    private static final int INFO_ROW_H = 11;
    private static final int INFO_ROWS = 4;
    private static final int LABEL_H = 11;
    private static final int TEXT_PAD = 4;

    private final Screen parent;
    private UpdateSnapshot snapshot;
    private boolean listening;
    private int changelogScroll;
    private PanelLayout layout;
    private int cachedW = -1;
    private int cachedH = -1;
    private boolean cachedAvailable;
    private List<FormattedCharSequence> changelogLines;
    private String changelogVersion;
    private int changelogWidth = -1;

    private final Consumer<UpdateSnapshot> snapshotListener = snap -> {
        this.snapshot = snap;
        invalidateChangelog();
        rebuild();
    };

    public UpdateScreen(Screen parent, UpdateSnapshot snapshot) {
        super(Component.literal("BatClient Update"));
        this.parent = parent;
        this.snapshot = snapshot;
    }

    private boolean hasUpdate() {
        return snapshot != null && snapshot.hasAvailableUpdate();
    }

    private void invalidateChangelog() {
        changelogLines = null;
        changelogVersion = null;
        changelogWidth = -1;
        changelogScroll = 0;
    }

    private PanelLayout layout() {
        boolean available = hasUpdate();
        PanelLayout l = layout;
        if (l == null || cachedW != width || cachedH != height || cachedAvailable != available) {
            int pw = Math.max(120, Math.min(440, width - 8));
            int ph = Math.max(120, Math.min(360, height - 8));
            l = new PanelLayout(width, height, pw, ph, HEADER_H, available ? FOOTER_H : 0, PAD, 0);
            layout = l;
            cachedW = width;
            cachedH = height;
            cachedAvailable = available;
        }
        return l;
    }

    @Override
    protected void init() {
        if (!listening) {
            listening = true;
            UpdateManager.get().addListener(snapshotListener);
        }
        rebuild();
    }

    @Override
    public void removed() {
        if (listening) {
            listening = false;
            UpdateManager.get().removeListener(snapshotListener);
        }
        super.removed();
    }

    private void rebuild() {
        clearWidgets();
        PanelLayout l = layout();
        addRenderableWidget(new UpdateButton(l.rightInsetX(16), l.y() + (HEADER_H - 16) / 2, 16, 16,
                Component.literal("×"), false, b -> this.onClose()));
        if (!hasUpdate()) return;
        int bx = l.left();
        int bw = l.contentInnerW();
        addRenderableWidget(new UpdateButton(bx, l.footerTop() + 7, bw, 24,
                text(UpdatePresentation.line("batclient.update.screen.download")), true,
                b -> UpdateManager.get().openDetailsPage()));
        int rowY = l.footerTop() + 35;
        int half = (bw - 6) / 2;
        addRenderableWidget(new UpdateButton(bx, rowY, half, 20,
                text(UpdatePresentation.line("batclient.update.screen.later")), false, b -> {
                    UpdateManager.get().snoozeCurrent();
                    this.onClose();
                }));
        addRenderableWidget(new UpdateButton(bx + half + 6, rowY, bw - half - 6, 20,
                text(UpdatePresentation.line("batclient.update.screen.skip")), false, b -> {
                    UpdateManager.get().skipCurrentVersion();
                    this.onClose();
                }));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        this.extractMenuBackground(ctx);
        PanelLayout l = layout();
        int x = l.x(), y = l.y(), w = l.width(), h = l.height();
        RenderUtil.fillGradientV(ctx, x - 2, y - 2, x + w + 2, y + 4, UiTheme.TRANSPARENT, UiTheme.SHADOW);
        RenderUtil.drawRoundRect(ctx, x, y, w, h, UiTheme.PANEL, UiTheme.BORDER);
        RenderUtil.fillGradientV(ctx, x + 1, y + 1, x + w - 1, y + HEADER_H,
                UiTheme.HEADER_TOP, UiTheme.PANEL);
        ctx.fill(x + 1, y + 1, x + w - 1, y + 3, UiTheme.ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + w - 1, y + 12,
                UiTheme.ACCENT_DIM, UiTheme.TRANSPARENT);
        int maxHeaderW = Math.max(8, w - PAD * 2 - 22);
        ctx.text(font,
                Component.literal(font.plainSubstrByWidth(
                                plain(UpdatePresentation.line("batclient.update.screen.title")), maxHeaderW))
                        .withStyle(s -> s.withColor(UiTheme.ACCENT_RGB).withBold(true)),
                x + PAD + 2, y + 10, UiTheme.TEXT);
        ctx.text(font,
                Component.literal(font.plainSubstrByWidth(headerSubtitle(), maxHeaderW))
                        .withStyle(s -> s.withColor(UiTheme.MUTED)),
                x + PAD + 2, y + 23, UiTheme.MUTED);
        ctx.fill(x + 1, y + HEADER_H, x + w - 1, y + HEADER_H + 1, UiTheme.BORDER);
        if (hasUpdate()) {
            int ft = l.footerTop();
            ctx.fill(x + 1, ft, x + w - 1, ft + 1, UiTheme.BORDER);
            RenderUtil.fillGradientV(ctx, x + 1, ft + 1, x + w - 1, y + h - 1,
                    UiTheme.PANEL, UiTheme.FOOTER_TINT);
            renderUpdateContent(ctx, l);
        } else {
            renderStatusContent(ctx, l);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private String headerSubtitle() {
        if (snapshot != null && snapshot.release() != null) {
            String title = ChangelogSanitizer.sanitizeTitle(snapshot.release().title());
            if (!title.isEmpty()) return title;
        }
        return plain(UpdatePresentation.line("batclient.update.screen.subtitle"));
    }

    private void renderUpdateContent(GuiGraphicsExtractor ctx, PanelLayout l) {
        UpdateSnapshot snap = snapshot;
        UpdateRelease release = snap.release();
        UpdateArtifact artifact = snap.artifact();
        int contentLeft = l.left();
        int innerW = l.contentInnerW();
        int contentTop = l.headerBottom() + PAD;
        int contentBottom = l.footerTop() - PAD;
        int colW = Math.max(20, (innerW - 8) / 2);
        int rightX = contentLeft + colW + 8;
        int rightW = Math.max(20, innerW - colW - 8);
        String unknown = plain(UpdatePresentation.line("batclient.update.value.unknown"));
        String installed = UpdateManager.get().installedVersion();
        String installedText = installed == null || installed.isBlank() ? unknown : installed;
        String versionText = release.version() == null ? unknown : release.version();

        int rowY = contentTop;
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.installed", installedText),
                contentLeft, rowY, colW, UiTheme.LABEL_MUTED);
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.available", versionText),
                rightX, rowY, rightW, UiTheme.ACCENT);
        rowY += INFO_ROW_H;
        String date = UpdatePresentation.formatDate(release.publishedAt());
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.published", date.isEmpty() ? unknown : date),
                contentLeft, rowY, colW, UiTheme.LABEL_MUTED);
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.channel",
                        plain(UpdatePresentation.channel(release.channel()))),
                rightX, rowY, rightW, UiTheme.LABEL_MUTED);
        rowY += INFO_ROW_H;
        String mcList = artifact == null ? "" : UpdatePresentation.minecraftList(artifact);
        if (mcList.isEmpty()) {
            String currentMc = UpdateManager.get().minecraftVersion();
            mcList = currentMc == null || currentMc.isBlank() ? unknown : currentMc;
        }
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.minecraft", mcList),
                contentLeft, rowY, colW, UiTheme.LABEL_MUTED);
        drawInfo(ctx, UpdatePresentation.line("batclient.update.screen.size",
                        artifact == null ? unknown : plain(UpdatePresentation.size(artifact.size()))),
                rightX, rowY, rightW, UiTheme.LABEL_MUTED);
        rowY += INFO_ROW_H;
        drawInfo(ctx, UpdatePresentation.requirements(artifact), contentLeft, rowY, innerW, UiTheme.MUTED);
        rowY += INFO_ROW_H + 4;

        ctx.text(font,
                text(UpdatePresentation.line("batclient.update.screen.changelog"))
                        .withStyle(s -> s.withColor(UiTheme.MUTED).withBold(true)),
                contentLeft, rowY, UiTheme.MUTED);
        int boxY = rowY + LABEL_H;
        int boxH = contentBottom - boxY;
        if (boxH < 14) return;
        RenderUtil.drawRoundRect(ctx, contentLeft, boxY, innerW, boxH, UiTheme.SIDEBAR, UiTheme.BORDER);
        int textLeft = contentLeft + TEXT_PAD;
        int textTop = boxY + TEXT_PAD;
        int visibleH = boxH - TEXT_PAD * 2;
        int lineH = font.lineHeight;
        List<FormattedCharSequence> lines = wrappedChangelog(innerW - TEXT_PAD * 2 - 6);
        if (lines.isEmpty()) {
            ctx.text(font,
                    text(UpdatePresentation.line("batclient.update.screen.changelog_empty"))
                            .withStyle(s -> s.withColor(UiTheme.MUTED).withItalic(true)),
                    textLeft, textTop, UiTheme.MUTED);
            return;
        }
        int totalH = lines.size() * lineH;
        changelogScroll = ScrollGeometry.clampScroll(changelogScroll, totalH, visibleH);
        int first = (changelogScroll + lineH - 1) / lineH;
        int last = Math.min(lines.size() - 1, (changelogScroll + visibleH) / lineH - 1);
        for (int i = first; i <= last; i++) {
            int ly = textTop + i * lineH - changelogScroll;
            if (ly < textTop || ly + lineH > textTop + visibleH) continue;
            ctx.text(font, lines.get(i), textLeft, ly, UiTheme.TEXT);
        }
        if (totalH > visibleH) {
            int barH = ScrollGeometry.thumb(visibleH, visibleH, totalH, 12);
            int barOff = ScrollGeometry.thumbOffset(visibleH, barH, changelogScroll,
                    ScrollGeometry.maxScroll(totalH, visibleH));
            int barX = contentLeft + innerW - 5;
            ctx.fill(barX, textTop, barX + 3, textTop + visibleH, UiTheme.MUTED2);
            ctx.fill(barX, textTop + barOff, barX + 3, textTop + barOff + barH, UiTheme.MUTED);
        }
    }

    private void renderStatusContent(GuiGraphicsExtractor ctx, PanelLayout l) {
        int contentLeft = l.left();
        int innerW = l.contentInnerW();
        int contentTop = l.headerBottom() + PAD;
        int contentBottom = l.bottom() - PAD;
        String unknown = plain(UpdatePresentation.line("batclient.update.value.unknown"));
        String installed = UpdateManager.get().installedVersion();
        String installedText = installed == null || installed.isBlank() ? unknown : installed;
        drawTrimmed(ctx, text(UpdatePresentation.line("batclient.update.screen.installed", installedText)),
                contentLeft, contentTop, innerW, UiTheme.LABEL_MUTED);
        int y = contentTop + 16;
        UpdateSnapshot snap = snapshot;
        UpdateStatus status = snap == null ? UpdateStatus.NOT_CHECKED : snap.status();
        int lineH = font.lineHeight;
        for (FormattedCharSequence line : font.split(text(UpdatePresentation.status(snap)), Math.max(1, innerW))) {
            if (y + lineH > contentBottom) break;
            ctx.text(font, line, contentLeft, y, statusColor(status));
            y += lineH;
        }
        UpdatePresentation.Line detail = UpdatePresentation.failureDetail(snap);
        if (detail != null) {
            y += 4;
            for (FormattedCharSequence line : font.split(text(detail), Math.max(1, innerW))) {
                if (y + lineH > contentBottom) break;
                ctx.text(font, line, contentLeft, y, UiTheme.MUTED);
                y += lineH;
            }
        }
    }

    private static int statusColor(UpdateStatus status) {
        if (status == null) return UiTheme.MUTED;
        return switch (status) {
            case UPDATE_AVAILABLE -> UiTheme.ACCENT;
            case UP_TO_DATE -> UiTheme.ON;
            case SERVICE_UNAVAILABLE, NO_COMPATIBLE_RELEASE -> UiTheme.PENDING;
            case NOT_CHECKED, CHECKING, AUTO_CHECK_DISABLED -> UiTheme.MUTED;
        };
    }

    private List<FormattedCharSequence> wrappedChangelog(int textW) {
        if (!hasUpdate() || snapshot.release() == null) return List.of();
        String version = snapshot.release().version();
        if (changelogLines == null || !Objects.equals(changelogVersion, version) || changelogWidth != textW) {
            String sanitized = ChangelogSanitizer.sanitizeChangelog(snapshot.release().changelog());
            changelogLines = sanitized.isEmpty()
                    ? List.of()
                    : font.split(Component.literal(sanitized), Math.max(1, textW));
            changelogVersion = version;
            changelogWidth = textW;
        }
        return changelogLines;
    }

    private int changelogInnerH() {
        PanelLayout l = layout();
        if (!hasUpdate()) return 0;
        int contentTop = l.headerBottom() + PAD;
        int contentBottom = l.footerTop() - PAD;
        int boxY = contentTop + INFO_ROWS * INFO_ROW_H + 4 + LABEL_H;
        int boxH = contentBottom - boxY;
        return boxH < 14 ? 0 : Math.max(0, boxH - TEXT_PAD * 2);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        if (hasUpdate()) {
            int visibleH = changelogInnerH();
            if (visibleH > 0) {
                int textW = layout().contentInnerW() - TEXT_PAD * 2 - 6;
                int totalH = wrappedChangelog(textW).size() * font.lineHeight;
                if (totalH > visibleH) {
                    changelogScroll = ScrollGeometry.clampScroll(
                            changelogScroll - (int) (Math.signum(vAmt) * 16), totalH, visibleH);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    private static MutableComponent text(UpdatePresentation.Line line) {
        List<String> args = line.args();
        return args.isEmpty()
                ? Component.translatable(line.key())
                : Component.translatable(line.key(), args.toArray());
    }

    private static String plain(UpdatePresentation.Line line) {
        return text(line).getString();
    }

    private void drawInfo(GuiGraphicsExtractor ctx, UpdatePresentation.Line line,
                          int x, int y, int maxW, int color) {
        drawTrimmed(ctx, text(line), x, y, maxW, color);
    }

    private void drawTrimmed(GuiGraphicsExtractor ctx, Component value, int x, int y, int maxW, int color) {
        String trimmed = font.plainSubstrByWidth(value.getString(), Math.max(1, maxW));
        ctx.text(font, Component.literal(trimmed).withStyle(s -> s.withColor(color)), x, y, color);
    }

    @Override public void onClose()          { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }

    private static class UpdateButton extends AbstractWidget {
        private final boolean accent;
        private final Consumer<UpdateButton> action;

        UpdateButton(int x, int y, int w, int h, Component message, boolean accent, Consumer<UpdateButton> action) {
            super(x, y, w, h, message);
            this.accent = accent;
            this.action = action;
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            boolean hover = isHovered();
            RenderUtil.drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                    UiTheme.buttonFill(accent, hover), UiTheme.buttonBorder(accent, hover));
            if (hover && accent) {
                RenderUtil.fillGradientV(ctx, getX() + 1, getY() + 1, getX() + getWidth() - 1,
                        getY() + getHeight() / 2, UiTheme.BUTTON_SHEEN, UiTheme.TRANSPARENT);
            }
            int color = UiTheme.buttonText(accent, hover);
            net.minecraft.client.gui.Font renderer = Minecraft.getInstance().font;
            String label = renderer.plainSubstrByWidth(getMessage().getString(), Math.max(8, getWidth() - 8));
            ctx.centeredText(renderer,
                    Component.literal(label).withStyle(s -> s.withColor(color)),
                    getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, color);
        }

        @Override
        public void onClick(MouseButtonEvent click, boolean doubled) {
            action.accept(this);
        }

        @Override
        public void updateWidgetNarration(NarrationElementOutput output) {
        }
    }
}
