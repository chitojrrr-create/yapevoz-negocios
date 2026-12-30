package com.yapevoz.negocios

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat

class WeeklyChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var buckets: List<DayBucket> = emptyList()
    private var animFactor = 1f
    private var animator: ValueAnimator? = null
    private val rect = RectF()

    private val barCyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.checalo_cyan)
        style = Paint.Style.FILL
    }
    private val barAmberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.checalo_amber)
        style = Paint.Style.FILL
    }
    private val barEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_grid)
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_grid)
        strokeWidth = 2f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.chart_label)
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.scaledDensity
    }
    private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textAlign = Paint.Align.CENTER
        textSize = 9.5f * resources.displayMetrics.scaledDensity
        isFakeBoldText = true
    }

    fun setData(data: List<DayBucket>, animate: Boolean = true) {
        buckets = data
        animator?.cancel()
        if (animate) {
            animFactor = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener {
                    animFactor = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            animFactor = 1f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (buckets.isEmpty() || width == 0 || height == 0) return

        val topPad = 18f * resources.displayMetrics.density
        val botPad = 22f * resources.displayMetrics.density
        val chartH = (height - topPad - botPad).coerceAtLeast(10f)
        val baseY = topPad + chartH

        canvas.drawLine(0f, baseY, width.toFloat(), baseY, gridPaint)

        val maxCents = buckets.maxOfOrNull { it.totalCents }?.coerceAtLeast(100L) ?: 100L
        val slotW = width.toFloat() / buckets.size
        val barW = (slotW * 0.46f).coerceAtMost(28f * resources.displayMetrics.density)
        val corner = 6f * resources.displayMetrics.density
        val minBarH = 4f * resources.displayMetrics.density

        buckets.forEachIndexed { idx, b ->
            val cx = idx * slotW + slotW / 2f
            val ratio = (b.totalCents.toFloat() / maxCents.toFloat()).coerceIn(0f, 1f)
            val bh = if (b.totalCents > 0L) {
                (chartH * ratio * animFactor).coerceAtLeast(minBarH)
            } else {
                minBarH
            }

            rect.set(cx - barW / 2f, baseY - bh, cx + barW / 2f, baseY)
            val paint = when {
                b.totalCents == 0L -> barEmptyPaint
                b.isToday -> barAmberPaint
                else -> barCyanPaint
            }
            canvas.drawRoundRect(rect, corner, corner, paint)

            if (b.totalCents > 0L && animFactor > 0.7f) {
                canvas.drawText(Formatters.formatMoneyCompact(b.totalCents), cx, baseY - bh - 5f, valPaint)
            }

            labelPaint.isFakeBoldText = b.isToday
            canvas.drawText(b.label, cx, height - 4f * resources.displayMetrics.density, labelPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
