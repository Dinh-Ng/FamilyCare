package com.familycare.ui.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.familycare.R

class HealthBloodPressureTrendView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var points = floatArrayOf(118f, 120f, 115f, 125f, 126f, 127f, 128f)
    private val minVal = 90f
    private val maxVal = 160f

    private val optimalMin = 115f
    private val optimalMax = 130f

    private var count = points.size
    private var xs = FloatArray(count)
    private var ys = FloatArray(count)

    fun setPoints(newPoints: List<Float>) {
        if (newPoints.isEmpty()) return
        val normalized = if (newPoints.size == 1) {
            listOf(newPoints.first(), newPoints.first())
        } else {
            newPoints
        }
        points = normalized.toFloatArray()
        count = points.size
        xs = FloatArray(count)
        ys = FloatArray(count)
        invalidate()
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = ContextCompat.getColor(context, R.color.primary)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.primary)
    }

    private val dotOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x3300614F.toInt() // Soft outer glow for the last point
    }

    private val zoneBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x1F97F4D9.toInt()
    }

    private val zoneBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = ContextCompat.getColor(context, R.color.primary_fixed_dim)
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }

    private val zoneTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 34f
        color = ContextCompat.getColor(context, R.color.primary)
        isFakeBoldText = true
    }

    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if ((w <= 0f) || (h <= 0f)) return

        val paddingLeft = 16f
        val paddingRight = 16f
        val paddingTop = 48f
        val paddingBottom = 20f

        val chartW = w - paddingLeft - paddingRight
        val chartH = h - paddingTop - paddingBottom

        fun getY(valUnits: Float): Float {
            val normalized = (valUnits - minVal) / (maxVal - minVal)
            return paddingTop + (chartH * (1f - normalized))
        }

        val zoneTop = getY(optimalMax)
        val zoneBottom = getY(optimalMin)

        // Draw optimal zone background box and dashed borders
        canvas.drawRect(paddingLeft, zoneTop, w - paddingRight, zoneBottom, zoneBgPaint)
        canvas.drawLine(paddingLeft, zoneTop, w - paddingRight, zoneTop, zoneBorderPaint)
        canvas.drawLine(paddingLeft, zoneBottom, w - paddingRight, zoneBottom, zoneBorderPaint)

        // Draw optimal zone text above top dashed line
        canvas.drawText("Vùng tối ưu (115 - 130 mmHg)", paddingLeft + 8f, zoneTop - 12f, zoneTextPaint)

        val stepX = chartW / (count - 1)
        for (i in 0 until count) {
            xs[i] = paddingLeft + (i * stepX)
            ys[i] = getY(points[i])
        }

        // Draw trend line (no gradient fill underneath)
        path.reset()
        path.moveTo(xs[0], ys[0])
        for (i in 0 until (count - 1)) {
            val cx = (xs[i] + xs[i + 1]) / 2f
            path.cubicTo(cx, ys[i], cx, ys[i + 1], xs[i + 1], ys[i + 1])
        }
        canvas.drawPath(path, linePaint)

        // Draw node dots
        for (i in 0 until count) {
            if (i == (count - 1)) {
                // Highlight last point (H.nay) with outer glow and inner dot
                canvas.drawCircle(xs[i], ys[i], 16f, dotOuterPaint)
                canvas.drawCircle(xs[i], ys[i], 9f, dotPaint)
            } else {
                canvas.drawCircle(xs[i], ys[i], 7f, dotPaint)
            }
        }
    }
}
