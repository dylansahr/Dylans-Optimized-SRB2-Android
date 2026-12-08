package org.stjr.srb2.touch;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;

public abstract class Layout {
    protected Button[] buttons;


    public Layout() {}

    public void setGeometryScale(float scale) {
        if (buttons == null) return;
        for (Button b : buttons) b.setGeometryScale(scale);
    }

    public void draw(Canvas canvas, Paint paint, Paint pressedPaint, Paint textPaint) {
        if (buttons == null) return;
        for (Button b : buttons) {
            b.draw(canvas, paint, pressedPaint, textPaint);
        }
    }

    public boolean handleTouch(int action, float x, float y, int id, int w, int h) {
        if (buttons == null) return false;
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_POINTER_DOWN) {
            for (Button b : buttons) {
                if (b.touchId == id) {
                    b.handleTouch(action, x, y, id, w, h);
                    if (b.touchId == id || action != MotionEvent.ACTION_MOVE) return true;
                    break;
                }
            }
            if (action != MotionEvent.ACTION_MOVE) return false;
        }
        for (int i = buttons.length - 1; i >= 0; --i) {
            Button button = buttons[i];
            if (button.visible && button.touchId == -1
                    && button.handleTouch(action, x, y, id, w, h)) return true;
        }
        return false;
    }

    public void releaseAll() {
        if (buttons == null) return;
        for (Button b : buttons) b.press(false, -1);
    }
}
