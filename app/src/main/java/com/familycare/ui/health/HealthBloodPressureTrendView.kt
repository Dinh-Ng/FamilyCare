package com.familycare.ui.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import com.familycare.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

class HealthBloodPressureTrendView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    data class TrendPoint(
        val systolic: Float,
        val diastolic: Float? = null,
        val dateLabel: String = ""
    )

    private var trendPoints: List<TrendPoint> = emptyList()

    private val optimalMin = 115f
    private val optimalMax = 130f

    private fun dp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics
    )

    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )

    fun setTrendPoints(newPoints: List<TrendPoint>) {
        trendPoints = newPoints
        invalidate()
    }

    fun setPoints(newPoints: List<Float>) {
        setTrendPoints(newPoints.map { TrendPoint(systolic = it) })
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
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
        color = 0x3300614F.toInt()
    }

    private val zoneBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x1F97F4D9.toInt()
    }

    private val zoneBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = ContextCompat.getColor(context, R.color.primary_fixed_dim)
        pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)
    }

    private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = 0x1A00614F.toInt()
    }

    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.RIGHT
    }

    private val xAxisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.CENTER
    }

    private val xAxisLatestTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.primary)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val zoneLabelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD9EAF8F3.toInt()
    }

    private val zoneTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.primary)
        isFakeBoldText = true
    }

    private val valueTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        color = ContextCompat.getColor(context, R.color.primary)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13.5f)
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.CENTER
    }

    private val path = Path()
    private val plotRect = RectF()
    private val zoneLabelRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (trendPoints.isEmpty()) {
            val fm = emptyTextPaint.fontMetrics
            val centerY = (h / 2f) - ((fm.ascent + fm.descent) / 2f)
            canvas.drawText(
                "Chưa có dữ liệu đo huyết áp trong 7 ngày qua",
                w / 2f,
                centerY,
                emptyTextPaint
            )
            return
        }

        val leftPadding = dp(40f)
        val rightPadding = dp(22f)
        val topPadding = dp(30f)
        val bottomPadding = dp(20f)

        val plotLeft = leftPadding
        val plotRight = (w - rightPadding).coerceAtLeast(plotLeft + 1f)
        val plotTop = topPadding
        val plotBottom = (h - bottomPadding).coerceAtLeast(plotTop + 1f)
        plotRect.set(plotLeft, plotTop, plotRight, plotBottom)

        val chartW = plotRect.width()
        val chartH = plotRect.height()

        val minData = minOf(optimalMin, trendPoints.minOf { it.systolic })
        val maxData = maxOf(optimalMax, trendPoints.maxOf { it.systolic })

        val minY = (floor((minData - 15f) / 10f) * 10f).coerceAtLeast(60f)
        val maxY = ceil((maxData + 20f) / 10f) * 10f
        val yRange = (maxY - minY).coerceAtLeast(10f)

        fun getY(valUnits: Float): Float {
            val normalized = ((valUnits - minY) / yRange).coerceIn(0f, 1f)
            val rawY = plotTop + (chartH * (1f - normalized))
            return rawY.coerceIn(plotTop, plotBottom)
        }

        // Draw faint horizontal grid lines and 3-4 Y-axis tick labels (multiples of 10)
        val rangeInt = yRange.roundToInt()
        val intervals = if (rangeInt <= 40) 2 else 3
        val tickValues = buildList {
            add(minY)
            for (i in 1 until intervals) {
                val raw = minY + (yRange * i / intervals)
                val rounded = (raw / 10f).roundToInt() * 10f
                if (rounded > last() && rounded < maxY) {
                    add(rounded)
                }
            }
            if (last() < maxY) add(maxY)
        }
        val axisFm = axisTextPaint.fontMetrics
        val axisTextOffset = -(axisFm.ascent + axisFm.descent) / 2f
        for (tickVal in tickValues) {
            val tickY = getY(tickVal)
            canvas.drawLine(plotLeft, tickY, plotRight, tickY, gridLinePaint)
            canvas.drawText(
                tickVal.roundToInt().toString(),
                plotLeft - dp(6f),
                tickY + axisTextOffset,
                axisTextPaint
            )
        }

        // Draw optimal zone background box and dashed borders (115 - 130 mmHg)
        val zoneTop = getY(optimalMax)
        val zoneBottom = getY(optimalMin)
        canvas.drawRect(plotLeft, zoneTop, plotRight, zoneBottom, zoneBgPaint)
        canvas.drawLine(plotLeft, zoneTop, plotRight, zoneTop, zoneBorderPaint)
        canvas.drawLine(plotLeft, zoneBottom, plotRight, zoneBottom, zoneBorderPaint)

        val zoneText = "Vùng tối ưu (115 - 130 mmHg)"
        val zoneFm = zoneTextPaint.fontMetrics
        val zoneTextHeight = zoneFm.descent - zoneFm.ascent
        val zoneTextWidth = zoneTextPaint.measureText(zoneText)
        val zoneLabelBaselineY = if (zoneTop - dp(6f) - zoneTextHeight >= plotTop - dp(12f)) {
            zoneTop - dp(6f)
        } else {
            zoneBottom + zoneTextHeight + dp(4f)
        }
        val zoneLabelX = plotLeft + dp(8f)
        zoneLabelRect.set(
            zoneLabelX - dp(4f),
            zoneLabelBaselineY + zoneFm.ascent - dp(2f),
            (zoneLabelX + zoneTextWidth + dp(4f)).coerceAtMost(plotRight),
            zoneLabelBaselineY + zoneFm.descent + dp(2f)
        )
        canvas.drawRoundRect(zoneLabelRect, dp(6f), dp(6f), zoneLabelBgPaint)
        canvas.drawText(zoneText, zoneLabelX, zoneLabelBaselineY, zoneTextPaint)

        val count = trendPoints.size
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val plotInset = when (count) {
            1 -> 0f
            2 -> dp(36f).coerceAtMost(chartW * 0.22f)
            3 -> dp(22f).coerceAtMost(chartW * 0.15f)
            else -> dp(14f).coerceAtMost(chartW * 0.1f)
        }
        val innerLeft = plotLeft + plotInset
        val innerW = (chartW - 2f * plotInset).coerceAtLeast(1f)
        val stepX = if (count > 1) innerW / (count - 1) else 0f

        for (i in 0 until count) {
            xs[i] = if (count == 1) plotLeft + chartW / 2f else innerLeft + (i * stepX)
            ys[i] = getY(trendPoints[i].systolic)
        }

        // Draw smooth trend line only when 2+ real points exist, clamping control points inside plotRect
        if (count >= 2) {
            path.reset()
            path.moveTo(xs[0], ys[0])
            for (i in 0 until (count - 1)) {
                val cx = (xs[i] + xs[i + 1]) / 2f
                val cy1 = ys[i].coerceIn(plotTop, plotBottom)
                val cy2 = ys[i + 1].coerceIn(plotTop, plotBottom)
                path.cubicTo(cx, cy1, cx, cy2, xs[i + 1], ys[i + 1])
            }
            canvas.drawPath(path, linePaint)
        }

        val valueFm = valueTextPaint.fontMetrics

        // Draw node dots, value labels, and X-axis date/time labels
        for (i in 0 until count) {
            val isLast = i == (count - 1)
            if (isLast) {
                canvas.drawCircle(xs[i], ys[i], dp(8f), dotOuterPaint)
                canvas.drawCircle(xs[i], ys[i], dp(4.5f), dotPaint)
            } else {
                canvas.drawCircle(xs[i], ys[i], dp(3.5f), dotPaint)
            }

            // Show BP value for the latest point (and other points when spaced apart)
            if (isLast || stepX >= dp(46f)) {
                val point = trendPoints[i]
                val sysInt = point.systolic.roundToInt()
                val valueLabel = if (point.diastolic != null) {
                    "$sysInt/${point.diastolic.roundToInt()}"
                } else {
                    sysInt.toString()
                }
                val halfLabelW = valueTextPaint.measureText(valueLabel) / 2f
                val labelX = xs[i].coerceIn(plotLeft + halfLabelW, plotRight - halfLabelW)
                val aboveY = ys[i] - dp(10f)
                val labelY = if (aboveY + valueFm.ascent >= dp(2f) && ys[i] - plotTop >= dp(8f)) {
                    aboveY
                } else {
                    (ys[i] + dp(18f)).coerceAtMost(plotBottom - dp(2f))
                }
                canvas.drawText(valueLabel, labelX, labelY, valueTextPaint)
            }

            // Draw real date/time label on X-axis
            val dateLabel = trendPoints[i].dateLabel
            if (dateLabel.isNotEmpty()) {
                val xPaint = if (isLast) xAxisLatestTextPaint else xAxisTextPaint
                val halfDateW = xPaint.measureText(dateLabel) / 2f
                val dateX = xs[i].coerceIn(plotLeft + halfDateW, plotRight - halfDateW)
                canvas.drawText(dateLabel, dateX, plotBottom + dp(15f), xPaint)
            }
        }
    }
}
