package com.nexora.launcher.controls;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Fullscreen interactive Canvas editor for NEXORA virtual gamepad layouts.
 *
 * Features:
 * - High-DPI dark navy grid background with subtle purple center crosshairs & snap-to-grid.
 * - Drag-to-move, bottom-right handle resize, and top-center handle rotation for every button.
 * - Virtual joystick repositioning & resizing with live opacity.
 * - Two-finger pinch zoom (0.6x..2.6x) and pan across the entire canvas.
 * - Type-aware button visuals (Joystick, D-Pad, Mouse, Camera, Aim, Fire, Jump, Crouch, Sprint, Reload, Button, Custom).
 * - Live Preview mode with interactive tap feedback & toggle visualization.
 */
public class ControlEditorCanvasView extends View {

    public interface EditorListener {
        void onSelectionChanged(@Nullable ControlLayoutManager.ControlButton selectedButton, boolean joystickSelected);
        void onBeforeTransform();
        void onLayoutMutated(boolean isContinuousDrag);
        void onZoomChanged(float zoom);
    }

    private enum DragMode {
        NONE,
        MOVE_BUTTON,
        RESIZE_BUTTON,
        ROTATE_BUTTON,
        MOVE_JOYSTICK,
        RESIZE_JOYSTICK,
        PAN_CANVAS
    }

    private static final float MIN_ZOOM = 0.6f;
    private static final float MAX_ZOOM = 2.6f;
    private static final float GRID_SNAP_STEP = 0.02f; // 2% normalized snap
    private static final float ROT_SNAP_STEP = 5f;     // 5 degree snap

    private ControlLayoutManager.ControlLayout layout;
    private EditorListener listener;

    private String selectedButtonId = null;
    private boolean joystickSelected = false;
    private boolean snapToGrid = true;
    private boolean showGrid = true;
    private boolean livePreviewMode = false;
    private boolean portraitPreview = false;

    // Viewport transform
    private float zoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private final RectF stageRect = new RectF();

    // Gesture state
    private ScaleGestureDetector scaleDetector;
    private DragMode dragMode = DragMode.NONE;
    private float downCanvasX;
    private float downCanvasY;
    private float lastTouchX;
    private float lastTouchY;
    private float lastFocusX;
    private float lastFocusY;
    private boolean wasScaling = false;
    private boolean didEmitBeforeTransform = false;
    private boolean didMutateDuringDrag = false;

    private float origX;
    private float origY;
    private float origW;
    private float origH;
    private float origJoySize;
    private float origRotation;
    private float rotateStartAngle;

    // Live preview active state
    private final Set<String> previewPressedIds = new HashSet<>();
    private final Set<String> previewToggledIds = new HashSet<>();
    private boolean previewJoyActive = false;
    private float previewJoyNx = 0f;
    private float previewJoyNy = 0f;

    // Paints
    private final Paint bgPaint = new Paint();
    private final Paint stageFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stageBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint minorGridPaint = new Paint();
    private final Paint majorGridPaint = new Paint();
    private final Paint axisPaint = new Paint();
    private final Paint btnFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnHiddenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF tempRect = new RectF();
    private final Path tempPath = new Path();
    private float density = 1f;
    private float handleRadiusPx = 14f;

    public ControlEditorCanvasView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public ControlEditorCanvasView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ControlEditorCanvasView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        handleRadiusPx = 13f * density;

        bgPaint.setColor(Color.parseColor("#040610"));

        stageFillPaint.setColor(Color.parseColor("#070B18"));
        stageFillPaint.setStyle(Paint.Style.FILL);

        stageBorderPaint.setColor(Color.argb(120, 139, 92, 246));
        stageBorderPaint.setStyle(Paint.Style.STROKE);
        stageBorderPaint.setStrokeWidth(1.5f * density);

        minorGridPaint.setColor(Color.argb(20, 148, 163, 184));
        minorGridPaint.setStrokeWidth(1f);

        majorGridPaint.setColor(Color.argb(44, 139, 92, 246));
        majorGridPaint.setStrokeWidth(1.2f);

        axisPaint.setColor(Color.argb(80, 192, 132, 252));
        axisPaint.setStrokeWidth(1.4f);
        axisPaint.setPathEffect(new DashPathEffect(new float[]{8f * density, 6f * density}, 0f));

        btnFillPaint.setStyle(Paint.Style.FILL);
        btnStrokePaint.setStyle(Paint.Style.STROKE);
        btnGlowPaint.setStyle(Paint.Style.STROKE);

        btnHiddenPaint.setStyle(Paint.Style.STROKE);
        btnHiddenPaint.setColor(Color.argb(120, 148, 163, 184));
        btnHiddenPaint.setStrokeWidth(1.2f * density);
        btnHiddenPaint.setPathEffect(new DashPathEffect(new float[]{5f * density, 4f * density}, 0f));

        labelPaint.setColor(Color.WHITE);
        labelPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        labelPaint.setTextAlign(Paint.Align.CENTER);

        subLabelPaint.setColor(Color.argb(200, 196, 181, 253));
        subLabelPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        subLabelPaint.setTextAlign(Paint.Align.CENTER);

        badgePaint.setStyle(Paint.Style.FILL);

        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);

        handleFillPaint.setStyle(Paint.Style.FILL);
        handleStrokePaint.setStyle(Paint.Style.STROKE);
        handleStrokePaint.setColor(Color.WHITE);
        handleStrokePaint.setStrokeWidth(1.6f * density);

        hudBgPaint.setColor(Color.argb(230, 12, 16, 36));
        hudBgPaint.setStyle(Paint.Style.FILL);

        hudTextPaint.setColor(Color.parseColor("#E9D5FF"));
        hudTextPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        hudTextPaint.setTextSize(10.5f * density);
        hudTextPaint.setTextAlign(Paint.Align.CENTER);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                if (livePreviewMode) return false;
                float prevZoom = zoom;
                float factor = detector.getScaleFactor();
                zoom = clamp(zoom * factor, MIN_ZOOM, MAX_ZOOM);
                if (Math.abs(zoom - prevZoom) > 0.0001f) {
                    // Keep pinch focal point anchored
                    float fx = detector.getFocusX() - getWidth() / 2f;
                    float fy = detector.getFocusY() - getHeight() / 2f;
                    float ratio = zoom / prevZoom;
                    panX = fx - (fx - panX) * ratio;
                    panY = fy - (fy - panY) * ratio;
                    clampPan();
                    if (listener != null) {
                        listener.onZoomChanged(zoom);
                    }
                    invalidate();
                }
                return true;
            }
        });
    }

    public void setEditorListener(EditorListener listener) {
        this.listener = listener;
    }

    public void setLayout(ControlLayoutManager.ControlLayout layout) {
        this.layout = layout;
        // Validate selection still exists
        if (selectedButtonId != null && findButtonById(selectedButtonId) == null) {
            selectedButtonId = null;
        }
        if (joystickSelected && (layout == null || !layout.joystickEnabled)) {
            joystickSelected = false;
        }
        invalidate();
    }

    public void setSnapToGrid(boolean snapToGrid) {
        this.snapToGrid = snapToGrid;
        invalidate();
    }

    public boolean isSnapToGrid() {
        return snapToGrid;
    }

    public void setShowGrid(boolean showGrid) {
        this.showGrid = showGrid;
        invalidate();
    }

    public boolean isShowGrid() {
        return showGrid;
    }

    public void setPortraitPreview(boolean portraitPreview) {
        this.portraitPreview = portraitPreview;
        updateStageRect();
        invalidate();
    }

    public boolean isPortraitPreview() {
        return portraitPreview;
    }

    public void setLivePreviewMode(boolean livePreviewMode) {
        this.livePreviewMode = livePreviewMode;
        previewPressedIds.clear();
        previewToggledIds.clear();
        previewJoyActive = false;
        previewJoyNx = 0f;
        previewJoyNy = 0f;
        if (livePreviewMode) {
            zoom = 1.0f;
            panX = 0f;
            panY = 0f;
            if (listener != null) listener.onZoomChanged(zoom);
        }
        invalidate();
    }

    public boolean isLivePreviewMode() {
        return livePreviewMode;
    }

    public void setZoom(float newZoom) {
        this.zoom = clamp(newZoom, MIN_ZOOM, MAX_ZOOM);
        if (Math.abs(this.zoom - 1.0f) < 0.02f) {
            this.panX = 0f;
            this.panY = 0f;
        }
        clampPan();
        if (listener != null) listener.onZoomChanged(this.zoom);
        invalidate();
    }

    public float getZoom() {
        return zoom;
    }

    public void resetView() {
        zoom = 1.0f;
        panX = 0f;
        panY = 0f;
        if (listener != null) listener.onZoomChanged(zoom);
        invalidate();
    }

    public void selectButton(@Nullable String buttonId) {
        selectedButtonId = buttonId;
        joystickSelected = false;
        if (listener != null) {
            listener.onSelectionChanged(findButtonById(buttonId), false);
        }
        invalidate();
    }

    public void selectJoystick() {
        if (layout == null || !layout.joystickEnabled) return;
        selectedButtonId = null;
        joystickSelected = true;
        if (listener != null) {
            listener.onSelectionChanged(null, true);
        }
        invalidate();
    }

    public void clearSelection() {
        selectedButtonId = null;
        joystickSelected = false;
        if (listener != null) {
            listener.onSelectionChanged(null, false);
        }
        invalidate();
    }

    @Nullable
    public ControlLayoutManager.ControlButton getSelectedButton() {
        return findButtonById(selectedButtonId);
    }

    public boolean isJoystickSelected() {
        return joystickSelected && layout != null && layout.joystickEnabled;
    }

    @Nullable
    private ControlLayoutManager.ControlButton findButtonById(@Nullable String id) {
        if (layout == null || id == null) return null;
        for (ControlLayoutManager.ControlButton btn : layout.buttons) {
            if (id.equals(btn.id)) return btn;
        }
        return null;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateStageRect();
    }

    private void updateStageRect() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            stageRect.setEmpty();
            return;
        }
        if (portraitPreview && w > h) {
            float targetH = h * 0.92f;
            float targetW = Math.min(w * 0.92f, targetH * (9f / 16f));
            float left = (w - targetW) / 2f;
            float top = (h - targetH) / 2f;
            stageRect.set(left, top, left + targetW, top + targetH);
        } else {
            stageRect.set(0f, 0f, w, h);
        }
    }

    private void clampPan() {
        float w = getWidth();
        float h = getHeight();
        float maxPanX = Math.max(w * 0.35f, w * (zoom - 1f) * 0.65f);
        float maxPanY = Math.max(h * 0.35f, h * (zoom - 1f) * 0.65f);
        panX = clamp(panX, -maxPanX, maxPanX);
        panY = clamp(panY, -maxPanY, maxPanY);
    }

    private float screenToCanvasX(float sx) {
        float cx = getWidth() / 2f;
        return (sx - cx - panX) / zoom + cx;
    }

    private float screenToCanvasY(float sy) {
        float cy = getHeight() / 2f;
        return (sy - cy - panY) / zoom + cy;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        canvas.drawRect(0, 0, w, h, bgPaint);

        if (stageRect.isEmpty()) {
            updateStageRect();
        }

        canvas.save();
        float cx = w / 2f;
        float cy = h / 2f;
        canvas.translate(cx + panX, cy + panY);
        canvas.scale(zoom, zoom);
        canvas.translate(-cx, -cy);

        // Stage background & glowing border
        canvas.drawRect(stageRect, stageFillPaint);

        if (showGrid && !livePreviewMode) {
            drawGrid(canvas, w, h);
        }

        if (!livePreviewMode) {
            canvas.drawRect(stageRect, stageBorderPaint);
        }

        if (layout != null) {
            // 1. Optional legacy virtual joystick
            if (layout.joystickEnabled) {
                drawJoystick(canvas, w, h);
            }

            // 2. Draw mouse movement trackpads behind buttons
            ControlLayoutManager.ControlButton selectedRef = null;
            for (ControlLayoutManager.ControlButton btn : layout.buttons) {
                if (!ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type)) continue;
                if (!btn.visible && livePreviewMode) continue;
                if (selectedButtonId != null && selectedButtonId.equals(btn.id)) {
                    selectedRef = btn;
                    continue;
                }
                drawButton(canvas, btn, w, h, false);
            }

            // 3. Draw keyboard & mouse buttons (selected drawn last on top)
            for (ControlLayoutManager.ControlButton btn : layout.buttons) {
                if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(btn.type)) continue;
                if (!btn.visible && livePreviewMode) continue;
                if (selectedButtonId != null && selectedButtonId.equals(btn.id)) {
                    selectedRef = btn;
                    continue;
                }
                drawButton(canvas, btn, w, h, false);
            }
            if (selectedRef != null) {
                drawButton(canvas, selectedRef, w, h, !livePreviewMode);
            }

            // 3. Selection handles & live HUD readout
            if (!livePreviewMode) {
                if (joystickSelected && layout.joystickEnabled) {
                    drawJoystickSelectionHandles(canvas, w, h);
                } else if (selectedRef != null) {
                    drawButtonSelectionHandles(canvas, selectedRef, w, h);
                }
            }
        }

        canvas.restore();
    }

    private void drawGrid(Canvas canvas, int w, int h) {
        int minorCols = 40; // 2.5% subtle lines
        for (int i = 1; i < minorCols; i++) {
            float x = w * (i / (float) minorCols);
            canvas.drawLine(x, 0, x, h, (i % 2 == 0) ? majorGridPaint : minorGridPaint);
        }
        int minorRows = 20;
        for (int i = 1; i < minorRows; i++) {
            float y = h * (i / (float) minorRows);
            canvas.drawLine(0, y, w, y, (i % 2 == 0) ? majorGridPaint : minorGridPaint);
        }

        // Center crosshair guides
        canvas.drawLine(w / 2f, 0, w / 2f, h, axisPaint);
        canvas.drawLine(0, h / 2f, w, h / 2f, axisPaint);

        // Subtle outer corner brackets
        float bracket = 18f * density;
        float pad = 10f * density;
        Paint cornerPaint = majorGridPaint;
        cornerPaint.setStrokeWidth(2f * density);
        canvas.drawLine(pad, pad, pad + bracket, pad, cornerPaint);
        canvas.drawLine(pad, pad, pad, pad + bracket, cornerPaint);
        canvas.drawLine(w - pad - bracket, pad, w - pad, pad, cornerPaint);
        canvas.drawLine(w - pad, pad, w - pad, pad + bracket, cornerPaint);
        canvas.drawLine(pad, h - pad, pad + bracket, h - pad, cornerPaint);
        canvas.drawLine(pad, h - pad - bracket, pad, h - pad, cornerPaint);
        canvas.drawLine(w - pad - bracket, h - pad, w - pad, h - pad, cornerPaint);
        canvas.drawLine(w - pad, h - pad - bracket, w - pad, h - pad, cornerPaint);
        cornerPaint.setStrokeWidth(1.2f);
    }

    private RectF getJoystickRect(int w, int h) {
        float sizePx = Math.min(w, h) * layout.joystickSize * 1.45f;
        float left = layout.joystickX * w;
        float top = layout.joystickY * h;
        tempRect.set(left, top, left + sizePx, top + sizePx);
        return tempRect;
    }

    private void drawJoystick(Canvas canvas, int w, int h) {
        RectF r = getJoystickRect(w, h);
        float cx = r.centerX();
        float cy = r.centerY();
        float radius = Math.max(10f, r.width() / 2f - 4f * density);
        float knobR = radius * 0.36f;
        int alpha = Math.round(clamp(layout.joystickOpacity, 0.15f, 1f) * 255f);

        if (joystickSelected && !livePreviewMode) {
            btnGlowPaint.setColor(Color.argb(95, 139, 92, 246));
            btnGlowPaint.setStrokeWidth(10f * density);
            canvas.drawCircle(cx, cy, radius + 2f * density, btnGlowPaint);
        }

        // Base frosted circle
        btnFillPaint.setColor(Color.argb(Math.round(alpha * 0.62f), 14, 18, 36));
        canvas.drawCircle(cx, cy, radius, btnFillPaint);

        // Inner ring
        btnStrokePaint.setColor(Color.argb(Math.round(alpha * 0.45f), 192, 132, 252));
        btnStrokePaint.setStrokeWidth(1.2f * density);
        canvas.drawCircle(cx, cy, radius * 0.62f, btnStrokePaint);

        // Outer neon ring
        boolean active = joystickSelected && !livePreviewMode;
        btnStrokePaint.setColor(active
                ? Color.parseColor("#C084FC")
                : Color.argb(Math.round(alpha * 0.85f), 139, 92, 246));
        btnStrokePaint.setStrokeWidth((active ? 2.5f : 1.8f) * density);
        canvas.drawCircle(cx, cy, radius, btnStrokePaint);

        // Cardinal tick marks
        iconPaint.setColor(Color.argb(Math.round(alpha * 0.6f), 216, 180, 254));
        iconPaint.setStrokeWidth(1.5f * density);
        canvas.drawLine(cx, cy - radius + 5f * density, cx, cy - radius + 12f * density, iconPaint);
        canvas.drawLine(cx, cy + radius - 12f * density, cx, cy + radius - 5f * density, iconPaint);
        canvas.drawLine(cx - radius + 5f * density, cy, cx - radius + 12f * density, cy, iconPaint);
        canvas.drawLine(cx + radius - 12f * density, cy, cx + radius - 5f * density, cy, iconPaint);

        // Thumb knob
        float maxOff = radius * 0.56f;
        float kx = cx + (livePreviewMode && previewJoyActive ? previewJoyNx * maxOff : 0f);
        float ky = cy + (livePreviewMode && previewJoyActive ? previewJoyNy * maxOff : 0f);
        btnFillPaint.setColor(Color.argb(Math.min(255, Math.round(alpha * 0.92f)), 139, 92, 246));
        canvas.drawCircle(kx, ky, knobR, btnFillPaint);
        btnStrokePaint.setColor(Color.argb(Math.round(alpha * 0.88f), 233, 213, 255));
        btnStrokePaint.setStrokeWidth(1.5f * density);
        canvas.drawCircle(kx, ky, knobR * 0.72f, btnStrokePaint);

        if (!livePreviewMode) {
            subLabelPaint.setTextSize(9f * density);
            subLabelPaint.setColor(Color.argb(200, 226, 232, 240));
            canvas.drawText("WASD STICK", cx, ky + 3.2f * density, subLabelPaint);
        }
    }

    private void drawJoystickSelectionHandles(Canvas canvas, int w, int h) {
        RectF r = getJoystickRect(w, h);
        // Bottom-right resize knob
        float hx = r.right;
        float hy = r.bottom;
        drawResizeKnob(canvas, hx, hy);

        String hud = String.format(Locale.US, "JOYSTICK  X:%d%% Y:%d%%  SZ:%d%%",
                Math.round(layout.joystickX * 100f),
                Math.round(layout.joystickY * 100f),
                Math.round(layout.joystickSize * 100f));
        drawHudPill(canvas, r.centerX(), Math.max(22f * density, r.top - 16f * density), hud);
    }

    private RectF getButtonRect(ControlLayoutManager.ControlButton btn, int w, int h) {
        if (stageRect.isEmpty()) {
            updateStageRect();
        }
        float sx = stageRect.left;
        float sy = stageRect.top;
        float sw = Math.max(1f, stageRect.width());
        float sh = Math.max(1f, stageRect.height());
        float left = sx + btn.x * sw;
        float top = sy + btn.y * sh;
        float bw = Math.max(30f * density, btn.width * sw);
        float bh = Math.max(28f * density, btn.height * sh);
        tempRect.set(left, top, left + bw, top + bh);
        return tempRect;
    }

    private void drawButton(Canvas canvas, ControlLayoutManager.ControlButton btn, int w, int h, boolean isSelected) {
        RectF r = getButtonRect(btn, w, h);
        float cx = r.centerX();
        float cy = r.centerY();
        float corner = Math.min(Math.min(r.width(), r.height()) / 2f, btn.borderRadius * density);

        float globalOp = (layout != null && layout.overlayOpacity > 0f) ? clamp(layout.overlayOpacity, 0.15f, 1f) : 1f;
        float alphaF = livePreviewMode
                ? btn.opacity * globalOp
                : (btn.visible ? Math.max(0.28f, btn.opacity * globalOp) : 0.25f);
        boolean isPressed = livePreviewMode && previewPressedIds.contains(btn.id);
        boolean isToggled = livePreviewMode && previewToggledIds.contains(btn.id);
        if (isPressed || isToggled) alphaF = 1.0f;
        int alpha = Math.round(clamp(alphaF, 0.1f, 1f) * 255f);

        canvas.save();
        canvas.rotate(btn.rotation, cx, cy);

        // Selected neon outer glow
        if (isSelected) {
            btnGlowPaint.setColor(Color.argb(95, 168, 85, 247));
            btnGlowPaint.setStrokeWidth(9f * density);
            canvas.drawRoundRect(r, corner, corner, btnGlowPaint);
        }

        // Fill color tinted subtly by control category
        int baseColor = getFillRgbForType(btn.type, isPressed || isToggled);
        btnFillPaint.setColor(Color.argb(Math.round(alpha * 0.72f), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));
        canvas.drawRoundRect(r, corner, corner, btnFillPaint);

        // Border stroke
        if (!btn.visible && !livePreviewMode) {
            canvas.drawRoundRect(r, corner, corner, btnHiddenPaint);
        } else if (isSelected) {
            btnStrokePaint.setColor(Color.parseColor("#C084FC"));
            btnStrokePaint.setStrokeWidth(2.4f * density);
            canvas.drawRoundRect(r, corner, corner, btnStrokePaint);
        } else if (isToggled || isPressed) {
            btnStrokePaint.setColor(Color.parseColor("#E9D5FF"));
            btnStrokePaint.setStrokeWidth(2.2f * density);
            canvas.drawRoundRect(r, corner, corner, btnStrokePaint);
        } else if (btn.toggleable) {
            btnStrokePaint.setColor(Color.argb(Math.round(alpha * 0.85f), 168, 85, 247));
            btnStrokePaint.setStrokeWidth(1.6f * density);
            canvas.drawRoundRect(r, corner, corner, btnStrokePaint);
        } else {
            btnStrokePaint.setColor(Color.argb(Math.round(alpha * 0.75f), 148, 163, 184));
            btnStrokePaint.setStrokeWidth(1.4f * density);
            canvas.drawRoundRect(r, corner, corner, btnStrokePaint);
        }

        // Type-specific background glyph
        drawTypeGlyph(canvas, btn.type, r, alpha);

        // Primary label
        String text = (btn.label == null || btn.label.isEmpty()) ? "BTN" : btn.label;
        float textSize = clamp(Math.min(r.height() * 0.30f, 15f * density), 8.5f * density, 15f * density);
        labelPaint.setTextSize(textSize);
        labelPaint.setColor(Color.argb(Math.min(255, Math.round(alpha * 1.05f)), 248, 250, 252));
        float labelY = r.height() >= 40f * density
                ? cy + textSize * 0.12f
                : cy + textSize * 0.36f;
        canvas.drawText(text, cx, labelY, labelPaint);

        // Key / controller binding caption inside larger buttons
        if (r.height() >= 40f * density) {
            String bindText = GlfwKeyCodes.shortDisplayLabel(btn.binding);
            subLabelPaint.setTextSize(Math.max(7f * density, Math.min(9.5f * density, textSize * 0.68f)));
            subLabelPaint.setColor(Color.argb(Math.round(alpha * 0.88f), 192, 132, 252));
            canvas.drawText(bindText, cx, cy + textSize * 0.95f, subLabelPaint);
        }

        // Tiny toggle dot indicator
        if (btn.toggleable) {
            badgePaint.setColor(isToggled ? Color.parseColor("#10B981") : Color.parseColor("#A855F7"));
            canvas.drawCircle(r.right - 8f * density, r.top + 8f * density, 3f * density, badgePaint);
        }

        // Controller binding pill indicator at top-left
        if (btn.controllerBinding != null && !btn.controllerBinding.isEmpty() && !livePreviewMode) {
            String gp = btn.controllerBinding.replace("BUTTON_", "").replace("THUMB", "L/R").replace("DPAD_", "D-");
            if (gp.length() > 4) gp = gp.substring(0, 4);
            subLabelPaint.setTextSize(7.2f * density);
            subLabelPaint.setColor(Color.argb(215, 34, 211, 238));
            canvas.drawText(gp, r.left + 14f * density, r.top + 10.5f * density, subLabelPaint);
        }

        canvas.restore();
    }

    private void drawTypeGlyph(Canvas canvas, String type, RectF r, int alpha) {
        if (type == null) return;
        float cx = r.centerX();
        float cy = r.centerY();
        float s = Math.min(r.width(), r.height()) * 0.34f;
        iconPaint.setColor(Color.argb(Math.round(alpha * 0.25f), 216, 180, 254));
        iconPaint.setStrokeWidth(1.8f * density);

        if (ControlLayoutManager.TYPE_DPAD.equals(type)) {
            float arm = s * 0.42f;
            tempPath.reset();
            tempPath.moveTo(cx - arm, cy - s);
            tempPath.lineTo(cx + arm, cy - s);
            tempPath.lineTo(cx + arm, cy - arm);
            tempPath.lineTo(cx + s, cy - arm);
            tempPath.lineTo(cx + s, cy + arm);
            tempPath.lineTo(cx + arm, cy + arm);
            tempPath.lineTo(cx + arm, cy + s);
            tempPath.lineTo(cx - arm, cy + s);
            tempPath.lineTo(cx - arm, cy + arm);
            tempPath.lineTo(cx - s, cy + arm);
            tempPath.lineTo(cx - s, cy - arm);
            tempPath.lineTo(cx - arm, cy - arm);
            tempPath.close();
            canvas.drawPath(tempPath, iconPaint);
        } else if (ControlLayoutManager.TYPE_AIM.equals(type) || ControlLayoutManager.TYPE_CAMERA.equals(type)) {
            canvas.drawCircle(cx, cy, s * 0.72f, iconPaint);
            canvas.drawLine(cx - s, cy, cx - s * 0.4f, cy, iconPaint);
            canvas.drawLine(cx + s * 0.4f, cy, cx + s, cy, iconPaint);
            canvas.drawLine(cx, cy - s, cx, cy - s * 0.4f, iconPaint);
            canvas.drawLine(cx, cy + s * 0.4f, cx, cy + s, iconPaint);
        } else if (ControlLayoutManager.TYPE_MOUSE.equals(type)
                || ControlLayoutManager.TYPE_MOUSE_BUTTON.equals(type)) {
            tempRect.set(cx - s * 0.58f, cy - s * 0.8f, cx + s * 0.58f, cy + s * 0.8f);
            canvas.drawRoundRect(tempRect, s * 0.55f, s * 0.55f, iconPaint);
            canvas.drawLine(cx, cy - s * 0.55f, cx, cy - s * 0.1f, iconPaint);
        } else if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(type)) {
            float m = 12f * density;
            canvas.drawLine(r.left + m, r.centerY(), r.right - m, r.centerY(), iconPaint);
            canvas.drawLine(r.centerX(), r.top + m, r.centerX(), r.bottom - m, iconPaint);
            canvas.drawCircle(cx, cy, Math.min(r.width(), r.height()) * 0.16f, iconPaint);
        }
    }

    private int getFillRgbForType(String type, boolean active) {
        if (active) return Color.rgb(124, 58, 237);
        if (ControlLayoutManager.TYPE_FIRE.equals(type)) return Color.rgb(58, 20, 44);
        if (ControlLayoutManager.TYPE_AIM.equals(type)) return Color.rgb(24, 34, 62);
        if (ControlLayoutManager.TYPE_JUMP.equals(type)) return Color.rgb(28, 24, 64);
        if (ControlLayoutManager.TYPE_CROUCH.equals(type) || ControlLayoutManager.TYPE_SPRINT.equals(type)) {
            return Color.rgb(34, 22, 58);
        }
        if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(type)) {
            return Color.rgb(14, 34, 52);
        }
        if (ControlLayoutManager.TYPE_MOUSE.equals(type)
                || ControlLayoutManager.TYPE_MOUSE_BUTTON.equals(type)
                || ControlLayoutManager.TYPE_CAMERA.equals(type)
                || ControlLayoutManager.TYPE_SCROLL_UP.equals(type)
                || ControlLayoutManager.TYPE_SCROLL_DOWN.equals(type)) {
            return Color.rgb(16, 36, 48);
        }
        return Color.rgb(19, 24, 46);
    }

    private void drawButtonSelectionHandles(Canvas canvas, ControlLayoutManager.ControlButton btn, int w, int h) {
        RectF r = getButtonRect(btn, w, h);
        float cx = r.centerX();
        float cy = r.centerY();

        canvas.save();
        canvas.rotate(btn.rotation, cx, cy);

        // Bottom-right resize knob
        drawResizeKnob(canvas, r.right, r.bottom);

        // Top-center rotate handle
        float stalkTop = r.top - 22f * density;
        iconPaint.setColor(Color.parseColor("#C084FC"));
        iconPaint.setStrokeWidth(1.5f * density);
        canvas.drawLine(cx, r.top, cx, stalkTop, iconPaint);
        handleFillPaint.setColor(Color.parseColor("#06B6D4"));
        canvas.drawCircle(cx, stalkTop, 7.5f * density, handleFillPaint);
        canvas.drawCircle(cx, stalkTop, 7.5f * density, handleStrokePaint);

        canvas.restore();

        // Unrotated HUD readout pill
        String hud = dragMode == DragMode.ROTATE_BUTTON
                ? String.format(Locale.US, "ROT: %.0f°", btn.rotation)
                : String.format(Locale.US, "X:%d%% Y:%d%%  %d×%d%%",
                Math.round(btn.x * 100f),
                Math.round(btn.y * 100f),
                Math.round(btn.width * 100f),
                Math.round(btn.height * 100f));
        float pillY = r.top < 46f * density ? r.bottom + 20f * density : r.top - 38f * density;
        drawHudPill(canvas, cx, pillY, hud);
    }

    private void drawResizeKnob(Canvas canvas, float hx, float hy) {
        handleFillPaint.setColor(Color.parseColor("#9333EA"));
        canvas.drawCircle(hx, hy, 9f * density, handleFillPaint);
        canvas.drawCircle(hx, hy, 9f * density, handleStrokePaint);
    }

    private void drawHudPill(Canvas canvas, float cx, float cy, String text) {
        float textW = hudTextPaint.measureText(text);
        float padX = 8f * density;
        float halfH = 10f * density;
        float left = clamp(cx - textW / 2f - padX, 4f, Math.max(4f, getWidth() - textW - padX * 2f - 4f));
        tempRect.set(left, cy - halfH, left + textW + padX * 2f, cy + halfH);
        canvas.drawRoundRect(tempRect, 6f * density, 6f * density, hudBgPaint);
        btnStrokePaint.setColor(Color.argb(140, 168, 85, 247));
        btnStrokePaint.setStrokeWidth(1f * density);
        canvas.drawRoundRect(tempRect, 6f * density, 6f * density, btnStrokePaint);
        canvas.drawText(text, tempRect.centerX(), tempRect.centerY() + 3.5f * density, hudTextPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (layout == null) return false;
        int action = event.getActionMasked();

        if (livePreviewMode) {
            return handleLivePreviewTouch(event);
        }

        // Feed ScaleGestureDetector first for pinch zoom
        scaleDetector.onTouchEvent(event);
        if (scaleDetector.isInProgress() || event.getPointerCount() >= 2) {
            float avgX = 0f;
            float avgY = 0f;
            int pc = event.getPointerCount();
            for (int i = 0; i < pc; i++) {
                avgX += event.getX(i);
                avgY += event.getY(i);
            }
            avgX /= pc;
            avgY /= pc;
            if (!wasScaling || action == MotionEvent.ACTION_POINTER_DOWN) {
                lastFocusX = avgX;
                lastFocusY = avgY;
                wasScaling = true;
                dragMode = DragMode.NONE;
            } else if (action == MotionEvent.ACTION_MOVE) {
                panX += (avgX - lastFocusX);
                panY += (avgY - lastFocusY);
                lastFocusX = avgX;
                lastFocusY = avgY;
                clampPan();
                invalidate();
            }
            return true;
        }

        if (wasScaling) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                wasScaling = false;
            }
            return true;
        }

        float cx = screenToCanvasX(event.getX());
        float cy = screenToCanvasY(event.getY());
        int w = getWidth();
        int h = getHeight();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downCanvasX = cx;
                downCanvasY = cy;
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                didEmitBeforeTransform = false;
                didMutateDuringDrag = false;
                dragMode = DragMode.NONE;

                // 1. Check handles on currently selected button
                ControlLayoutManager.ControlButton curBtn = findButtonById(selectedButtonId);
                if (curBtn != null) {
                    if (hitTestButtonRotateHandle(curBtn, w, h, cx, cy)) {
                        dragMode = DragMode.ROTATE_BUTTON;
                        RectF br = getButtonRect(curBtn, w, h);
                        origRotation = curBtn.rotation;
                        rotateStartAngle = (float) Math.toDegrees(Math.atan2(cy - br.centerY(), cx - br.centerX()));
                        return true;
                    }
                    if (hitTestButtonResizeHandle(curBtn, w, h, cx, cy)) {
                        dragMode = DragMode.RESIZE_BUTTON;
                        origW = curBtn.width;
                        origH = curBtn.height;
                        return true;
                    }
                }

                // 2. Check resize handle on selected joystick
                if (joystickSelected && layout.joystickEnabled) {
                    RectF jr = getJoystickRect(w, h);
                    if (dist(cx, cy, jr.right, jr.bottom) <= handleRadiusPx / zoom + 10f * density) {
                        dragMode = DragMode.RESIZE_JOYSTICK;
                        origJoySize = layout.joystickSize;
                        return true;
                    }
                }

                // 3. Hit-test buttons from top-most to bottom-most
                for (int i = layout.buttons.size() - 1; i >= 0; i--) {
                    ControlLayoutManager.ControlButton btn = layout.buttons.get(i);
                    if (hitTestButtonBody(btn, w, h, cx, cy)) {
                        selectedButtonId = btn.id;
                        joystickSelected = false;
                        dragMode = DragMode.MOVE_BUTTON;
                        origX = btn.x;
                        origY = btn.y;
                        if (listener != null) listener.onSelectionChanged(btn, false);
                        invalidate();
                        return true;
                    }
                }

                // 4. Hit-test virtual joystick
                if (layout.joystickEnabled) {
                    RectF jr = getJoystickRect(w, h);
                    float jcx = jr.centerX();
                    float jcy = jr.centerY();
                    if (dist(cx, cy, jcx, jcy) <= jr.width() / 2f) {
                        selectedButtonId = null;
                        joystickSelected = true;
                        dragMode = DragMode.MOVE_JOYSTICK;
                        origX = layout.joystickX;
                        origY = layout.joystickY;
                        if (listener != null) listener.onSelectionChanged(null, true);
                        invalidate();
                        return true;
                    }
                }

                // 5. Empty canvas tap -> deselect & allow single-finger pan when zoomed
                selectedButtonId = null;
                joystickSelected = false;
                if (listener != null) listener.onSelectionChanged(null, false);
                if (zoom > 1.02f) {
                    dragMode = DragMode.PAN_CANVAS;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (dragMode == DragMode.PAN_CANVAS) {
                    panX += (event.getX() - lastTouchX);
                    panY += (event.getY() - lastTouchY);
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    clampPan();
                    invalidate();
                    return true;
                }
                if (dragMode == DragMode.NONE) return true;

                if (!didEmitBeforeTransform && (Math.abs(cx - downCanvasX) > 2f || Math.abs(cy - downCanvasY) > 2f)) {
                    didEmitBeforeTransform = true;
                    if (listener != null) listener.onBeforeTransform();
                }

                if (dragMode == DragMode.MOVE_BUTTON) {
                    ControlLayoutManager.ControlButton b = findButtonById(selectedButtonId);
                    if (b != null) {
                        float stageW = Math.max(1f, stageRect.width());
                        float stageH = Math.max(1f, stageRect.height());
                        float nx = origX + (cx - downCanvasX) / stageW;
                        float ny = origY + (cy - downCanvasY) / stageH;
                        if (snapToGrid) {
                            nx = snap(nx, GRID_SNAP_STEP);
                            ny = snap(ny, GRID_SNAP_STEP);
                        }
                        b.x = clamp(nx, 0f, Math.max(0f, 1f - b.width));
                        b.y = clamp(ny, 0f, Math.max(0f, 1f - b.height));
                        didMutateDuringDrag = true;
                        if (listener != null) listener.onLayoutMutated(true);
                        invalidate();
                    }
                } else if (dragMode == DragMode.RESIZE_BUTTON) {
                    ControlLayoutManager.ControlButton b = findButtonById(selectedButtonId);
                    if (b != null) {
                        float stageW = Math.max(1f, stageRect.width());
                        float stageH = Math.max(1f, stageRect.height());
                        float maxW = ControlLayoutManager.TYPE_MOUSE_MOVE.equals(b.type) ? 0.65f : 0.45f;
                        float maxH = ControlLayoutManager.TYPE_MOUSE_MOVE.equals(b.type) ? 0.65f : 0.45f;
                        float nw = origW + (cx - downCanvasX) / stageW;
                        float nh = origH + (cy - downCanvasY) / stageH;
                        if (snapToGrid) {
                            nw = snap(nw, 0.01f);
                            nh = snap(nh, 0.01f);
                        }
                        b.width = clamp(nw, 0.04f, Math.min(maxW, 1f - b.x));
                        b.height = clamp(nh, 0.05f, Math.min(maxH, 1f - b.y));
                        didMutateDuringDrag = true;
                        if (listener != null) listener.onLayoutMutated(true);
                        invalidate();
                    }
                } else if (dragMode == DragMode.ROTATE_BUTTON) {
                    ControlLayoutManager.ControlButton b = findButtonById(selectedButtonId);
                    if (b != null) {
                        RectF br = getButtonRect(b, w, h);
                        float angle = (float) Math.toDegrees(Math.atan2(cy - br.centerY(), cx - br.centerX()));
                        float nextRot = origRotation + (angle - rotateStartAngle);
                        while (nextRot > 180f) nextRot -= 360f;
                        while (nextRot < -180f) nextRot += 360f;
                        if (snapToGrid) {
                            nextRot = snap(nextRot, ROT_SNAP_STEP);
                        }
                        b.rotation = clamp(nextRot, -180f, 180f);
                        didMutateDuringDrag = true;
                        if (listener != null) listener.onLayoutMutated(true);
                        invalidate();
                    }
                } else if (dragMode == DragMode.MOVE_JOYSTICK) {
                    RectF jr = getJoystickRect(w, h);
                    float maxX = Math.max(0f, 1f - jr.width() / Math.max(1f, w));
                    float maxY = Math.max(0f, 1f - jr.height() / Math.max(1f, h));
                    float nx = origX + (cx - downCanvasX) / Math.max(1f, w);
                    float ny = origY + (cy - downCanvasY) / Math.max(1f, h);
                    if (snapToGrid) {
                        nx = snap(nx, GRID_SNAP_STEP);
                        ny = snap(ny, GRID_SNAP_STEP);
                    }
                    layout.joystickX = clamp(nx, 0f, maxX);
                    layout.joystickY = clamp(ny, 0f, maxY);
                    didMutateDuringDrag = true;
                    if (listener != null) listener.onLayoutMutated(true);
                    invalidate();
                } else if (dragMode == DragMode.RESIZE_JOYSTICK) {
                    float delta = ((cx - downCanvasX) + (cy - downCanvasY)) / 2f;
                    float base = Math.max(1f, Math.min(w, h) * 1.45f);
                    float ns = origJoySize + delta / base;
                    if (snapToGrid) {
                        ns = snap(ns, 0.01f);
                    }
                    layout.joystickSize = clamp(ns, 0.12f, 0.42f);
                    didMutateDuringDrag = true;
                    if (listener != null) listener.onLayoutMutated(true);
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (didMutateDuringDrag && listener != null) {
                    listener.onLayoutMutated(false);
                }
                dragMode = DragMode.NONE;
                didMutateDuringDrag = false;
                invalidate();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    private boolean handleLivePreviewTouch(MotionEvent event) {
        int w = getWidth();
        int h = getHeight();
        int action = event.getActionMasked();
        float tx = event.getX();
        float ty = event.getY();

        if (action == MotionEvent.ACTION_DOWN) {
            if (layout.joystickEnabled) {
                RectF jr = getJoystickRect(w, h);
                if (dist(tx, ty, jr.centerX(), jr.centerY()) <= jr.width() / 2f) {
                    previewJoyActive = true;
                    updatePreviewJoy(tx, ty, jr);
                    invalidate();
                    return true;
                }
            }
            for (int i = layout.buttons.size() - 1; i >= 0; i--) {
                ControlLayoutManager.ControlButton b = layout.buttons.get(i);
                if (!b.visible) continue;
                if (hitTestButtonBody(b, w, h, tx, ty)) {
                    if (b.toggleable) {
                        if (previewToggledIds.contains(b.id)) {
                            previewToggledIds.remove(b.id);
                        } else {
                            previewToggledIds.add(b.id);
                        }
                    } else {
                        previewPressedIds.add(b.id);
                    }
                    invalidate();
                    return true;
                }
            }
            return true;
        } else if (action == MotionEvent.ACTION_MOVE && previewJoyActive) {
            updatePreviewJoy(tx, ty, getJoystickRect(w, h));
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            previewPressedIds.clear();
            previewJoyActive = false;
            previewJoyNx = 0f;
            previewJoyNy = 0f;
            invalidate();
            return true;
        }
        return true;
    }

    private void updatePreviewJoy(float tx, float ty, RectF jr) {
        float maxR = Math.max(1f, jr.width() * 0.32f);
        float dx = tx - jr.centerX();
        float dy = ty - jr.centerY();
        float d = (float) Math.hypot(dx, dy);
        if (d > maxR) {
            dx = (dx / d) * maxR;
            dy = (dy / d) * maxR;
        }
        previewJoyNx = dx / maxR;
        previewJoyNy = dy / maxR;
    }

    private float[] toLocalPoint(ControlLayoutManager.ControlButton btn, int w, int h, float px, float py) {
        RectF r = getButtonRect(btn, w, h);
        float cx = r.centerX();
        float cy = r.centerY();
        double rad = Math.toRadians(-btn.rotation);
        float dx = px - cx;
        float dy = py - cy;
        float lx = (float) (dx * Math.cos(rad) - dy * Math.sin(rad)) + cx;
        float ly = (float) (dx * Math.sin(rad) + dy * Math.cos(rad)) + cy;
        return new float[]{lx, ly};
    }

    private boolean hitTestButtonBody(ControlLayoutManager.ControlButton btn, int w, int h, float px, float py) {
        float[] local = toLocalPoint(btn, w, h, px, py);
        RectF r = getButtonRect(btn, w, h);
        return r.contains(local[0], local[1]);
    }

    private boolean hitTestButtonResizeHandle(ControlLayoutManager.ControlButton btn, int w, int h, float px, float py) {
        float[] local = toLocalPoint(btn, w, h, px, py);
        RectF r = getButtonRect(btn, w, h);
        return dist(local[0], local[1], r.right, r.bottom) <= handleRadiusPx / zoom + 10f * density;
    }

    private boolean hitTestButtonRotateHandle(ControlLayoutManager.ControlButton btn, int w, int h, float px, float py) {
        float[] local = toLocalPoint(btn, w, h, px, py);
        RectF r = getButtonRect(btn, w, h);
        return dist(local[0], local[1], r.centerX(), r.top - 22f * density) <= handleRadiusPx / zoom + 10f * density;
    }

    private static float dist(float x1, float y1, float x2, float y2) {
        return (float) Math.hypot(x2 - x1, y2 - y1);
    }

    private static float snap(float value, float step) {
        return Math.round(value / step) * step;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
