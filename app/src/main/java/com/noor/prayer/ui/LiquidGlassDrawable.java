package com.noor.prayer.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Custom Amulet Black & Gold Liquid Glass drawable.
 * Renders a translucent obsidian smoke fill, directional champagne-gold specular rim,
 * and an inner top sheen hairline without clipped-border artifacts.
 */
public final class LiquidGlassDrawable extends Drawable {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF rimRect = new RectF();
    private final RectF sheenRect = new RectF();

    private float cornerRadiusPx;
    private final int topFillColor;
    private final int bottomFillColor;
    private final int rimTopColor;
    private final int rimBottomColor;
    private final float strokeWidthPx;
    private final boolean drawInnerSheen;

    public LiquidGlassDrawable(
            float cornerRadiusPx,
            int topFillColor,
            int bottomFillColor,
            int rimTopColor,
            int rimBottomColor,
            float strokeWidthPx,
            boolean drawInnerSheen
    ) {
        this.cornerRadiusPx = cornerRadiusPx;
        this.topFillColor = topFillColor;
        this.bottomFillColor = bottomFillColor;
        this.rimTopColor = rimTopColor;
        this.rimBottomColor = rimBottomColor;
        this.strokeWidthPx = strokeWidthPx;
        this.drawInnerSheen = drawInnerSheen;

        fillPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(strokeWidthPx);
        sheenPaint.setStyle(Paint.Style.STROKE);
        sheenPaint.setStrokeWidth(Math.max(1f, strokeWidthPx * 0.85f));
    }

    public static LiquidGlassDrawable heroCard(float radiusPx, float strokePx) {
        return new LiquidGlassDrawable(
                radiusPx,
                0x2AD4AF37,
                0xEC0C0A07,
                0x73F2DC8C,
                0x2ED4AF37,
                strokePx,
                true
        );
    }

    public static LiquidGlassDrawable floatingPill(float radiusPx, float strokePx) {
        return new LiquidGlassDrawable(
                radiusPx,
                0xF0221C11,
                0xFA0C0A07,
                0x66FFF0C2,
                0x28D4AF37,
                strokePx,
                true
        );
    }

    public static LiquidGlassDrawable fabSurface(float radiusPx, float strokePx) {
        return new LiquidGlassDrawable(
                radiusPx,
                0x45D4AF37,
                0xFA16120B,
                0x85F2DC8C,
                0x35A67E1E,
                strokePx,
                true
        );
    }

    public static LiquidGlassDrawable sheetPanel(float radiusPx, float strokePx) {
        return new LiquidGlassDrawable(
                radiusPx,
                0xF716130E,
                0xFC080705,
                0x52FFF0C2,
                0x14D4AF37,
                strokePx,
                true
        );
    }

    public static LiquidGlassDrawable chromePill(float radiusPx, float strokePx) {
        return new LiquidGlassDrawable(
                radiusPx,
                0x1ED4AF37,
                0xD9100E0A,
                0x45E9CF7C,
                0x22A67E1E,
                strokePx,
                false
        );
    }

    public void setCornerRadius(float radiusPx) {
        if (this.cornerRadiusPx != radiusPx) {
            this.cornerRadiusPx = radiusPx;
            invalidateSelf();
        }
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 0 || h <= 0) return;

        rect.set(bounds);
        float halfStroke = strokeWidthPx * 0.5f;
        rimRect.set(
                bounds.left + halfStroke,
                bounds.top + halfStroke,
                bounds.right - halfStroke,
                bounds.bottom - halfStroke
        );

        float sheenInset = strokeWidthPx + 1.0f;
        sheenRect.set(
                bounds.left + sheenInset,
                bounds.top + sheenInset,
                bounds.right - sheenInset,
                bounds.bottom - sheenInset
        );

        fillPaint.setShader(new LinearGradient(
                bounds.left, bounds.top,
                bounds.right * 0.35f, bounds.bottom,
                topFillColor, bottomFillColor,
                Shader.TileMode.CLAMP
        ));

        rimPaint.setShader(new LinearGradient(
                bounds.left, bounds.top,
                bounds.right, bounds.bottom,
                rimTopColor, rimBottomColor,
                Shader.TileMode.CLAMP
        ));

        sheenPaint.setShader(new LinearGradient(
                bounds.left, bounds.top,
                bounds.left, bounds.top + h * 0.42f,
                NoorTokens.SPECULAR_SHEEN, 0x00FFF0C2,
                Shader.TileMode.CLAMP
        ));
    }

    @Override
    public void draw(Canvas canvas) {
        float r = Math.min(cornerRadiusPx, Math.min(rect.width(), rect.height()) * 0.5f);
        canvas.drawRoundRect(rect, r, r, fillPaint);
        if (drawInnerSheen) {
            float sr = Math.max(0f, r - strokeWidthPx - 1f);
            canvas.drawRoundRect(sheenRect, sr, sr, sheenPaint);
        }
        float rr = Math.max(0f, r - strokeWidthPx * 0.5f);
        canvas.drawRoundRect(rimRect, rr, rr, rimPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
        rimPaint.setAlpha(alpha);
        sheenPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        rimPaint.setColorFilter(colorFilter);
        sheenPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
