package com.johnliang119.speedtest.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin

/**
 * 自繪速度儀表：240° 弧、對數刻度 0–1000 Mbps，中央顯示即時數值與目前階段。
 */
class GaugeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    companion object {
        private const val START_ANGLE = 150f
        private const val SWEEP = 240f
        private const val MAX = 1000.0
        private val TICKS = doubleArrayOf(0.0, 1.0, 5.0, 10.0, 50.0, 100.0, 250.0, 500.0, 1000.0)
    }

    private val density = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#2A3442")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#3DDC97")
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A97A8"); textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B8C4D2"); textAlign = Paint.Align.CENTER
    }
    private val phasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3DDC97"); textAlign = Paint.Align.CENTER
    }
    private val oval = RectF()

    private var shown = 0.0
    private var animator: ValueAnimator? = null
    var phase: String = ""
        set(v) { field = v; invalidate() }

    /** 設定目前速度（平滑動畫）。 */
    fun setValue(mbps: Double) {
        val target = if (mbps.isNaN() || mbps < 0) 0.0 else mbps
        animator?.cancel()
        animator = ValueAnimator.ofFloat(shown.toFloat(), target.toFloat()).apply {
            duration = 180
            addUpdateListener { shown = (it.animatedValue as Float).toDouble(); invalidate() }
            start()
        }
    }

    /** 設定弧色（下載綠、上傳紫）。 */
    fun setAccent(color: Int) {
        arcPaint.color = color
        phasePaint.color = color
        invalidate()
    }

    private fun fraction(v: Double): Float =
        (log10(1 + v.coerceIn(0.0, MAX)) / log10(1 + MAX)).toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val size = when {
            wMode == MeasureSpec.UNSPECIFIED && hMode == MeasureSpec.UNSPECIFIED -> (240 * density).toInt()
            wMode == MeasureSpec.UNSPECIFIED -> h
            hMode == MeasureSpec.UNSPECIFIED -> w
            else -> min(w, h)
        }
        setMeasuredDimension(
            if (wMode == MeasureSpec.EXACTLY) w else size,
            if (hMode == MeasureSpec.EXACTLY) h else size,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
        if (size <= 0) return
        val cx = paddingLeft + (width - paddingLeft - paddingRight) / 2f
        val cy = paddingTop + (height - paddingTop - paddingBottom) / 2f + size * 0.06f
        val stroke = size * 0.07f
        val radius = size / 2f - stroke
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, START_ANGLE, SWEEP, false, trackPaint)
        val f = fraction(shown)
        if (f > 0.002f) canvas.drawArc(oval, START_ANGLE, SWEEP * f, false, arcPaint)

        // 刻度文字（在弧內側）
        tickPaint.textSize = size * 0.05f
        val labelR = radius - stroke * 1.4f
        for (t in TICKS) {
            val a = Math.toRadians((START_ANGLE + SWEEP * fraction(t)).toDouble())
            val x = cx + labelR * cos(a).toFloat()
            val y = cy + labelR * sin(a).toFloat() + tickPaint.textSize / 3
            canvas.drawText(if (t >= 1000) "1G" else t.toInt().toString(), x, y, tickPaint)
        }

        valuePaint.textSize = size * 0.2f
        canvas.drawText(com.johnliang119.speedtest.Format.mbps(shown), cx, cy + valuePaint.textSize * 0.3f, valuePaint)
        unitPaint.textSize = size * 0.065f
        canvas.drawText("Mbps", cx, cy + valuePaint.textSize * 0.3f + unitPaint.textSize * 1.5f, unitPaint)
        phasePaint.textSize = size * 0.07f
        canvas.drawText(phase, cx, cy + radius * 0.78f, phasePaint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
