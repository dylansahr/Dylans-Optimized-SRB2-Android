package org.stjr.srb2.touch;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Arrays;

public final class TouchLayoutEditor extends FrameLayout {
    private static final String NEW_LAYOUT_PREFS = "gameplay-touch-layout";
    private static final String OLD_LAYOUT_PREFS = "gameplay-touch-layout-old";
    private static final int MIN_SIZE = 50;
    private static final int MAX_SIZE = 200;
    private static final String[] DEFAULT_LABELS = {
        "Movement stick", "Jump", "Spin", "Menu", "Pause / run retry", "Chat", "Console"
    };
    private static final String[][] EXTRA_ACTIONS = {
        {"fire", "Fire", "FIRE"}, {"firenormal", "Normal Fire", "NORMAL FIRE"},
        {"tossflag", "Toss Flag", "TOSS FLAG"}, {"custom1", "Custom 1", "CUSTOM 1"},
        {"custom2", "Custom 2", "CUSTOM 2"}, {"custom3", "Custom 3", "CUSTOM 3"},
        {"teamtalkkey", "Team chat", "TEAM CHAT"}, {"scores", "Game status", "STATUS"},
        {"forward", "Move forward", "FORWARD"}, {"backward", "Move backward", "BACK"},
        {"strafeleft", "Strafe left", "STRAFE LEFT"}, {"straferight", "Strafe right", "STRAFE RIGHT"},
        {"turnleft", "Turn left", "TURN LEFT"}, {"turnright", "Turn right", "TURN RIGHT"},
        {"lookup", "Look up", "LOOK UP"}, {"lookdown", "Look down", "LOOK DOWN"},
        {"centerview", "Center view", "CENTER"}, {"mouseaiming", "Mouse aim", "AIM"},
        {"camtoggle", "Toggle camera", "CAMERA"}, {"camreset", "Reset camera", "RESET CAM"},
        {"weaponnext", "Next weapon", "NEXT WEAPON"}, {"weaponprev", "Previous weapon", "PREV WEAPON"},
        {"weapon1", "Weapon 1", "WEAPON 1"}, {"weapon2", "Weapon 2", "WEAPON 2"},
        {"weapon3", "Weapon 3", "WEAPON 3"}, {"weapon4", "Weapon 4", "WEAPON 4"},
        {"weapon5", "Weapon 5", "WEAPON 5"}, {"weapon6", "Weapon 6", "WEAPON 6"},
        {"weapon7", "Weapon 7", "WEAPON 7"}, {"weapon8", "Weapon 8", "WEAPON 8"},
        {"weapon9", "Weapon 9", "WEAPON 9"}, {"weapon10", "Weapon 10", "WEAPON 10"},
        {"viewpoint", "Next viewpoint", "NEXT VIEW"}, {"viewpointprev", "Previous viewpoint", "PREV VIEW"},
        {"screenshot", "Screenshot", "SCREENSHOT"}, {"recordgif", "Toggle MP4/GIF recording", "RECORD"}
    };

    static Button[] configureGameplayButtons(OriginalTouchArt art, Button[] defaults) {
        Joystick stick = (Joystick) defaults[0];
        stick.layoutId = "move";
        stick.up.action = "forward";
        stick.down.action = "backward";
        stick.left.action = "strafeleft";
        stick.right.action = "straferight";
        String[] actions = {"jump", "spin", "systemmenu", "pause", "talkkey", "console"};
        for (int i = 0; i < actions.length; i++) {
            Button button = defaults[i + 1];
            button.layoutId = button.action = actions[i];
        }

        Button[] buttons = Arrays.copyOf(defaults, defaults.length + EXTRA_ACTIONS.length);
        for (int i = 0; i < EXTRA_ACTIONS.length; i++) {
            String[] action = EXTRA_ACTIONS[i];
            Button button = new OriginalTouchLayout.OriginalButton(
                    art, 1, 1, -103 - 134 * (i % 3), -315 - 92 * (i / 3 % 3),
                    124, 68, action[2], 0, null);
            button.layoutId = button.action = action[0];
            button.visible = false;
            buttons[defaults.length + i] = button;
        }
        return buttons;
    }

    static void loadSettings(Context context, Layout layout, boolean newLook) {
        SharedPreferences saved = preferences(context, newLook);
        for (Button button : layout.buttons) {
            String id = button.layoutId;
            button.visible = saved.getBoolean(id + ".visible", button.visible);
            button.layoutX = saved.getFloat(id + ".x", -1);
            button.layoutY = saved.getFloat(id + ".y", -1);
            button.sizePercent = clampSize(saved.getInt(id + ".size", 100));
        }
    }

    private static SharedPreferences preferences(Context context, boolean newLook) {
        return context.getSharedPreferences(newLook ? NEW_LAYOUT_PREFS : OLD_LAYOUT_PREFS, Context.MODE_PRIVATE);
    }

    private static int clampSize(int value) {
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, value));
    }

    private final OriginalTouchArt art;
    private final Runnable close;
    private final int globalSize;
    private final Preview preview;
    private final Spinner picker;
    private final CheckBox shown;
    private final SeekBar size;
    private final TextView caption;
    private final boolean newLook;
    private Layout layout;
    private boolean updating;
    private int selected;

    public TouchLayoutEditor(Context context, int globalSize, boolean newLook, Runnable close) {
        super(context);
        this.close = close;
        this.globalSize = globalSize;
        this.newLook = newLook;
        art = newLook ? null : new OriginalTouchArt(context);
        layout = createDefaultLayout();
        loadSettings(context, layout, newLook);
        setFocusableInTouchMode(true);
        setClickable(true);

        preview = new Preview(context);
        addView(preview, new LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), 0, dp(10), 0);
        panel.setBackgroundColor(Color.rgb(26, 38, 58));

        LinearLayout firstRow = new LinearLayout(context);
        firstRow.setGravity(Gravity.CENTER_VERTICAL);
        picker = new Spinner(context);
        String[] names = Arrays.copyOf(DEFAULT_LABELS, layout.buttons.length);
        for (int i = 0; i < EXTRA_ACTIONS.length; i++)
            names[DEFAULT_LABELS.length + i] = EXTRA_ACTIONS[i][1];
        ArrayAdapter<String> options = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_item, names);
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(options);
        firstRow.addView(picker, new LinearLayout.LayoutParams(0, dp(48), 1));
        shown = new CheckBox(context);
        shown.setText("Show");
        shown.setTextColor(Color.WHITE);
        firstRow.addView(shown);
        addButton(firstRow, "Cancel", this::cancel);
        addButton(firstRow, "Done", this::save);
        panel.addView(firstRow);

        LinearLayout secondRow = new LinearLayout(context);
        secondRow.setGravity(Gravity.CENTER_VERTICAL);
        caption = new TextView(context);
        caption.setTextColor(Color.WHITE);
        secondRow.addView(caption);
        size = new SeekBar(context);
        size.setContentDescription("Selected button size");
        size.setMax(MAX_SIZE - MIN_SIZE);
        secondRow.addView(size, new LinearLayout.LayoutParams(0, dp(36), 1));
        addButton(secondRow, "Reset", () -> {
            layout = createDefaultLayout();
            select(selected);
        });
        panel.addView(secondRow);
        addView(panel, new LayoutParams(-1, -2, Gravity.TOP));

        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View v, int index, long id) {
                if (!updating) select(index);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        shown.setOnCheckedChangeListener((view, visible) -> {
            if (!updating) {
                layout.buttons[selected].visible = visible;
                preview.invalidate();
            }
        });
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    Button button = layout.buttons[selected];
                    button.sizePercent = MIN_SIZE + progress;
                    caption.setText("Size " + button.sizePercent + "%");
                    preview.updateScale();
                }
            }
        });
        select(0);
    }

    private Layout createDefaultLayout() {
        return newLook ? new NewTouchLayout(false) : new OriginalTouchLayout(art, false);
    }

    private int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private void addButton(LinearLayout to, String label, Runnable action) {
        android.widget.Button button = new android.widget.Button(getContext());
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        to.addView(button, new LinearLayout.LayoutParams(-2, dp(44)));
    }

    private void select(int index) {
        selected = index;
        Button button = layout.buttons[selected];
        updating = true;
        picker.setSelection(index);
        shown.setChecked(button.visible);
        size.setProgress(button.sizePercent - MIN_SIZE);
        caption.setText("Size " + button.sizePercent + "%");
        updating = false;
        preview.updateScale();
    }

    public void cancel() {
        close.run();
    }

    private void save() {
        SharedPreferences.Editor changes = preferences(getContext(), newLook).edit();
        for (Button button : layout.buttons) {
            String id = button.layoutId;
            changes.putBoolean(id + ".visible", button.visible)
                    .putFloat(id + ".x", button.layoutX)
                    .putFloat(id + ".y", button.layoutY)
                    .putInt(id + ".size", button.sizePercent);
        }
        changes.apply();
        close.run();
    }

    private final class Preview extends View {
        private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint controls = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pointerId = -1;
        private float dragX, dragY;

        Preview(Context context) {
            super(context);
            setBackgroundColor(0x66000000);
            outline.setColor(0xFFFFDF59);
            outline.setStyle(Paint.Style.STROKE);
            outline.setStrokeWidth(dp(2f));
            controls.setColor(Color.RED);
            controls.setStyle(Paint.Style.STROKE);
            text.setTextSize(dp(16));
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(Color.WHITE);
            setContentDescription("Touch layout preview. Drag a button to move it.");
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            updateScale();
        }

        void updateScale() {
            float scale = Math.min(getWidth(), getHeight()) / 720f * globalSize / 100f;
            layout.setGeometryScale(scale);
            controls.setStrokeWidth(5f * scale);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            layout.draw(canvas, controls, controls, text);
            Button button = layout.buttons[selected];
            float[] center = button.getXYPosition(getWidth(), getHeight());
            float x = button.halfWidth(getWidth());
            float y = button.halfHeight(getHeight());
            canvas.drawRect(center[0] - x, center[1] - y, center[0] + x, center[1] + y, outline);
            if (!button.visible)
                canvas.drawText("Hidden", center[0], center[1] - (text.ascent() + text.descent()) / 2, text);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pointerId = event.getPointerId(0);
                float x = event.getX(), y = event.getY();
                if (!layout.buttons[selected].isPointInside(x, y, getWidth(), getHeight())) {
                    for (int i = layout.buttons.length - 1; i >= 0; i--) {
                        Button button = layout.buttons[i];
                        if (button.visible && button.isPointInside(x, y, getWidth(), getHeight())) {
                            select(i);
                            break;
                        }
                    }
                }
                float[] center = layout.buttons[selected].getXYPosition(getWidth(), getHeight());
                dragX = center[0] - x;
                dragY = center[1] - y;
            } else if (action == MotionEvent.ACTION_MOVE) {
                int idx = event.findPointerIndex(pointerId);
                if (idx >= 0) {
                    Button button = layout.buttons[selected];
                    button.layoutX = Math.max(0f, Math.min(1f, (event.getX(idx) + dragX) / getWidth()));
                    button.layoutY = Math.max(0f, Math.min(1f, (event.getY(idx) + dragY) / getHeight()));
                    invalidate();
                }
            } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP
                    || (action == MotionEvent.ACTION_POINTER_UP
                    && event.getPointerId(event.getActionIndex()) == pointerId)) {
                pointerId = -1;
            }
            return true;
        }
    }
}

