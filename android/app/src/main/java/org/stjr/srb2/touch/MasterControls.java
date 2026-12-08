package org.stjr.srb2.touch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import org.libsdl.app.SDLActivity;

import java.util.HashSet;
import java.util.Set;

public class MasterControls extends View {
    private final Paint paint, pressedPaint, textPaint;
    private Layout currentLayout;
    private OriginalTouchArt originalArt;
    private volatile String currentLayoutName;
    private String appliedLayoutName;
    private final Set<Integer> currentPressedIDs = new HashSet<>();
    private final Set<Integer> suppressedPointerIDs = new HashSet<>();

    private int menuPointerId = -1;
    private int menuTouchDevice;
    private float menuTouchX, menuTouchY;

    private int cameraId = -1;
    private float cameraX = 0;
    private float cameraY = 0;
    private int buttonSize = 100;
    private boolean newButtonLook = true;
    private float geometryScale = 1f;
    private int activeControllerId = -1;

    public MasterControls(Context context, String layoutName) {
        super(context);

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
            if (!layoutName.equals(appliedLayoutName)) applyLayout(layoutName);
        });
    }

    private void applyLayout(String name) {
        appliedLayoutName = name;
        boolean menu = "MenuNavigation".equals(name);
        if (menu || "Gameplay".equals(name)) {
            if (!newButtonLook && originalArt == null) originalArt = new OriginalTouchArt(getContext());
            Layout layout = newButtonLook ? new NewTouchLayout(menu) : new OriginalTouchLayout(originalArt, menu);
            if (!menu) TouchLayoutEditor.loadSettings(getContext(), layout, newButtonLook);
            setLayout(layout);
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

    public int getButtonSize() { return buttonSize; }

    public boolean usesNewButtonLook() { return newButtonLook; }

    public void setButtonLook(boolean newLook) {
        post(() -> {
            if (newButtonLook == newLook) return;
            newButtonLook = newLook;
            reloadLayout();
        });
    }

    public void reloadLayout() { applyLayout(currentLayoutName); }

    public void suspendTouches() { releaseTouches(); }

    public void setControlsVisible(final boolean visible) {
        post(() -> {
            if (!visible) releaseTouches();
            setVisibility(visible ? VISIBLE : GONE);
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
            suppressedPointerIDs.addAll(currentPressedIDs);
            currentLayout.releaseAll();
        }
        if (cameraId != -1) {
            org.stjr.srb2.SRB2Game.nativeOnTouchUp(cameraId, cameraX, cameraY);
            suppressedPointerIDs.add(cameraId);
        }
        if (menuPointerId != -1) {
            org.stjr.srb2.SRB2Game.nativeOnTouchUp(menuPointerId, menuTouchX, menuTouchY);
            sendMenuTouch(MotionEvent.ACTION_CANCEL, menuTouchX, menuTouchY);
            suppressedPointerIDs.add(menuPointerId);
            menuPointerId = -1;
        }
        currentPressedIDs.clear();
        cameraId = -1;
    }

    private void sendMenuTouch(int action, float x, float y) {
        menuTouchX = x;
        menuTouchY = y;
        SDLActivity.onNativeTouch(menuTouchDevice, menuPointerId, action,
                x / Math.max(1, getWidth()), y / Math.max(1, getHeight()), 1f);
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

                if (id == menuPointerId) {
                    sendMenuTouch(MotionEvent.ACTION_MOVE, x, y);
                } else if (id == cameraId) {
                    float offsetX = x - cameraX;
                    float offsetY = y - cameraY;

                    SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, offsetX, offsetY, true);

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
                    currentPressedIDs.add(id);
                } else if ("MenuNavigation".equals(appliedLayoutName)) {
                    if (menuPointerId == -1) {
                        menuPointerId = id;
                        menuTouchDevice = event.getDeviceId();
                        sendMenuTouch(action, x, y);
                    }
                } else if (cameraId == -1) {
                    cameraId = id;
                    cameraX = x;
                    cameraY = y;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                boolean handled = org.stjr.srb2.SRB2Game.nativeOnTouchUp(id, x, y);
                if (id == menuPointerId) {
                    sendMenuTouch(action, x, y);
                    menuPointerId = -1;
                } else if (!handled && currentPressedIDs.contains(id)) {
                    currentLayout.handleTouch(action, x, y, id, width, height);
                    currentPressedIDs.remove(id);
                } else if (!handled && id == cameraId) {
                    cameraId = -1;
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
