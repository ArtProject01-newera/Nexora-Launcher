package com.nexora.launcher.controls;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.nexora.launcher.R;

/**
 * Inflates editable controls from ControlLayoutManager and routes every touch,
 * joystick vector, free-look drag, two-finger scroll, and virtual cursor event
 * into VirtualInputController -> NativeInputSink.
 */
public class GameplayOverlayView extends FrameLayout {

    private ControlLayoutManager.ControlLayout layout;
    private VirtualInputController inputController;
    private ImageView cursorView;
    private boolean editMode = false;

    private float lastLookX;
    private float lastLookY;
    private float lastTwoFingerY;
    private float dragStartRawX;
    private float dragStartRawY;
    private float origNormX;
    private float origNormY;
    private float cursorX = 0.5f;
    private float cursorY = 0.5f;

    public GameplayOverlayView(@NonNull Context context) {
        super(context);
    }

    public GameplayOverlayView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void bind(ControlLayoutManager.ControlLayout layout, VirtualInputController controller) {
        this.layout = layout;
        this.inputController = controller;
        this.inputController.applySensitivity(
                layout.mouseSensitivity,
                layout.scrollSensitivity,
                layout.invertY
        );
        post(this::rebuildControls);
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        if (inputController != null) {
            inputController.releaseAll();
        }
        rebuildControls();
    }

    public void updateCursorVisibility() {
        if (cursorView == null || inputController == null) return;
        cursorView.setVisibility(inputController.isVirtualMouseVisible() ? VISIBLE : GONE);
        positionCursor();
    }

    public void rebuildControls() {
        removeAllViews();
        if (layout == null || getWidth() <= 0 || getHeight() <= 0) return;

        int w = getWidth();
        int h = getHeight();
        float density = getResources().getDisplayMetrics().density;

        // 1. Virtual analog joystick
        if (layout.joystickEnabled) {
            VirtualJoystickView joystick = new VirtualJoystickView(getContext());
            int sizePx = Math.round(Math.min(w, h) * layout.joystickSize * 1.45f);
            LayoutParams lp = new LayoutParams(sizePx, sizePx);
            lp.leftMargin = Math.round(layout.joystickX * w);
            lp.topMargin = Math.round(layout.joystickY * h);
            joystick.setEditMode(editMode);
            joystick.setAlpha(editMode ? 0.94f : layout.joystickOpacity);
            joystick.setVectorListener((nx, ny) -> {
                if (inputController != null) inputController.setJoystickVector(nx, ny);
            });
            joystick.setDragListener((rawX, rawY, action) -> {
                if (action == MotionEvent.ACTION_DOWN) {
                    dragStartRawX = rawX;
                    dragStartRawY = rawY;
                    origNormX = layout.joystickX;
                    origNormY = layout.joystickY;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float nx = origNormX + (rawX - dragStartRawX) / w;
                    float ny = origNormY + (rawY - dragStartRawY) / h;
                    layout.joystickX = clamp(nx, 0f, 1f - (sizePx / (float) w));
                    layout.joystickY = clamp(ny, 0f, 1f - (sizePx / (float) h));
                    LayoutParams p = (LayoutParams) joystick.getLayoutParams();
                    p.leftMargin = Math.round(layout.joystickX * w);
                    p.topMargin = Math.round(layout.joystickY * h);
                    joystick.setLayoutParams(p);
                }
            });
            addView(joystick, lp);
        }

        // 2. Configurable touch buttons (respecting visibility, border radius, rotation, opacity)
        for (ControlLayoutManager.ControlButton btn : layout.buttons) {
            if (!btn.visible && !editMode) continue;
            TextView tv = new TextView(getContext());
            tv.setText(btn.label);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(Color.WHITE);
            tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setColor(Color.argb(150, 18, 22, 41));
            bg.setCornerRadius(btn.borderRadius * density);
            bg.setStroke(Math.max(2, Math.round(1.5f * density)),
                    btn.toggleable ? Color.argb(200, 168, 85, 247) : Color.argb(175, 148, 163, 184));
            tv.setBackground(bg);

            tv.setAlpha(editMode ? (btn.visible ? 0.92f : 0.35f) : btn.opacity);
            tv.setRotation(btn.rotation);

            int bw = Math.round(btn.width * w);
            int bh = Math.round(btn.height * h);
            LayoutParams lp = new LayoutParams(Math.max(48, bw), Math.max(48, bh));
            lp.leftMargin = Math.round(btn.x * w);
            lp.topMargin = Math.round(btn.y * h);

            tv.setOnTouchListener((v, ev) -> handleButtonTouch(v, btn, ev, w, h));
            addView(tv, lp);
        }

        // 3. Virtual mouse cursor overlay
        cursorView = new ImageView(getContext());
        cursorView.setImageResource(R.drawable.ic_virtual_cursor);
        cursorView.setContentDescription("Virtual mouse cursor");
        int cs = Math.round(24 * density);
        LayoutParams clp = new LayoutParams(cs, cs);
        cursorView.setLayoutParams(clp);
        cursorView.setVisibility(inputController != null && inputController.isVirtualMouseVisible() ? VISIBLE : GONE);
        addView(cursorView);
        positionCursor();
    }

    private boolean handleButtonTouch(
            View view,
            ControlLayoutManager.ControlButton btn,
            MotionEvent event,
            int containerW,
            int containerH
    ) {
        int action = event.getActionMasked();
        if (editMode) {
            if (action == MotionEvent.ACTION_DOWN) {
                dragStartRawX = event.getRawX();
                dragStartRawY = event.getRawY();
                origNormX = btn.x;
                origNormY = btn.y;
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                btn.x = clamp(origNormX + (event.getRawX() - dragStartRawX) / containerW, 0f, 1f - btn.width);
                btn.y = clamp(origNormY + (event.getRawY() - dragStartRawY) / containerH, 0f, 1f - btn.height);
                LayoutParams lp = (LayoutParams) view.getLayoutParams();
                lp.leftMargin = Math.round(btn.x * containerW);
                lp.topMargin = Math.round(btn.y * containerH);
                view.setLayoutParams(lp);
                return true;
            }
            return true;
        }

        if (inputController == null) return false;
        if (action == MotionEvent.ACTION_DOWN) {
            inputController.dispatchButtonTouch(btn, true);
            boolean active = !btn.toggleable || inputController.isToggleActive(btn.id);
            view.setAlpha(active ? 1.0f : btn.opacity);
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            inputController.dispatchButtonTouch(btn, false);
            if (!btn.toggleable) {
                view.setAlpha(btn.opacity);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode || inputController == null) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        if (event.getPointerCount() >= 2) {
            float avgY = (event.getY(0) + event.getY(1)) / 2f;
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                lastTwoFingerY = avgY;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dy = avgY - lastTwoFingerY;
                if (Math.abs(dy) > 4f) {
                    inputController.scrollWheel(0f, -dy / 24f);
                    lastTwoFingerY = avgY;
                }
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            lastLookX = event.getX();
            lastLookY = event.getY();
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - lastLookX;
            float dy = event.getY() - lastLookY;
            lastLookX = event.getX();
            lastLookY = event.getY();
            inputController.movePointer(dx, dy);
            if (inputController.isVirtualMouseVisible()) {
                cursorX = clamp(cursorX + dx / Math.max(1f, getWidth()), 0f, 1f);
                cursorY = clamp(cursorY + dy / Math.max(1f, getHeight()), 0f, 1f);
                positionCursor();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void positionCursor() {
        if (cursorView == null) return;
        LayoutParams lp = (LayoutParams) cursorView.getLayoutParams();
        lp.leftMargin = Math.round(cursorX * getWidth());
        lp.topMargin = Math.round(cursorY * getHeight());
        cursorView.setLayoutParams(lp);
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
