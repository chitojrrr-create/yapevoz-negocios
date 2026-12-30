package com.yapevoz.negocios

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

class VoiceWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00CDFF")
        style = Paint.Style.FILL
    }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.FILL
    }

    private val barCount = 5
    private val rect = RectF()
    private var phase = 0f
    private var animating = false
    private var animator: ValueAnimator? = null

    fun startWave() {
        if (animating) return
        animating = true
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopWave() {
        animating = false
        animator?.cancel()
        animator = null
        phase = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        val slotW = width.toFloat() / barCount
        val barW = slotW * 0.52f
        val radius = barW / 2f
        val cy = height / 2f

        for (i in 0 until barCount) {
            val factor = if (animating) {
                val wave = (sin(phase + i * 0.95) + 1.0) * 0.5
                (0.24 + wave * 0.72).toFloat()
            } else {
                0.24f
            }
            val barH = maxOf(barW, height * factor)
            val left = i * slotW + (slotW - barW) / 2f
            rect.set(left, cy - barH / 2f, left + barW, cy + barH / 2f)
            val paint = if (i == barCount - 1) amberPaint else cyanPaint
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        stopWave()
        super.onDetachedFromWindow()
    }
}
