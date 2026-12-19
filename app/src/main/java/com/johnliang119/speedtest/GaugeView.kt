package com.johnliang119.speedtest

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 自繪速度儀表：240° 弧形刻度（非線性 0～1000 Mbps），中央顯示即時數值與目前階段。
 */
class GaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** 刻度點，等距分布在弧上，中間以線性內插。預設為網速（Mbps），充電測試改為瓦數。 */
    var ticks = doubleArrayOf(0.0, 1.0, 5.0, 10.0, 25.0, 50.0, 100.0, 250.0, 500.0, 1000.0)
        set(v) { field = v; invalidate() }
    private val startAngle = 150f
    private val sweepAngle = 240f

    private var shown = 0.0
    private var animator: ValueAnimator? = null

    /** 中央大字（通常是速度數值，延遲階段顯示毫秒）。 */
    var valueText: String = "—"
        set(v) { field = v; invalidate() }
    var unitText: String = "Mbps"
        set(v) { field = v; invalidate() }
    var phaseText: String = "準備就緒"
        set(v) { field = v; invalidate() }
    var accentColor: Int = Color.parseColor("#26C6DA")
        set(v) { field = v; arcPaint.color = v; invalidate() }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#33FFFFFF")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = accentColor
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0BEC5")
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0BEC5")
        textAlign = Paint.Align.CENTER
    }
    private val phasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        textAlign = Paint.Align.CENTER
    }
    private val oval = RectF()

    /** 設定指針位置（Mbps），以短動畫平滑移動。 */
    fun setSpeed(mbps: Double, animate: Boolean = true) {
        animator?.cancel()
        if (!animate) {
            shown = mbps
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(shown.toFloat(), mbps.toFloat()).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener { shown = (it.animatedValue as Float).toDouble(); invalidate() }
            start()
        }
    }

    /** Mbps → 0..1 的弧上位置。 */
    private fun fraction(mbps: Double): Float {
        if (mbps <= 0) return 0f
        val seg = ticks.size - 1
        for (i in 0 until seg) {
            if (mbps <= ticks[i + 1]) {
                val f = (mbps - ticks[i]) / (ticks[i + 1] - ticks[i])
                return ((i + f) / seg).toFloat()
            }
        }
        return 1f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // 盡量維持正方形
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val size = if (hMode == MeasureSpec.UNSPECIFIED) w else min(w, h)
        setMeasuredDimension(
            resolveSize(size, widthMeasureSpec),
            resolveSize(size, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0) return
        val cx = width / 2f
        val cy = height / 2f + size * 0.04f
        val stroke = size * 0.06f
        val radius = size / 2f - stroke * 1.6f
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        canvas.drawArc(oval, startAngle, sweepAngle, false, trackPaint)
        val f = fraction(shown)
        if (f > 0f) canvas.drawArc(oval, startAngle, sweepAngle * f, false, arcPaint)

        // 刻度文字
        tickPaint.textSize = size * 0.045f
        val labelR = radius - stroke * 1.5f
        for ((i, t) in ticks.withIndex()) {
            val a = Math.toRadians((startAngle + sweepAngle * i / (ticks.size - 1)).toDouble())
            val x = cx + (labelR * cos(a)).toFloat()
            val y = cy + (labelR * sin(a)).toFloat() + tickPaint.textSize / 3f
            canvas.drawText(if (t >= 1000) "1G" else t.toInt().toString(), x, y, tickPaint)
        }

        valuePaint.textSize = size * 0.17f
        canvas.drawText(valueText, cx, cy + valuePaint.textSize * 0.2f, valuePaint)
        unitPaint.textSize = size * 0.06f
        canvas.drawText(unitText, cx, cy + valuePaint.textSize * 0.2f + unitPaint.textSize * 1.5f, unitPaint)
        phasePaint.textSize = size * 0.065f
        canvas.drawText(phaseText, cx, cy + radius * 0.78f, phasePaint)
    }
}
