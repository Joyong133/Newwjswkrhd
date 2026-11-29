package com.xboxpad.phonecontrol;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** 화면 위에 떠 있는 마우스 커서 모양 뷰. 화살표 끝이 (hotspot, hotspot) 위치입니다. */
final class CursorView extends View {
    private final int size;
    private final float pad;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private boolean pressed;
    private float pulse; // 0..1, 탭할 때 퍼지는 원 효과

    CursorView(Context c, int sizePx) {
        super(c);
        size = sizePx;
        pad = sizePx * 0.12f;

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(0xFF111111);
        stroke.setStrokeWidth(Math.max(1.5f, sizePx * 0.06f));
        stroke.setStrokeJoin(Paint.Join.ROUND);
        ring.setStyle(Paint.Style.FILL);

        float s = sizePx * 0.78f;
        arrow.moveTo(pad, pad);
        arrow.lineTo(pad, pad + s * 0.86f);
        arrow.lineTo(pad + s * 0.22f, pad + s * 0.68f);
        arrow.lineTo(pad + s * 0.36f, pad + s * 1.0f);
        arrow.lineTo(pad + s * 0.50f, pad + s * 0.94f);
        arrow.lineTo(pad + s * 0.36f, pad + s * 0.63f);
        arrow.lineTo(pad + s * 0.64f, pad + s * 0.63f);
        arrow.close();
    }

    float hotspot() { return pad; }

    void setPressedState(boolean p) {
        pressed = p;
        invalidate();
    }

    /** 탭 순간 반짝이는 효과. */
    void pulse() {
        pulse = 1f;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (pressed) {
            ring.setColor(0x553B82F6);
            canvas.drawCircle(pad, pad, size * 0.42f, ring);
        }
        if (pulse > 0f) {
            ring.setColor(((int) (0x66 * pulse) << 24) | 0x3B82F6);
            canvas.drawCircle(pad, pad, size * (0.30f + 0.30f * (1f - pulse)), ring);
            pulse -= 0.12f;
            if (pulse > 0f) postInvalidateOnAnimation();
        }
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, stroke);
    }
}
