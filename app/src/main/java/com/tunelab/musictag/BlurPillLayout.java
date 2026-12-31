package com.tunelab.musictag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

/**
 * 底部悬浮胶囊：Android 12+ 用 RenderEffect 对身后的列表做实时模糊（磨砂玻璃），
 * 低版本退化为半透明镂空填充。
 */
public class BlurPillLayout extends LinearLayout {

    private View backdrop;
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();
    private final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint solidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float radius;
    private float density;
    private boolean blurActive;

    public BlurPillLayout(Context c) {
        super(c);
        init(c);
    }

    public BlurPillLayout(Context c, AttributeSet a) {
        super(c, a);
        init(c);
    }

    public BlurPillLayout(Context c, AttributeSet a, int d) {
        super(c, a, d);
        init(c);
    }

    private void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        radius = 28f * density;
        glassPaint.setColor(c.getResources().getColor(R.color.pill_glass));
        borderPaint.setColor(c.getResources().getColor(R.color.pill_border));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Math.max(1f, density));
        solidPaint.setColor(c.getResources().getColor(R.color.pill));
        blurActive = Build.VERSION.SDK_INT >= 31;
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
    }

    /** 指定被模糊的背景视图（通常是内容容器）。 */
    public void setBackdrop(View v) {
        backdrop = v;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        rect.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);

        if (blurActive && canvas.isHardwareAccelerated() && backdrop != null) {
            BlurApi31.draw(canvas, clipPath, backdrop, w, h, 22f * density, glassPaint, this);
        } else {
            canvas.drawPath(clipPath, solidPaint);
        }
        canvas.drawPath(clipPath, borderPaint);
    }

    /** 单独成类，避免低版本 ROM 加载 API 31 的 RenderEffect / RenderNode。 */
    private static final class BlurApi31 {
        private static android.graphics.RenderNode sNode;

        static void draw(Canvas canvas, Path clipPath, View backdrop, int w, int h,
                         float sigma, Paint glassPaint, View self) {
            if (Build.VERSION.SDK_INT < 31) return;
            if (sNode == null) sNode = new android.graphics.RenderNode("navBlur");
            sNode.setPosition(0, 0, w, h);
            android.graphics.RecordingCanvas rc = sNode.beginRecording();
            int[] me = new int[2];
            int[] bd = new int[2];
            self.getLocationOnScreen(me);
            backdrop.getLocationOnScreen(bd);
            rc.translate(bd[0] - me[0], bd[1] - me[1]);
            backdrop.draw(rc);
            sNode.endRecording();
            sNode.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                    sigma, sigma, android.graphics.Shader.TileMode.CLAMP));
            canvas.save();
            canvas.clipPath(clipPath);
            canvas.drawRenderNode(sNode);
            canvas.drawRect(0, 0, w, h, glassPaint);
            canvas.restore();
        }
    }
}