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
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.nexora.launcher.R;

/**
 * Renders PojavLauncher-style PC keyboard & mouse overlay controls from ControlLayoutManager
 * and routes every simultaneous multi-touch key, mouse button, mouse movement trackpad,
 * free-screen camera drag, two-finger scroll, and virtual cursor event into
 * VirtualInputController -> NativeInputSink.
 *
 * Supports both landscape and portrait orientations without blocking the underlying SurfaceView.
 */
public class GameplayOverlayView extends FrameLayout {

    private ControlLayoutManager.ControlLayout layout;
    private VirtualInputController inputController;
    private ImageView cursorView;
    private boolean editMode = false;
    private boolean controlsHidden = false;

    private int lookPointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastLookX;
    private float lastLookY;
    private float lastTwoFingerY;
    private boolean twoFingerScrolling = false;

    private int mousePadPointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastPadX;
    private float lastPadY;
    private float padDownX;
    private float padDownY;
    private long padDownTimeMs;
    private boolean padMovedBeyondSlop;

    private float dragStartRawX;
    private float dragStartRawY;
    private float origNormX;
    private float origNormY;
    private int touchSlopPx;

    public GameplayOverlayView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public GameplayOverlayView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        touchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void bind(ControlLayoutManager.ControlLayout layout, VirtualInputController controller) {
        this.layout = layout;
        this.inputController = controller;
        this.controlsHidden = !layout.controlsVisible;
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

    public void setControlsHidden(boolean hidden) {
        this.controlsHidden = hidden;
        if (layout != null) {
            layout.controlsVisible = !hidden;
        }
        if (hidden && inputController != null) {
            inputController.releaseAll();
        }
        rebuildControls();
    }

    public boolean isControlsHidden() {
        return controlsHidden;
    }

    public void updateCursorVisibility() {
        if (cursorView == null || inputController == null) return;
        cursorView.setVisibility(inputController.isVirtualMouseVisible() ? VISIBLE : GONE);
        positionCursor();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw || h != oldh) {
            lookPointerId = MotionEvent.INVALID_POINTER_ID;
            mousePadPointerId = MotionEvent.INVALID_POINTER_ID;
            twoFingerScrolling = false;
            post(this::rebuildControls);
        }
    }

    public void rebuildControls() {
        removeAllViews();
        if (layout == null || getWidth() <= 0 || getHeight() <= 0) return;

        int w = getWidth();
        int h = getHeight();
        boolean isPortrait = h > w;
        float density = getResources().getDisplayMetrics().density;
        float globalOpacity = clamp(layout.overlayOpacity <= 0f ? 1.0f : layout.overlayOpacity, 0.15f, 1.0f);

        if (!controlsHidden || editMode) {
            // 1. Optional legacy virtual joystick (disabled by default in all PC presets)
            if (layout.joystickEnabled) {
                VirtualJoystickView joystick = new VirtualJoystickView(getContext());
                int sizePx = Math.round(Math.min(w, h) * layout.joystickSize * 1.45f);
                LayoutParams lp = new LayoutParams(sizePx, sizePx);
                lp.leftMargin = Math.round(layout.joystickX * w);
                lp.topMargin = Math.round(layout.joystickY * h);
                joystick.setEditMode(editMode);
                joystick.setAlpha(editMode ? 0.94f : clamp(layout.joystickOpacity * globalOpacity, 0.12f, 1.0f));
                if (inputController != null) {
                    inputController.setJoystickConfig(
                            layout.joystickDeadzone,
                            layout.joystickSensitivity,
                            layout.joystickDiagonal,
                            layout.joystickAutoSprint,
                            layout.joystickSprintThreshold
                    );
                }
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
                        layout.joystickX = clamp(nx, 0f, Math.max(0f, 1f - (sizePx / (float) w)));
                        layout.joystickY = clamp(ny, 0f, Math.max(0f, 1f - (sizePx / (float) h)));
                        LayoutParams p = (LayoutParams) joystick.getLayoutParams();
                        p.leftMargin = Math.round(layout.joystickX * w);
                        p.topMargin = Math.round(layout.joystickY * h);
                        joystick.setLayoutParams(p);
                    }
                });
                addView(joystick, lp);
            }

            // 2. Render mouse movement trackpads first so buttons sit cleanly above them
            for (ControlLayoutManager.ControlButton btn : layout.buttons) {
                if (!ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type)) continue;
                if (!btn.visible && !editMode) continue;
                addMouseMovePadView(btn, w, h, density, globalOpacity);
            }

            // 3. Render virtual PC keyboard keys & mouse buttons
            for (ControlLayoutManager.ControlButton btn : layout.buttons) {
                if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type)) continue;
                if (!btn.visible && !editMode) continue;
                addControlButtonView(btn, w, h, isPortrait, density, globalOpacity);
            }
        }

        // 4. Virtual mouse cursor overlay (always available when mouse capture is released)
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

    private void addMouseMovePadView(
            ControlLayoutManager.ControlButton btn,
            int w,
            int h,
            float density,
            float globalOpacity
    ) {
        TextView pad = new TextView(getContext());
        pad.setText(btn.label == null || btn.label.isEmpty() ? "MOUSE PAD" : btn.label);
        pad.setGravity(Gravity.CENTER);
        pad.setTextColor(Color.argb(150, 196, 181, 253));
        pad.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        pad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(Color.argb(46, 16, 36, 56));
        bg.setCornerRadius(btn.borderRadius * density);
        bg.setStroke(
                Math.max(2, Math.round(1.3f * density)),
                Color.argb(115, 56, 189, 248),
                6f * density,
                4f * density
        );
        pad.setBackground(bg);
        pad.setAlpha(editMode ? 0.85f : clamp(btn.opacity * globalOpacity, 0.12f, 0.92f));
        pad.setRotation(btn.rotation);

        int bw = Math.max(Math.round(72 * density), Math.round(btn.width * w));
        int bh = Math.max(Math.round(72 * density), Math.round(btn.height * h));
        LayoutParams lp = new LayoutParams(bw, bh);
        lp.leftMargin = Math.min(Math.max(0, w - bw), Math.round(btn.x * w));
        lp.topMargin = Math.min(Math.max(0, h - bh), Math.round(btn.y * h));

        pad.setOnTouchListener((v, ev) -> handleMousePadTouch(v, btn, ev, w, h));
        addView(pad, lp);
    }

    private void addControlButtonView(
            ControlLayoutManager.ControlButton btn,
            int w,
            int h,
            boolean isPortrait,
            float density,
            float globalOpacity
    ) {
        TextView tv = new TextView(getContext());
        tv.setText(btn.label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        float textSp = isPortrait ? 10.5f : 11.5f;
        if (btn.label != null && btn.label.length() >= 5) {
            textSp -= 1.0f;
        }
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);

        boolean toggleOn = inputController != null && btn.toggleable && inputController.isToggleActive(btn.id);
        tv.setBackground(buildButtonBg(btn, toggleOn, density));
        float targetAlpha = editMode
                ? (btn.visible ? 0.92f : 0.35f)
                : (toggleOn ? 1.0f : clamp(btn.opacity * globalOpacity, 0.12f, 1.0f));
        tv.setAlpha(targetAlpha);
        tv.setRotation(btn.rotation);
        float btnScale = clamp(btn.scale <= 0f ? 1.0f : btn.scale, 0.5f, 2.0f);
        tv.setScaleX(btnScale);
        tv.setScaleY(btnScale);

        int minPx = Math.round((isPortrait ? 34 : 38) * density);
        int bw = Math.max(minPx, Math.round(btn.width * w));
        int bh = Math.max(minPx, Math.round(btn.height * h));
        LayoutParams lp = new LayoutParams(bw, bh);
        lp.leftMargin = Math.min(Math.max(0, w - bw), Math.round(btn.x * w));
        lp.topMargin = Math.min(Math.max(0, h - bh), Math.round(btn.y * h));

        tv.setOnTouchListener((v, ev) -> handleButtonTouch(v, btn, ev, w, h, density, globalOpacity));
        addView(tv, lp);
    }

    private GradientDrawable buildButtonBg(
            ControlLayoutManager.ControlButton btn,
            boolean active,
            float density
    ) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        int fillColor;
        int strokeColor;
        if (active) {
            fillColor = Color.argb(210, 124, 58, 237);
            strokeColor = Color.argb(245, 233, 213, 255);
        } else if (ControlLayoutManager.TYPE_FIRE.equals(btn.type) || "MOUSE_LEFT".equals(btn.binding)) {
            fillColor = Color.argb(155, 58, 20, 44);
            strokeColor = Color.argb(195, 244, 114, 182);
        } else if (ControlLayoutManager.TYPE_AIM.equals(btn.type) || "MOUSE_RIGHT".equals(btn.binding)) {
            fillColor = Color.argb(155, 22, 36, 66);
            strokeColor = Color.argb(195, 96, 165, 250);
        } else if (ControlLayoutManager.TYPE_SCROLL_UP.equals(btn.type)
                || ControlLayoutManager.TYPE_SCROLL_DOWN.equals(btn.type)) {
            fillColor = Color.argb(148, 16, 40, 52);
            strokeColor = Color.argb(180, 56, 189, 248);
        } else if (btn.toggleable) {
            fillColor = Color.argb(152, 34, 22, 58);
            strokeColor = Color.argb(205, 168, 85, 247);
        } else {
            fillColor = Color.argb(148, 18, 22, 41);
            strokeColor = Color.argb(175, 148, 163, 184);
        }
        if (!active && btn.bgColor != null && !btn.bgColor.trim().isEmpty()
                && !"#12162B".equalsIgnoreCase(btn.bgColor.trim())) {
            try {
                int parsed = Color.parseColor(btn.bgColor.trim());
                fillColor = Color.argb(175, Color.red(parsed), Color.green(parsed), Color.blue(parsed));
            } catch (IllegalArgumentException ignored) {
                // Keep default semantic color
            }
        }
        bg.setColor(fillColor);
        bg.setCornerRadius(btn.borderRadius * density);
        bg.setStroke(Math.max(2, Math.round((active ? 2.0f : 1.4f) * density)), strokeColor);
        return bg;
    }

    private boolean handleMousePadTouch(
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
                btn.x = clamp(origNormX + (event.getRawX() - dragStartRawX) / containerW, 0f, Math.max(0f, 1f - btn.width));
                btn.y = clamp(origNormY + (event.getRawY() - dragStartRawY) / containerH, 0f, Math.max(0f, 1f - btn.height));
                LayoutParams lp = (LayoutParams) view.getLayoutParams();
                lp.leftMargin = Math.round(btn.x * containerW);
                lp.topMargin = Math.round(btn.y * containerH);
                view.setLayoutParams(lp);
                return true;
            }
            return true;
        }

        if (inputController == null) return false;
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mousePadPointerId = pointerId;
                lastPadX = event.getX(actionIndex);
                lastPadY = event.getY(actionIndex);
                padDownX = lastPadX;
                padDownY = lastPadY;
                padDownTimeMs = event.getEventTime();
                padMovedBeyondSlop = false;
                view.setAlpha(Math.min(1f, view.getAlpha() + 0.14f));
                return true;

            case MotionEvent.ACTION_MOVE: {
                int idx = event.findPointerIndex(mousePadPointerId);
                if (idx == -1) return true;
                float x = event.getX(idx);
                float y = event.getY(idx);
                float dx = x - lastPadX;
                float dy = y - lastPadY;
                lastPadX = x;
                lastPadY = y;
                if (!padMovedBeyondSlop
                        && Math.hypot(x - padDownX, y - padDownY) > touchSlopPx) {
                    padMovedBeyondSlop = true;
                }
                dispatchPointerMovement(dx, dy);
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (action == MotionEvent.ACTION_UP
                        && !padMovedBeyondSlop
                        && (event.getEventTime() - padDownTimeMs) < 240L
                        && inputController.isVirtualMouseVisible()) {
                    // Quick tap on trackpad while cursor is unlocked clicks LMB
                    String tapSource = "pad_tap:" + btn.id;
                    inputController.pressMouseButton(tapSource, GlfwKeyCodes.MOUSE_BUTTON_LEFT, true);
                    inputController.pressMouseButton(tapSource, GlfwKeyCodes.MOUSE_BUTTON_LEFT, false);
                }
                mousePadPointerId = MotionEvent.INVALID_POINTER_ID;
                float globalOpacity = layout != null ? clamp(layout.overlayOpacity, 0.15f, 1.0f) : 1.0f;
                view.setAlpha(clamp(btn.opacity * globalOpacity, 0.12f, 0.92f));
                return true;

            default:
                return true;
        }
    }

    private boolean handleButtonTouch(
            View view,
            ControlLayoutManager.ControlButton btn,
            MotionEvent event,
            int containerW,
            int containerH,
            float density,
            float globalOpacity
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
                btn.x = clamp(origNormX + (event.getRawX() - dragStartRawX) / containerW, 0f, Math.max(0f, 1f - btn.width));
                btn.y = clamp(origNormY + (event.getRawY() - dragStartRawY) / containerH, 0f, Math.max(0f, 1f - btn.height));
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
            view.setBackground(buildButtonBg(btn, active, density));
            view.setAlpha(active ? 1.0f : clamp(btn.opacity * globalOpacity, 0.12f, 1.0f));
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            inputController.dispatchButtonTouch(btn, false);
            if (!btn.toggleable) {
                view.setBackground(buildButtonBg(btn, false, density));
                view.setAlpha(clamp(btn.opacity * globalOpacity, 0.12f, 1.0f));
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode || inputController == null) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();

        // Two-finger vertical gesture -> mouse scroll wheel
        if (event.getPointerCount() >= 2) {
            float avgY = (event.getY(0) + event.getY(1)) / 2f;
            if (!twoFingerScrolling || action == MotionEvent.ACTION_POINTER_DOWN) {
                lastTwoFingerY = avgY;
                twoFingerScrolling = true;
                lookPointerId = MotionEvent.INVALID_POINTER_ID;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dy = avgY - lastTwoFingerY;
                if (Math.abs(dy) > 4f) {
                    inputController.scrollWheel(0f, -dy / 24f);
                    lastTwoFingerY = avgY;
                }
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                twoFingerScrolling = false;
                lookPointerId = event.getPointerId(actionIndex);
                lastLookX = event.getX(actionIndex);
                lastLookY = event.getY(actionIndex);
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (twoFingerScrolling) return true;
                int idx = event.findPointerIndex(lookPointerId);
                if (idx == -1) return true;
                float x = event.getX(idx);
                float y = event.getY(idx);
                float dx = x - lastLookX;
                float dy = y - lastLookY;
                lastLookX = x;
                lastLookY = y;
                dispatchPointerMovement(dx, dy);
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int liftedId = event.getPointerId(actionIndex);
                if (liftedId == lookPointerId) {
                    int remainingIdx = actionIndex == 0 ? 1 : 0;
                    if (remainingIdx < event.getPointerCount()) {
                        lookPointerId = event.getPointerId(remainingIdx);
                        lastLookX = event.getX(remainingIdx);
                        lastLookY = event.getY(remainingIdx);
                    } else {
                        lookPointerId = MotionEvent.INVALID_POINTER_ID;
                    }
                }
                twoFingerScrolling = event.getPointerCount() > 2;
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                lookPointerId = MotionEvent.INVALID_POINTER_ID;
                twoFingerScrolling = false;
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    private void dispatchPointerMovement(float dx, float dy) {
        if (inputController == null) return;
        if (inputController.isVirtualMouseVisible()) {
            inputController.moveVirtualCursor(dx, dy, Math.max(1f, getWidth()), Math.max(1f, getHeight()));
            positionCursor();
        } else {
            inputController.moveCamera(dx, dy);
        }
    }

    private void positionCursor() {
        if (cursorView == null || inputController == null) return;
        LayoutParams lp = (LayoutParams) cursorView.getLayoutParams();
        lp.leftMargin = Math.round(inputController.getCursorX() * getWidth());
        lp.topMargin = Math.round(inputController.getCursorY() * getHeight());
        cursorView.setLayoutParams(lp);
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
