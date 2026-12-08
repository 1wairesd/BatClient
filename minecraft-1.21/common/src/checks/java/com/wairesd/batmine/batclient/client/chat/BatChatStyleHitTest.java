package com.wairesd.batmine.batclient.client.chat;

import net.minecraft.client.font.TextHandler;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;

/** Runs with real Minecraft text types, without starting the game or loading fonts. */
public final class BatChatStyleHitTest {
    public static void main(String[] args) {
        TextHandler widths = new TextHandler((codePoint, style) -> style.isBold() ? 2.5f : 1.25f);
        Style plain = Style.EMPTY;
        Style link = Style.EMPTY.withColor(0x123456);
        Style bold = Style.EMPTY.withBold(true);
        OrderedText text = OrderedText.concat(
            OrderedText.styled('A', plain),
            OrderedText.styled(0x1F600, link),
            OrderedText.styled('C', bold));

        expect(null, widths, text, -1);
        expect(plain, widths, text, 0);
        expect(plain, widths, text, 1);
        expect(link, widths, text, 2);
        expect(bold, widths, text, 3);
        expect(bold, widths, text, 4);
        expect(null, widths, text, 5);
        expect(null, widths, OrderedText.EMPTY, 0);

        OrderedText longText = OrderedText.concat(
            OrderedText.styledForwardsVisitedString("A".repeat(32), plain),
            OrderedText.styled('B', link));
        expect(plain, widths, longText, 39);
        expect(link, widths, longText, 40);
        expect(null, widths, longText, 42);
        System.out.println("Chat style hit testing: 11 checks passed");
    }

    private static void expect(Style expected, TextHandler widths, OrderedText text, int x) {
        Style actual = BatChatRenderer.styleAtWidth(widths, text, x);
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("Unexpected text style at x=" + x);
        }
    }
}
