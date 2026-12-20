package com.hero.ledger

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * رسم أعمدة بسيط لأيام الشهر: عمود لكل يوم بارتفاع إجماليه،
 * بيتحرك طالع عند الفتح. الأيام الفاضية نقطة صغيرة على الخط.
 */
class MonthChartView(context: Context) : View(context) {

    private var dailyTotals: List<Long> = emptyList()
    private var progress: Float = 0f
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private var animator: ValueAnimator? = null

    fun setData(totals: List<Long>) {
        dailyTotals = totals
        contentDescription = "رسم أعمدة مصاريف أيام الشهر"
        animator?.cancel()
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (dailyTotals.isEmpty()) return
        val p = Ui.p
        val maxValue = dailyTotals.maxOrNull() ?: 0L
        val labelHeight = Ui.dp(context, 22).toFloat()
        val topPad = Ui.dp(context, 10).toFloat()
        val chartHeight = height - labelHeight - topPad
        val baseline = topPad + chartHeight
        val slot = width.toFloat() / dailyTotals.size
        val barWidth = (slot * 0.62f).coerceAtLeast(Ui.dp(context, 3).toFloat())
        val radius = barWidth / 2f

        axisPaint.color = p.outlineVariant
        axisPaint.strokeWidth = Ui.dp(context, 1).toFloat()
        canvas.drawLine(0f, baseline, width.toFloat(), baseline, axisPaint)

        labelPaint.color = p.onSurfaceVariant
        labelPaint.textSize = Ui.dp(context, 11).toFloat()

        // RTL: اليوم ١ على اليمين وآخر يوم على الشمال
        dailyTotals.forEachIndexed { index, total ->
            val centerX = width - slot * index - slot / 2f
            val fraction = if (maxValue > 0) total.toFloat() / maxValue else 0f
            val barHeight = (chartHeight * fraction * progress)
                .coerceAtLeast(if (total > 0) Ui.dp(context, 4).toFloat() else 0f)
            if (total > 0) {
                barPaint.color = if (total == maxValue) p.primary else p.emeraldEnd
                val rect = RectF(
                    centerX - barWidth / 2f, baseline - barHeight,
                    centerX + barWidth / 2f, baseline
                )
                canvas.drawRoundRect(rect, radius, radius, barPaint)
            } else {
                barPaint.color = p.outlineVariant
                canvas.drawCircle(
                    centerX, baseline - Ui.dp(context, 3).toFloat(),
                    Ui.dp(context, 2).toFloat(), barPaint
                )
            }
            // أرقام أيام مختارة عشان ما تزحمش: ١، ٥، ١٠، ١٥، ٢٠، ٢٥، آخر يوم
            val day = index + 1
            if (day == 1 || day % 5 == 0 || day == dailyTotals.size) {
                canvas.drawText(
                    day.toString(), centerX,
                    baseline + labelHeight - Ui.dp(context, 4), labelPaint
                )
            }
        }
    }
}
