package com.glmquota.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/** 配置页顶部的圆环仪表：显示主窗口剩余百分比并做出现动画。 */
class QuotaGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val stroke = 12f * density
    private var target = 0
    private var anim = 0f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.app_border)
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.app_accent)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 28f * density
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        color = context.getColor(R.color.app_text)
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * density
        color = context.getColor(R.color.app_muted)
    }

    fun setPercent(value: Int) {
        val next = value.coerceIn(0, 100)
        target = next
        context.let {
            ValueAnimator.ofFloat(anim, next.toFloat()).apply {
                duration = 650
                addUpdateListener {
                    anim = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            val colors = intArrayOf(
                context.getColor(R.color.app_accent),
                context.getColor(R.color.app_hero_end),
                context.getColor(R.color.app_accent),
            )
            progressPaint.shader = SweepGradient(w / 2f, h / 2f, colors, null)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = stroke / 2f + 2f
        val rect = RectF(inset, inset, w - inset, h - inset)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        canvas.drawArc(rect, -90f, 360f * anim / 100f, false, progressPaint)
        canvas.drawText("$target%", w / 2f, h / 2f + textPaint.textSize * 0.30f, textPaint)
        canvas.drawText("主窗口剩余", w / 2f, h / 2f + textPaint.textSize * 0.62f, captionPaint)
    }
}
