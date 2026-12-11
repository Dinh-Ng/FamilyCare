package com.familycare.ui.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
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

    private val zoneTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11.5f)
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

        val leftPadding = dp(38f)
        val rightPadding = dp(18f)
        val topPadding = dp(28f)
        val bottomPadding = dp(28f)

        val chartLeft = leftPadding
        val chartRight = (w - rightPadding).coerceAtLeast(chartLeft + 1f)
        val chartTop = topPadding
        val chartBottom = (h - bottomPadding).coerceAtLeast(chartTop + 1f)

        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        val minSystolic = trendPoints.minOf { it.systolic }
        val maxSystolic = trendPoints.maxOf { it.systolic }

        val minY = (floor(minOf(105f, minSystolic - 15f) / 10f) * 10f).coerceAtLeast(70f)
        val maxY = ceil(maxOf(145f, maxSystolic + 15f) / 10f) * 10f
        val yRange = (maxY - minY).coerceAtLeast(10f)

        fun getY(valUnits: Float): Float {
            val normalized = ((valUnits - minY) / yRange).coerceIn(0f, 1f)
            return chartTop + (chartH * (1f - normalized))
        }

        // Draw faint horizontal grid lines and 3-4 Y-axis tick labels
        val rangeInt = yRange.roundToInt()
        val intervals = when {
            rangeInt % 30 == 0 -> 3
            rangeInt % 20 == 0 && rangeInt <= 80 -> 2
            else -> 3
        }
        val axisFm = axisTextPaint.fontMetrics
        val axisTextOffset = -(axisFm.ascent + axisFm.descent) / 2f
        for (i in 0..intervals) {
            val tickVal = minY + (yRange * i / intervals)
            val tickY = getY(tickVal)
            canvas.drawLine(chartLeft, tickY, chartRight, tickY, gridLinePaint)
            canvas.drawText(
                tickVal.roundToInt().toString(),
                chartLeft - dp(6f),
                tickY + axisTextOffset,
                axisTextPaint
            )
        }

        // Draw optimal zone background box and dashed borders (115 - 130 mmHg)
        val zoneTop = getY(optimalMax)
        val zoneBottom = getY(optimalMin)
        canvas.drawRect(chartLeft, zoneTop, chartRight, zoneBottom, zoneBgPaint)
        canvas.drawLine(chartLeft, zoneTop, chartRight, zoneTop, zoneBorderPaint)
        canvas.drawLine(chartLeft, zoneBottom, chartRight, zoneBottom, zoneBorderPaint)

        val zoneFm = zoneTextPaint.fontMetrics
        val zoneTextHeight = zoneFm.descent - zoneFm.ascent
        val zoneLabelY = if (zoneTop - dp(6f) - zoneTextHeight >= dp(6f)) {
            zoneTop - dp(6f)
        } else {
            zoneTop + zoneTextHeight + dp(2f)
        }
        canvas.drawText(
            "Vùng tối ưu (115 - 130 mmHg)",
            chartLeft + dp(6f),
            zoneLabelY,
            zoneTextPaint
        )

        val count = trendPoints.size
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val plotInset = dp(10f).coerceAtMost(chartW * 0.1f)
        val plotLeft = chartLeft + plotInset
        val plotW = (chartW - 2f * plotInset).coerceAtLeast(1f)
        val stepX = if (count > 1) plotW / (count - 1) else 0f

        for (i in 0 until count) {
            xs[i] = if (count == 1) chartLeft + chartW / 2f else plotLeft + (i * stepX)
            ys[i] = getY(trendPoints[i].systolic)
        }

        // Draw smooth trend line only when 2+ real points exist
        if (count >= 2) {
            path.reset()
            path.moveTo(xs[0], ys[0])
            for (i in 0 until (count - 1)) {
                val cx = (xs[i] + xs[i + 1]) / 2f
                path.cubicTo(cx, ys[i], cx, ys[i + 1], xs[i + 1], ys[i + 1])
            }
            canvas.drawPath(path, linePaint)
        }

        val valueFm = valueTextPaint.fontMetrics
        val valueTextHeight = valueFm.descent - valueFm.ascent

        // Draw node dots, value labels, and X-axis date labels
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
                val labelX = xs[i].coerceIn(chartLeft + halfLabelW, chartRight - halfLabelW)
                val aboveY = ys[i] - dp(10f)
                val labelY = if (aboveY - valueTextHeight >= dp(4f)) {
                    aboveY
                } else {
                    ys[i] + dp(18f)
                }
                canvas.drawText(valueLabel, labelX, labelY, valueTextPaint)
            }

            // Draw real date label on X-axis
            val dateLabel = trendPoints[i].dateLabel
            if (dateLabel.isNotEmpty()) {
                val xPaint = if (isLast) xAxisLatestTextPaint else xAxisTextPaint
                val halfDateW = xPaint.measureText(dateLabel) / 2f
                val dateX = xs[i].coerceIn(chartLeft + halfDateW, chartRight - halfDateW)
                canvas.drawText(dateLabel, dateX, chartBottom + dp(17f), xPaint)
            }
        }
    }
}
