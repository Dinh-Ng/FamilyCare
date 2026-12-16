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
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Custom chart view for displaying physical tracking trends (Height, Weight, BMI)
 * with optional safe range band, reference line, and empty state message.
 */
class HealthPhysicalChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    data class ChartPoint(
        val value: Float,
        val label: String,
    )

    private var points: List<ChartPoint> = emptyList()
    private var safeMin: Float? = null
    private var safeMax: Float? = null
    private var referenceValue: Float? = null
    private var emptyMessage: String? = null
    private var useDecimalAxis: Boolean = true

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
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

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x26BDC9C4.toInt()
    }

    private val safeZoneBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x1F97F4D9.toInt()
    }

    private val safeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ContextCompat.getColor(context, R.color.chart_orange)
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }

    private val referencePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ContextCompat.getColor(context, R.color.primary)
        pathEffect = DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f)
    }

    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * scaledDensity
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.RIGHT
    }

    private val xLabelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * scaledDensity
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.CENTER
    }

    private val valueLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * scaledDensity
        color = ContextCompat.getColor(context, R.color.primary)
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * scaledDensity
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.CENTER
    }

    private val path = Path()

    fun setChartData(
        newPoints: List<ChartPoint>,
        safeRange: ClosedFloatingPointRange<Float>? = null,
        reference: Float? = null,
        useDecimals: Boolean = true,
        emptyText: String? = null,
    ) {
        points = newPoints
        safeMin = safeRange?.start
        safeMax = safeRange?.endInclusive
        referenceValue = reference
        useDecimalAxis = useDecimals
        emptyMessage = emptyText
        invalidate()
    }

    fun showEmptyState(message: String) {
        points = emptyList()
        safeMin = null
        safeMax = null
        referenceValue = null
        emptyMessage = message
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (points.isEmpty()) {
            val msg = emptyMessage ?: "Chưa có dữ liệu"
            drawCenteredEmptyMessage(canvas, msg, w, h)
            return
        }

        val paddingLeft = 36f * density
        val paddingRight = 14f * density
        val paddingTop = 14f * density
        val paddingBottom = 22f * density

        val chartW = (w - paddingLeft - paddingRight).coerceAtLeast(1f)
        val chartH = (h - paddingTop - paddingBottom).coerceAtLeast(1f)

        var rawMin = points.minOf { it.value }
        var rawMax = points.maxOf { it.value }
        safeMin?.let { rawMin = minOf(rawMin, it) }
        safeMax?.let { rawMax = maxOf(rawMax, it) }
        referenceValue?.let {
            rawMin = minOf(rawMin, it)
            rawMax = maxOf(rawMax, it)
        }

        val span = (rawMax - rawMin).coerceAtLeast(if (useDecimalAxis) 4f else 10f)
        val pad = span * 0.18f
        val minVal = floor((rawMin - pad).toDouble()).toFloat().coerceAtLeast(0f)
        val maxVal = ceil((rawMax + pad).toDouble()).toFloat().coerceAtLeast(minVal + 1f)

        fun getY(value: Float): Float {
            val normalized = ((value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
            return paddingTop + (chartH * (1f - normalized))
        }

        // Draw 4 horizontal gridlines and Y-axis ticks
        val tickCount = 3
        val axisFontOffset = (axisTextPaint.descent() + axisTextPaint.ascent()) / 2f
        for (i in 0..tickCount) {
            val fraction = i.toFloat() / tickCount
            val tickVal = minVal + (maxVal - minVal) * (1f - fraction)
            val y = paddingTop + chartH * fraction
            canvas.drawLine(paddingLeft, y, w - paddingRight, y, gridPaint)
            val label = if (useDecimalAxis && (maxVal - minVal) < 20f) {
                String.format(Locale.US, "%.1f", tickVal)
            } else {
                tickVal.toInt().toString()
            }
            canvas.drawText(label, paddingLeft - 6f * density, y - axisFontOffset, axisTextPaint)
        }

        // Draw safe range band (Ngưỡng an toàn)
        val sMin = safeMin
        val sMax = safeMax
        if (sMin != null && sMax != null && sMax > sMin) {
            val topY = getY(sMax)
            val bottomY = getY(sMin)
            canvas.drawRect(paddingLeft, topY, w - paddingRight, bottomY, safeZoneBgPaint)
            canvas.drawLine(paddingLeft, topY, w - paddingRight, topY, safeBorderPaint)
            canvas.drawLine(paddingLeft, bottomY, w - paddingRight, bottomY, safeBorderPaint)
        }

        // Draw reference line (Mức tham chiếu)
        referenceValue?.let { ref ->
            val refY = getY(ref)
            canvas.drawLine(paddingLeft, refY, w - paddingRight, refY, referencePaint)
        }

        val xBottomY = h - 4f * density
        val count = points.size

        val plotLeft = paddingLeft
        val plotRight = w - paddingRight
        fun clampLabelX(rawX: Float, halfTextWidth: Float): Float {
            if (chartW <= halfTextWidth * 2f) {
                return plotLeft + chartW / 2f
            }
            return rawX.coerceIn(plotLeft + halfTextWidth, plotRight - halfTextWidth)
        }

        if (count == 1) {
            val pt = points[0]
            val cx = paddingLeft + chartW / 2f
            val cy = getY(pt.value)
            canvas.drawLine(paddingLeft, cy, w - paddingRight, cy, referencePaint)
            canvas.drawCircle(cx, cy, 8f * density, dotOuterPaint)
            canvas.drawCircle(cx, cy, 4.5f * density, dotPaint)
            val formattedVal = if (pt.value % 1f == 0f) {
                pt.value.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", pt.value)
            }
            canvas.drawText(formattedVal, cx, cy - 11f * density, valueLabelPaint)
            val halfW = xLabelTextPaint.measureText(pt.label) / 2f
            canvas.drawText(pt.label, clampLabelX(cx, halfW), xBottomY, xLabelTextPaint)
            return
        }

        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val stepX = chartW / (count - 1)
        for (i in 0 until count) {
            xs[i] = paddingLeft + i * stepX
            ys[i] = getY(points[i].value)
        }

        path.reset()
        path.moveTo(xs[0], ys[0])
        for (i in 0 until count - 1) {
            val cx = (xs[i] + xs[i + 1]) / 2f
            path.cubicTo(cx, ys[i], cx, ys[i + 1], xs[i + 1], ys[i + 1])
        }
        canvas.drawPath(path, linePaint)

        for (i in 0 until count) {
            if (i == count - 1) {
                canvas.drawCircle(xs[i], ys[i], 8f * density, dotOuterPaint)
                canvas.drawCircle(xs[i], ys[i], 4.5f * density, dotPaint)
            } else {
                canvas.drawCircle(xs[i], ys[i], 3.2f * density, dotPaint)
            }
        }

        // Draw non-overlapping X-axis labels clamped inside plotRect
        val maxLabels = 5
        val labelStep = if (count <= maxLabels) 1 else ceil(count.toDouble() / maxLabels).toInt()
        val minLabelGap = 6f * density
        val lastHalfW = xLabelTextPaint.measureText(points[count - 1].label) / 2f
        val lastClampedX = clampLabelX(xs[count - 1], lastHalfW)
        val lastLeftEdge = lastClampedX - lastHalfW
        var lastDrawnRightEdge = Float.NEGATIVE_INFINITY

        for (i in 0 until count) {
            val isCandidate = (i == 0 || i == count - 1 || i % labelStep == 0)
            if (!isCandidate) continue

            val label = points[i].label
            val halfW = xLabelTextPaint.measureText(label) / 2f
            val labelX = clampLabelX(xs[i], halfW)
            val leftEdge = labelX - halfW
            val rightEdge = labelX + halfW

            val fitsAfterPrevious = leftEdge >= lastDrawnRightEdge + minLabelGap
            val fitsBeforeLast = (i == count - 1) || (rightEdge + minLabelGap <= lastLeftEdge)

            if (i == 0 || (fitsAfterPrevious && fitsBeforeLast)) {
                canvas.drawText(label, labelX, xBottomY, xLabelTextPaint)
                lastDrawnRightEdge = rightEdge
            }
        }
    }

    private fun drawCenteredEmptyMessage(canvas: Canvas, message: String, w: Float, h: Float) {
        val maxCharsPerLine = 36
        val words = message.split(" ")
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxCharsPerLine) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current.clear()
                current.append(word)
            }
        }
        if (current.isNotEmpty()) {
            lines.add(current.toString())
        }
        val lineHeight = emptyTextPaint.textSize * 1.35f
        val startY = (h / 2f) - ((lines.size - 1) * lineHeight / 2f) -
            (emptyTextPaint.descent() + emptyTextPaint.ascent()) / 2f
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, w / 2f, startY + index * lineHeight, emptyTextPaint)
        }
    }
}
