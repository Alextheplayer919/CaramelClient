package org.chimeramc.client.launcher.ui.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.core.content.ContextCompat;

import org.chimeramc.client.R;
import org.chimeramc.client.util.PersonalizationManager;

/**
 * The launch screen's horizontal progress bar with a glowing knob at the leading edge.
 *
 * <p>A ring reports "working" but not "how far", which is the question the launch screen is actually
 * asked. The bar fills with the brand's caramel-to-green gradient, the knob rides the exact edge of
 * the fill, and the colour follows the launch state: green when ready, red when failed. The
 * animation lives in the view so every caller gets the same easing, and Reduce motion makes the
 * value jump rather than glide.
 */
public class LaunchProgressBarView extends View {

    private static final float BAR_HEIGHT_DP = 11f;
    private static final float KNOB_RADIUS_DP = 10f;
    private static final float GLOW_RADIUS_DP = 16f;
    private static final long PROGRESS_ANIMATION_MS = 380L;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackBounds = new RectF();
    private final RectF fillBounds = new RectF();

    private final int amber;
    private final int green;
    private final int danger;
    private final int trackColor;
    private final float barHeight;
    private final float knobRadius;
    private final float glowRadius;

    // Created once: onDraw runs inside the launch animation, so it must not allocate a shader.
    private final Shader glowShaderNormal;
    private final Shader glowShaderDanger;
    private Shader fillShader;
    private ValueAnimator animator;
    private float fraction;
    private boolean failed;
    private boolean ready;
    private boolean animationsEnabled = true;

    public LaunchProgressBarView(Context context) {
        this(context, null);
    }

    public LaunchProgressBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        barHeight = BAR_HEIGHT_DP * density;
        knobRadius = KNOB_RADIUS_DP * density;
        glowRadius = GLOW_RADIUS_DP * density;
        amber = ContextCompat.getColor(context, R.color.caramel_amber);
        green = ContextCompat.getColor(context, R.color.caramel_green);
        danger = ContextCompat.getColor(context, R.color.error);
        trackColor = ContextCompat.getColor(context, R.color.loading_track);
        glowShaderNormal = new RadialGradient(0f, 0f, glowRadius,
                withAlpha(green, 150), Color.TRANSPARENT, Shader.TileMode.CLAMP);
        glowShaderDanger = new RadialGradient(0f, 0f, glowRadius,
                withAlpha(danger, 120), Color.TRANSPARENT, Shader.TileMode.CLAMP);
        trackPaint.setColor(trackColor);
        corePaint.setColor(Color.argb(190, 255, 255, 255));
        try {
            animationsEnabled = new PersonalizationManager(context).isShowAnimations();
        } catch (Throwable ignored) {
            animationsEnabled = true;
        }
    }

    /** Sets the bar's state: a failure wins, then readiness, then the progress value (0-100). */
    public void setState(boolean failed, boolean ready, int progress) {
        this.failed = failed;
        this.ready = ready;
        animateTo(Math.max(0f, Math.min(1f, progress / 100f)));
    }

    private void animateTo(float target) {
        if (animator != null) animator.cancel();
        if (!animationsEnabled) {
            fraction = target;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(fraction, target);
        animator.setDuration(PROGRESS_ANIMATION_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            fraction = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Inset by the knob so it stays fully visible at 0% and 100%.
        float inset = knobRadius + 2f * getResources().getDisplayMetrics().density;
        float centerY = h / 2f;
        trackBounds.set(
                getPaddingLeft() + inset,
                centerY - barHeight / 2f,
                w - getPaddingRight() - inset,
                centerY + barHeight / 2f);
        fillShader = new LinearGradient(
                trackBounds.left, 0f, trackBounds.right, 0f,
                amber, green, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (trackBounds.isEmpty()) return;
        float radius = barHeight / 2f;
        canvas.drawRoundRect(trackBounds, radius, radius, trackPaint);

        int knobColor = failed ? danger : green;
        float edge = trackBounds.left + trackBounds.width() * fraction;
        if (fraction > 0f) {
            // Keep the fill at least a full cap wide so a 1% value still reads as a rounded bar.
            float right = Math.min(trackBounds.right,
                    Math.max(edge, trackBounds.left + barHeight));
            fillBounds.set(trackBounds.left, trackBounds.top, right, trackBounds.bottom);
            if (failed || ready) {
                fillPaint.setShader(null);
                fillPaint.setColor(failed ? danger : green);
            } else {
                fillPaint.setShader(fillShader);
            }
            canvas.drawRoundRect(fillBounds, radius, radius, fillPaint);
        }

        float centerY = trackBounds.centerY();
        canvas.save();
        canvas.translate(edge, centerY);
        glowPaint.setShader(failed ? glowShaderDanger : glowShaderNormal);
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint);
        canvas.restore();

        knobPaint.setColor(knobColor);
        canvas.drawCircle(edge, centerY, knobRadius, knobPaint);
        canvas.drawCircle(edge, centerY, knobRadius * 0.42f, corePaint);
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }
}
