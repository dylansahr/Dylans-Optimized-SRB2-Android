package org.stjr.srb2.touch;

import android.view.KeyEvent;

final class NewTouchLayout extends Layout {
    NewTouchLayout(boolean menu) {
        Joystick stick = new Joystick(0, 1, 175, -175, 50, 100,
                menu ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_A,
                menu ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_S,
                menu ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_W,
                menu ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_D);
        if (menu) {
            stick.setDirectionalAutoRepeat(true);
            buttons = new Button[]{
                stick,
                new Button(1, 1, -105, -105, 60, "SELECT", KeyEvent.KEYCODE_ENTER),
                new Button(1, 1, -235, -105, 60, "BACK", KeyEvent.KEYCODE_ESCAPE),
                new Button(1, 0, -175, 100, 50, "CONSOLE", KeyEvent.KEYCODE_GRAVE),
                new Button(1, 0, -175, 215, 50, "CHAT", KeyEvent.KEYCODE_T),
            };
        } else {
            buttons = TouchLayoutEditor.configureGameplayButtons(null, new Button[]{
                stick,
                new Button(1, 1, -105, -105, 60, "JUMP", KeyEvent.KEYCODE_SPACE),
                new Button(1, 1, -235, -105, 60, "SPIN", KeyEvent.KEYCODE_SHIFT_LEFT),
                new Button(1, 0, -175, 100, 50, "MENU", KeyEvent.KEYCODE_ESCAPE),
                new Button(1, 0, -62, 100, 32, "II", KeyEvent.KEYCODE_BREAK),
                new Button(1, 0, -175, 215, 50, "CHAT", KeyEvent.KEYCODE_T),
                new Button(1, 0, -175, 330, 50, "CONSOLE", KeyEvent.KEYCODE_GRAVE),
            });
        }
    }
}
