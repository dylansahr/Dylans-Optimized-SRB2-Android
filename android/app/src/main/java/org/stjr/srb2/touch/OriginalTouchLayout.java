package org.stjr.srb2.touch;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.view.KeyEvent;

final class OriginalTouchLayout extends Layout {
    private static final int BACKING_COLOR = Color.rgb(87, 87, 87);
    private static final int BUTTON_COLOR = Color.rgb(167, 167, 167);
    private static final int BUTTON_SHADOW = Color.rgb(15, 15, 15);
    private static final int PRESSED_COLOR = Color.rgb(224, 32, 24);

    OriginalTouchLayout(OriginalTouchArt art, boolean menu) {
        Bitmap console = art != null ? art.console : null;
        OriginalJoystick stick = new OriginalJoystick(art, menu);
        if (menu) {
            stick.setDirectionalAutoRepeat(true);
            buttons = new Button[]{
                stick,
                new OriginalButton(art, 1, 0, -75, 75, 108, 108, "SELECT",
                        KeyEvent.KEYCODE_ENTER, art != null ? art.confirm : null),
                new OriginalButton(art, 0, 0, 75, 75, 108, 108, "BACK",
                        KeyEvent.KEYCODE_ESCAPE, art != null ? art.back : null),
                new OriginalButton(art, 1, 0, -75, 195, 92, 92, "CONSOLE",
                        KeyEvent.KEYCODE_GRAVE, console),
                new OriginalButton(art, 1, 0, -75, 291, 92, 72, "CHAT",
                        KeyEvent.KEYCODE_T, null),
            };
        } else {
           buttons = new Button[]{
                stick,
                new OriginalButton(art, 1, 1, -124, -163, 132, 132, "JUMP",
                        KeyEvent.KEYCODE_SPACE, null),
                new OriginalButton(art, 1, 1, -286, -143, 108, 86, "SPIN",
                        KeyEvent.KEYCODE_SHIFT_LEFT, null),
                new OriginalButton(art, 1, 0, -79, 68, 88, 88, "MENU",
                        KeyEvent.KEYCODE_ESCAPE, null),
                new OriginalButton(art, 1, 0, -183, 59, 64, 64, "II",
                        KeyEvent.KEYCODE_BREAK, null),
                new OriginalButton(art, 1, 0, -79, 165, 88, 68, "CHAT",
                        KeyEvent.KEYCODE_T, null),
                new OriginalButton(art, 1, 0, -79, 257, 88, 88, "CONSOLE",
                        KeyEvent.KEYCODE_GRAVE, console),
            };
            buttons = TouchLayoutEditor.configureGameplayButtons(art, buttons);
        }
    }

    private static final class OriginalJoystick extends Joystick {
        private final OriginalTouchArt art;
        private final Paint backing = new Paint();
        private final Paint thumb = new Paint();
        private final Paint patch = new Paint();
        private final RectF bounds = new RectF();
        private float thumbX;
        private float thumbY;

        OriginalJoystick(OriginalTouchArt art, boolean menu) {
            super(0, 1, 146, -161, 44, 72,
                    menu ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_A,
                    menu ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_S,
                    menu ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_W,
                    menu ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_D);
            this.art = art;
            backing.setColorFilter(new PorterDuffColorFilter(BACKING_COLOR, PorterDuff.Mode.SRC_IN));
            thumb.setColorFilter(new PorterDuffColorFilter(PRESSED_COLOR, PorterDuff.Mode.SRC_IN));
        }

        @Override
        public void updateDirectionalInput(float x, float y, int width, int height, int id) {
            super.updateDirectionalInput(x, y, width, height, id);
            float[] center = getXYPosition(width, height);
            float dx = x - center[0], dy = y - center[1];
            float distance = (float) Math.hypot(dx, dy);
            float span = spacing * geometryScale;
            float scale = distance > span ? span / distance : 1f;
            thumbX = dx * scale;
            thumbY = dy * scale;
        }

        @Override
        public void press(boolean active, int id) {
            super.press(active, id);
            if (!active) thumbX = thumbY = 0;
        }

        @Override
        public void draw(Canvas canvas, Paint outline, Paint pressed, Paint text) {
            if (!visible) return;
            if (art == null || art.backing == null || art.cursor == null) {
                super.draw(canvas, outline, pressed, text);
                return;
            }
            float[] center = getXYPosition(canvas.getWidth(), canvas.getHeight());
            float radius = (spacing + this.radius) * geometryScale;
            drawPatch(canvas, art.backing, center[0], center[1], radius, backing);
            drawPatch(canvas, art.cursor, center[0], center[1], radius / 4, patch);
            drawPatch(canvas, art.cursor, center[0] + thumbX, center[1] + thumbY, radius / 2, thumb);
        }

        private void drawPatch(Canvas canvas, Bitmap bitmap, float x, float y, float radius, Paint paint) {
            bounds.set(x - radius, y - radius, x + radius, y + radius);
            canvas.drawBitmap(bitmap, null, bounds, paint);
        }
    }

    static final class OriginalButton extends ButtonRectangle {
        private final OriginalTouchArt art;
        private final Bitmap icon;
        private final Paint drawPaint = new Paint();
        private final RectF bounds = new RectF();

        OriginalButton(OriginalTouchArt art, int anchorX, int anchorY, float x, float y,
                       float width, float height, String title, int key, Bitmap icon) {
            super(anchorX, anchorY, x, y, 0, 0, width, height, title, key);
            this.art = art;
            this.icon = icon;
        }

        @Override
        public void draw(Canvas canvas, Paint outline, Paint pressed, Paint text) {
            if (!visible) return;
            float[] pos = getXYPosition(canvas.getWidth(), canvas.getHeight());
            float[] dims = getXYDimensions(canvas.getWidth(), canvas.getHeight());
            float left = pos[0] - dims[0] / 2, right = pos[0] + dims[0] / 2;
            float top = pos[1] - dims[1] / 2, bottom = pos[1] + dims[1] / 2;
            if (art == null) {
                bounds.set(left, top, right, bottom);
                float radius = Math.min(dims[0], dims[1]) / 2;
                canvas.drawRoundRect(bounds, radius, radius, inputDown ? pressed : outline);
                drawLabel(canvas, text, pos[0], pos[1], dims[0], 30);
                return;
            }
            float shadow = 3 * geometryScale;
            float offset = inputDown ? shadow : 0;
            if (icon != null) {
                drawPaint.setAlpha(inputDown ? 184 : 255);
                bounds.set(left, top + offset, right, bottom + offset);
                canvas.drawBitmap(icon, null, bounds, drawPaint);
                return;
            }

            if (!inputDown) {
                drawPaint.setColor(BUTTON_SHADOW);
                canvas.drawRect(left, bottom, right, bottom + shadow, drawPaint);
            }
            drawPaint.setColor(inputDown ? PRESSED_COLOR : BUTTON_COLOR);
            canvas.drawRect(left, top + offset, right, bottom + offset, drawPaint);

            int glyphWidth = 0;
            for (int i = 0; i < name.length(); i++) {
                int letter = name.charAt(i) - 'A';
                Bitmap glyph = letter >= 0 && letter < art.letters.length ? art.letters[letter] : null;
                if (glyph == null) {
                    drawLabel(canvas, text, pos[0], pos[1] + offset, dims[0], 28);
                    return;
                }
                glyphWidth += glyph.getWidth() + 1;
            }
            float scale = Math.min(3.6f * geometryScale, (dims[0] - 8 * geometryScale) / glyphWidth);
            float x = pos[0] - (glyphWidth - 1) * scale / 2;
            drawPaint.setAlpha(255);
            for (int i = 0; i < name.length(); i++) {
                Bitmap glyph = art.letters[name.charAt(i) - 'A'];
                float y = pos[1] + offset - glyph.getHeight() * scale / 2;
                bounds.set(x, y, x + glyph.getWidth() * scale, y + glyph.getHeight() * scale);
                canvas.drawBitmap(glyph, null, bounds, drawPaint);
                x += (glyph.getWidth() + 1) * scale;
            }
        }

        private void drawLabel(Canvas canvas, Paint text, float x, float y, float width, float size) {
            float originalSize = text.getTextSize();
            text.setTextSize(size * geometryScale);
            float availableWidth = width - 8 * geometryScale;
            float textWidth = text.measureText(name);
            if (textWidth > availableWidth)
                text.setTextSize(text.getTextSize() * availableWidth / textWidth);
            float baseline = y - (text.ascent() + text.descent()) / 2;
            canvas.drawText(name, x, baseline, text);
            text.setTextSize(originalSize);
        }
    }
}

