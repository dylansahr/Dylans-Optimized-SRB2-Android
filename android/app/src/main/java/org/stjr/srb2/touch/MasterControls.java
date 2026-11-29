package org.stjr.srb2.touch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import org.stjr.srb2.layout.Gameplay;
import org.stjr.srb2.layout.MenuNavigation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class MasterControls extends View {
    private final Paint paint, pressedPaint, textPaint;
    private Layout currentLayout;
    private OriginalTouchArt originalArt;
    private boolean classicButtons;
    private String currentLayoutName;
    private final Map<Integer, Boolean> currentPressedIDs = new HashMap<>();
    private final Set<Integer> suppressedPointerIDs = new HashSet<>();

    private int cameraId = -1;
    private float cameraX = 0;
    private float cameraY = 0;
    private float cameraStartX;
    private float cameraStartY;
    private boolean cameraTap;
    private final int touchSlop;
    private int buttonSize = 100;
    private float geometryScale = 1f;
    private int activeControllerId = -1;

    public MasterControls(Context context, String layoutName) {
        super(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.RED);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5);

        pressedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pressedPaint.setColor(Color.RED);
        pressedPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        pressedPaint.setAlpha(128);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(30);
        textPaint.setTextAlign(Paint.Align.CENTER);


        setLayoutByName(layoutName);
    }


    public void setLayoutByName(String layoutName) {
        this.currentLayoutName = layoutName;
        post(() -> {
            applyLayout(layoutName);
            setVisibility(VISIBLE);
        });
    }

    private static boolean isBuiltInLayout(String name) {
        return "MenuNavigation".equals(name) || "Gameplay".equals(name);
    }

    private void applyLayout(String name) {
        if (isBuiltInLayout(name)) {
            boolean menu = "MenuNavigation".equals(name);
            if (classicButtons) {
                setLayout(menu ? new MenuNavigation() : new Gameplay());
            } else {
                if (originalArt == null) originalArt = new OriginalTouchArt(getContext());
                setLayout(new OriginalTouchLayout(originalArt, menu));
            }
            return;
        }
        try {
            String className = "org.stjr.srb2.layout." + name;
            Class<? extends Layout> layoutClass = Class.forName(className).asSubclass(Layout.class);
            setLayout(layoutClass.getDeclaredConstructor().newInstance());
        } catch (ReflectiveOperationException | ClassCastException e) {
            Log.e("MasterControls", "Could not create layout: " + name, e);
        }
    }

    public void setControlsVisible(final boolean visible) {
        post(() -> {
            if (!visible) releaseTouches();
            setVisibility(visible ? VISIBLE : GONE);
        });
    }



    public void setButtonLook(boolean classic) {
        post(() -> {
            if (classicButtons == classic) return;
            classicButtons = classic;
            String name = currentLayoutName;
            if (isBuiltInLayout(name)) applyLayout(name);
        });
    }

    public void setButtonSize(final int percent) {
        post(() -> {
            buttonSize = Math.max(50, Math.min(150, percent));
            updateGeometryScale();
        });
    }

    private void updateGeometryScale() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float scale = Math.min(getWidth(), getHeight()) / 720f * buttonSize / 100f;
        if (scale != geometryScale) {
            releaseTouches();
            geometryScale = scale;
        }
        if (currentLayout != null) currentLayout.setGeometryScale(geometryScale);
        paint.setStrokeWidth(5f * geometryScale);
        pressedPaint.setStrokeWidth(5f * geometryScale);
        textPaint.setTextSize(30f * geometryScale);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cameraTap = false;
        updateGeometryScale();
    }



    public void onControllerActivity(int deviceId) {
        if (activeControllerId == deviceId) return;
        releaseTouches();
        activeControllerId = deviceId;
        invalidate();
    }

    public void onControllerRemoved(int deviceId) {
        if (activeControllerId == deviceId) {
            activeControllerId = -1;
            invalidate();
        }
    }


    public boolean getControlsVisible() {
        return getVisibility() == VISIBLE;
    }


    public String getLayoutName() {
        return currentLayoutName;
    }


    public void setLayout(Layout layout) {
        releaseTouches();
        this.currentLayout = layout;
        layout.setGeometryScale(geometryScale);
        invalidate();
    }

    private void releaseTouches() {
        if (currentLayout != null) {
            suppressedPointerIDs.addAll(currentPressedIDs.keySet());
            currentLayout.releaseAll();
        }
        if (cameraId != -1) {
            org.stjr.srb2.SRB2Game.nativeOnTouchUp(cameraId, cameraX, cameraY);
            suppressedPointerIDs.add(cameraId);
        }
        currentPressedIDs.clear();
        cameraId = -1;
        cameraTap = false;
    }

    private boolean withinTapSlop(float x, float y) {
        float dx = x - cameraStartX;
        float dy = y - cameraStartY;
        return dx * dx + dy * dy <= touchSlop * touchSlop;
    }


    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (currentLayout == null) return false;

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            activeControllerId = -1;
            suppressedPointerIDs.clear();
        }
        int width = getWidth();
        int height = getHeight();

        if (action == MotionEvent.ACTION_CANCEL) {
            releaseTouches();
            suppressedPointerIDs.clear();
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                float x = event.getX(i);
                float y = event.getY(i);
                int id = event.getPointerId(i);

                if (suppressedPointerIDs.contains(id))
                    continue;

                if (id == cameraId) {
                    cameraTap = cameraTap && withinTapSlop(x, y);
                    float offsetX = x - cameraX;
                    float offsetY = y - cameraY;

                    org.libsdl.app.SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, offsetX, offsetY, true);

                    cameraX = x;
                    cameraY = y;
                } else {
                    currentLayout.handleTouch(action, x, y, id, width, height);
                }
            }
        } else {
            int idx = event.getActionIndex();
            int id = event.getPointerId(idx);
            float x = event.getX(idx);
            float y = event.getY(idx);

            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                if (suppressedPointerIDs.remove(id)) {
                    invalidate();
                    return true;
                }
            }

            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && !org.stjr.srb2.SRB2Game.nativeOnTouchDown(id, x, y)) {
                suppressedPointerIDs.remove(id);
                if (currentLayout.handleTouch(action, x, y, id, width, height)) {
                    currentPressedIDs.put(id, true);
                } else if (cameraId == -1) {
                    cameraId = id;
                    cameraX = cameraStartX = x;
                    cameraY = cameraStartY = y;
                    cameraTap = true;
                    org.stjr.srb2.SRB2Game.nativeOnTouchDown(id, x, y);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                boolean handled = org.stjr.srb2.SRB2Game.nativeOnTouchUp(id, x, y);
                if (id == cameraId) {
                    cameraId = -1;
                    if (!handled && cameraTap && withinTapSlop(x, y) && width > 0 && height > 0)
                        org.stjr.srb2.SRB2Game.nativeOnTouchTap(cameraStartX / width, cameraStartY / height);
                    cameraTap = false;
                } else if (!handled && currentPressedIDs.containsKey(id)) {
                    currentLayout.handleTouch(action, x, y, id, width, height);
                    currentPressedIDs.remove(id);
                }
            }
        }

        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (currentLayout == null || activeControllerId != -1) return;
        currentLayout.draw(canvas, paint, pressedPaint, textPaint);
    }
}
