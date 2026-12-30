package com.yapevoz.negocios

import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

class ChecaloAnimatedCheckView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00CDFF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00CDFF")
        style = Paint.Style.STROKE
    }

    private val fullPath = Path()
    private val drawnPath = Path()
    private val pathMeasure = PathMeasure()

    private var strokeProgress = 1f
    private var dotScale = 1f
    private var ringProgress = 1f
    private var animSet: AnimatorSet? = null

    private var dotCx = 0f
    private var dotCy = 0f
    private var dotRadius = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val s = minOf(w, h).toFloat()
        checkPaint.strokeWidth = s * 0.175f
        ringPaint.strokeWidth = s * 0.025f

        fullPath.reset()
        fullPath.moveTo(w * 0.18f, h * 0.56f)
        fullPath.lineTo(w * 0.40f, h * 0.78f)
        fullPath.quadTo(w * 0.56f, h * 0.46f, w * 0.72f, h * 0.30f)
        pathMeasure.setPath(fullPath, false)

        dotCx = w * 0.82f
        dotCy = h * 0.21f
        dotRadius = s * 0.105f
    }

    fun playAnimation() {
        animSet?.cancel()
        strokeProgress = 0f
        dotScale = 0f
        ringProgress = 0f

        val strokeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 460L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                strokeProgress = it.animatedValue as Float
                invalidate()
            }
        }

        val dotAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 340L
            duration = 380L
            interpolator = OvershootInterpolator(2.6f)
            addUpdateListener {
                dotScale = it.animatedValue as Float
                invalidate()
            }
        }

        val ringAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 360L
            duration = 600L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                ringProgress = it.animatedValue as Float
                invalidate()
            }
        }

        animSet = AnimatorSet().apply {
            playTogether(strokeAnim, dotAnim, ringAnim)
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        // Expanding subtle cyan ring around amber dot
        if (ringProgress > 0f && ringProgress < 1f) {
            ringPaint.alpha = ((1f - ringProgress) * 180).toInt().coerceIn(0, 255)
            val rad = dotRadius * (1.2f + ringProgress * 2.1f)
            canvas.drawCircle(dotCx, dotCy, rad, ringPaint)
        }

        // Progressive cyan checkmark stroke
        val len = pathMeasure.length
        if (len > 0f && strokeProgress > 0f) {
            drawnPath.reset()
            pathMeasure.getSegment(0f, len * strokeProgress, drawnPath, true)
            canvas.drawPath(drawnPath, checkPaint)
        }

        // Bouncing amber dot
        if (dotScale > 0.01f) {
            canvas.drawCircle(dotCx, dotCy, dotRadius * dotScale, dotPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animSet?.cancel()
        super.onDetachedFromWindow()
    }
}
