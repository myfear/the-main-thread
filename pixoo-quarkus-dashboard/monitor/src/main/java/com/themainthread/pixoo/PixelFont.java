package com.themainthread.pixoo;

import java.awt.Graphics2D;
import java.util.Map;

/** Hand-drawn glyphs keep the preview and the LED matrix legible at the same resolution. */
final class PixelFont {
    private static final Map<Character, String> GLYPHS = Map.ofEntries(
            Map.entry('0', "111 101 101 101 111"), Map.entry('1', "010 110 010 010 111"),
            Map.entry('2', "111 001 111 100 111"), Map.entry('3', "111 001 111 001 111"),
            Map.entry('4', "101 101 111 001 001"), Map.entry('5', "111 100 111 001 111"),
            Map.entry('6', "111 100 111 101 111"), Map.entry('7', "111 001 001 001 001"),
            Map.entry('8', "111 101 111 101 111"), Map.entry('9', "111 101 111 001 111"),
            Map.entry('A', "010 101 111 101 101"), Map.entry('D', "110 101 101 101 110"),
            Map.entry('E', "111 100 110 100 111"), Map.entry('L', "100 100 100 100 111"),
            Map.entry('M', "10001 11011 10101 10001 10001"), Map.entry('N', "1001 1101 1101 1011 1001"),
            Map.entry('O', "0110 1001 1001 1001 0110"), Map.entry('Q', "111 101 101 111 001"),
            Map.entry('R', "1110 1001 1110 1010 1001"), Map.entry('S', "011 100 010 001 110"),
            Map.entry('T', "111 010 010 010 010"), Map.entry('W', "10001 10001 10101 10101 01010"),
            Map.entry('X', "101 101 010 101 101"), Map.entry('Y', "101 101 010 010 010"),
            Map.entry('/', "001 001 010 100 100"), Map.entry('-', "000 000 111 000 000"),
            Map.entry('.', "000 000 000 000 010"), Map.entry('+', "000 010 111 010 000"));

    private PixelFont() {
    }

    static void drawNumberRight(Graphics2D pen, String number, int right, int y, int scale) {
        // All numerals, punctuation and signs occupy three columns.
        draw(pen, number, right - (4 * number.length() - 1) * scale, y, scale);
    }

    static void draw(Graphics2D pen, String text, int x, int y, int scale) {
        for (char letter : text.toCharArray()) {
            String glyph = GLYPHS.get(letter);
            int width = drawBitmap(pen, glyph, x, y, scale);
            x += (width + 1) * scale;
        }
    }

    static int drawBitmap(Graphics2D pen, String pixels, int x, int y, int scale) {
        int width = pixels.indexOf(' ');
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < width; col++) {
                if (pixels.charAt(row * (width + 1) + col) == '1') {
                    pen.fillRect(x + col * scale, y + row * scale, scale, scale);
                }
            }
        }
        return width;
    }
}
