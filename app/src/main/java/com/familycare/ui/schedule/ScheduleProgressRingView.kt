package com.familycare.ui.schedule

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Custom circular progress ring for the Schedule progress card.
 * Starts at 12 o'clock (-90f) and safely renders 0% (no arc) when total == 0.
 */
class ScheduleProgressRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var progress: Float = 0f
    private val arcRect = RectF()
    private val strokeWidthPx: Float = 5f * resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E5F1EB")
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#00614F")
    }

    fun getCurrentProgress(): Float = progress

    fun setProgressValue(value: Float) {
        progress = if (value.isNaN()) 0f else value.coerceIn(0f, 100f)
        invalidate()
    }

    fun setProgress(taken: Int, total: Int) {
        val target = if (total <= 0 || taken <= 0) {
            0f
        } else {
            ((taken.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 100f)
        }
        setProgressValue(target)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val halfStroke = strokeWidthPx / 2f
        val left = paddingLeft + halfStroke
        val top = paddingTop + halfStroke
        val right = width - paddingRight - halfStroke
        val bottom = height - paddingBottom - halfStroke
        if (right <= left || bottom <= top) return

        arcRect.set(left, top, right, bottom)
        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        if (progress > 0f && !progress.isNaN()) {
            val sweepAngle = (progress / 100f) * 360f
            canvas.drawArc(arcRect, -90f, sweepAngle, false, progressPaint)
        }
    }
}
