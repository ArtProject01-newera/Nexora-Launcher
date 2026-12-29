package com.nexora.launcher.controls;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Custom native Android virtual analog thumbstick view.
 * Emits normalized (nx, ny) vectors in [-1, 1] and supports drag-repositioning in Edit Mode.
 */
public class VirtualJoystickView extends View {

    public interface VectorListener {
        void onVectorChanged(float nx, float ny);
    }

    public interface DragListener {
        void onDragged(float rawX, float rawY, int action);
    }

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float knobOffsetX = 0f;
    private float knobOffsetY = 0f;
    private boolean editMode = false;
    private boolean selected = false;
    private VectorListener vectorListener;
    private DragListener dragListener;

    public VirtualJoystickView(Context context) {
        super(context);
        basePaint.setColor(Color.argb(145, 13, 17, 34));
        basePaint.setStyle(Paint.Style.FILL);

        innerRingPaint.setColor(Color.argb(55, 192, 132, 252));
        innerRingPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStrokeWidth(1.5f);

        ringPaint.setColor(Color.argb(190, 148, 163, 184));
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(3f);

        glowPaint.setColor(Color.argb(85, 139, 92, 246));
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(10f);

        knobPaint.setColor(Color.argb(225, 139, 92, 246));
        knobPaint.setStyle(Paint.Style.FILL);

        knobCorePaint.setColor(Color.argb(190, 216, 180, 254));
        knobCorePaint.setStyle(Paint.Style.STROKE);
        knobCorePaint.setStrokeWidth(2f);
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        updateStrokeColor();
        invalidate();
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
        updateStrokeColor();
        invalidate();
    }

    private void updateStrokeColor() {
        if (selected) {
            ringPaint.setColor(Color.argb(255, 192, 132, 252));
            ringPaint.setStrokeWidth(4f);
        } else if (editMode) {
            ringPaint.setColor(Color.argb(220, 139, 92, 246));
            ringPaint.setStrokeWidth(3f);
        } else {
            ringPaint.setColor(Color.argb(180, 148, 163, 184));
            ringPaint.setStrokeWidth(3f);
        }
    }

    public void setVectorListener(VectorListener listener) {
        this.vectorListener = listener;
    }

    public void setDragListener(DragListener listener) {
        this.dragListener = listener;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.max(8f, Math.min(cx, cy) - 10f);
        float knobRadius = radius * 0.36f;

        if (selected) {
            canvas.drawCircle(cx, cy, radius + 3f, glowPaint);
        }
        canvas.drawCircle(cx, cy, radius, basePaint);
        canvas.drawCircle(cx, cy, radius * 0.62f, innerRingPaint);
        canvas.drawCircle(cx, cy, radius, ringPaint);
        // Subtle directional tick marks
        canvas.drawLine(cx, cy - radius + 6f, cx, cy - radius + 16f, innerRingPaint);
        canvas.drawLine(cx, cy + radius - 16f, cx, cy + radius - 6f, innerRingPaint);
        canvas.drawLine(cx - radius + 6f, cy, cx - radius + 16f, cy, innerRingPaint);
        canvas.drawLine(cx + radius - 16f, cy, cx + radius - 6f, cy, innerRingPaint);

        canvas.drawCircle(cx + knobOffsetX, cy + knobOffsetY, knobRadius, knobPaint);
        canvas.drawCircle(cx + knobOffsetX, cy + knobOffsetY, knobRadius * 0.72f, knobCorePaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode) {
            if (dragListener != null) {
                dragListener.onDragged(event.getRawX(), event.getRawY(), event.getActionMasked());
            }
            return true;
        }
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float maxRadius = Math.max(1f, Math.min(cx, cy) * 0.65f);

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - cx;
            float dy = event.getY() - cy;
            float dist = (float) Math.hypot(dx, dy);
            if (dist > maxRadius) {
                dx = (dx / dist) * maxRadius;
                dy = (dy / dist) * maxRadius;
            }
            knobOffsetX = dx;
            knobOffsetY = dy;
            if (vectorListener != null) {
                vectorListener.onVectorChanged(dx / maxRadius, dy / maxRadius);
            }
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            knobOffsetX = 0f;
            knobOffsetY = 0f;
            if (vectorListener != null) {
                vectorListener.onVectorChanged(0f, 0f);
            }
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }
}
