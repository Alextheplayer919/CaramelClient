package org.chimeramc.client.launcher.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import org.chimeramc.client.R;

/**
 * The CaramelClient wordmark with the Caramel apple leaf resting on the final "t".
 *
 * <p>The launch screen used to show the app icon and a status line, which reads as a generic
 * spinner. The wordmark is the hero instead: one drawn string, so the leaf can be anchored to the
 * glyph rather than to a guessed pixel offset, and it stays attached to the "t" at every text size
 * and locale. The leaf is drawn first so the letter always wins if the two touch.
 */
public class CaramelWordmarkView extends View {

    private static final String WORDMARK = "CaramelClient";
    private static final String BEFORE_LAST_T = "CaramelClien";
    private static final float TEXT_SIZE_SP = 34f;
    private static final float LEAF_SCALE = 0.62f;
    private static final float LEAF_TILT_DEGREES = -22f;

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect textBounds = new Rect();
    private final Drawable leaf;
    private final float baseTextSize;

    private float baseline;
    private float textLeft;
    private float leafCenterX;
    private float leafCenterY;
    private int leafSize;

    public CaramelWordmarkView(Context context) {
        this(context, null);
    }

    public CaramelWordmarkView(Context context, AttributeSet attrs) {
        super(context, attrs);
        baseTextSize = TEXT_SIZE_SP * getResources().getDisplayMetrics().scaledDensity;
        textPaint.setTextSize(baseTextSize);
        Typeface typeface = ResourcesCompat.getFont(context, R.font.misans);
        textPaint.setTypeface(typeface == null
                ? Typeface.DEFAULT_BOLD
                : Typeface.create(typeface, Typeface.BOLD));
        textPaint.setColor(ContextCompat.getColor(context, R.color.on_background));
        leaf = ContextCompat.getDrawable(context, R.drawable.ic_caramel_leaf);
        setContentDescription(WORDMARK);
    }

    /** Lets the launch screen follow the accent colour without changing the glyph metrics. */
    public void setTextColor(int color) {
        if (textPaint.getColor() == color) return;
        textPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        textPaint.setTextSize(baseTextSize);
        textPaint.getTextBounds(WORDMARK, 0, WORDMARK.length(), textBounds);
        float leafPx = textPaint.getTextSize() * LEAF_SCALE;
        int desiredWidth = (int) Math.ceil(getPaddingLeft() + textPaint.measureText(WORDMARK)
                + getPaddingRight() + leafPx * 0.5f);
        int width = resolveSize(desiredWidth, widthMeasureSpec);
        textPaint.setTextSize(fittedTextSize(width));
        textPaint.getTextBounds(WORDMARK, 0, WORDMARK.length(), textBounds);
        leafPx = textPaint.getTextSize() * LEAF_SCALE;
        int desiredHeight = (int) Math.ceil(getPaddingTop() + getPaddingBottom()
                + textBounds.height() + leafPx * 0.8f);
        setMeasuredDimension(width, resolveSize(desiredHeight, heightMeasureSpec));
    }

    /** Shrinks the wordmark to the width the parent allows instead of clipping it. */
    private float fittedTextSize(int width) {
        int available = width - getPaddingLeft() - getPaddingRight();
        if (available <= 0) return baseTextSize;
        textPaint.setTextSize(baseTextSize);
        float widthAtBase = textPaint.measureText(WORDMARK);
        return widthAtBase <= available ? baseTextSize : baseTextSize * available / widthAtBase;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        textPaint.setTextSize(fittedTextSize(w));
        float leafPx = textPaint.getTextSize() * LEAF_SCALE;
        leafSize = Math.round(leafPx);
        textLeft = getPaddingLeft();
        // The leaf overhangs the ascender, so the baseline is pushed down by its height and the
        // text still fits inside the measured bounds.
        baseline = getPaddingTop() + leafPx * 0.8f - textPaint.getFontMetrics().top;
        float tStart = textLeft + textPaint.measureText(BEFORE_LAST_T);
        float tWidth = textPaint.measureText("t");
        leafCenterX = tStart + tWidth * 0.55f;
        leafCenterY = baseline - textPaint.getTextSize() * 0.60f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (leaf != null && leafSize > 0) {
            int half = leafSize / 2;
            int cx = Math.round(leafCenterX);
            int cy = Math.round(leafCenterY);
            canvas.save();
            canvas.rotate(LEAF_TILT_DEGREES, cx, cy);
            leaf.setBounds(cx - half, cy - half, cx + half, cy + half);
            leaf.draw(canvas);
            canvas.restore();
        }
        canvas.drawText(WORDMARK, textLeft, baseline, textPaint);
    }
}
