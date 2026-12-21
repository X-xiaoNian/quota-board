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
import kotlin.math.roundToInt

/**
 * 圆环仪表：主指标剩余百分比，带出现动画。
 * 外观两套：品牌渐变（默认，app_accent → app_hero_end）或单色状态色（setColors）。
 */
class QuotaGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private var stroke = 12f * density
    private var target = 0
    private var label = "剩余"
    private var value = 0f
    private var brand = true
    private var lastW = 0
    private var lastH = 0
    private var anim: ValueAnimator? = null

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

    fun setLabel(text: String) {
        label = text
        invalidate()
    }

    /** 调小尺寸用于列表卡片：描边 / 百分比字号 / 说明字号。 */
    fun setStyle(strokeDp: Float, textSp: Float, captionSp: Float) {
        stroke = strokeDp * density
        trackPaint.strokeWidth = stroke
        progressPaint.strokeWidth = stroke
        textPaint.textSize = textSp * density
        captionPaint.textSize = captionSp * density
        invalidate()
    }

    fun setColors(progress: Int, track: Int, text: Int, caption: Int) {
        brand = false
        progressPaint.shader = null
        progressPaint.color = context.getColor(progress)
        trackPaint.color = context.getColor(track)
        textPaint.color = context.getColor(text)
        captionPaint.color = context.getColor(caption)
        invalidate()
    }

    fun resetBrand() {
        brand = true
        trackPaint.color = context.getColor(R.color.app_border)
        textPaint.color = context.getColor(R.color.app_text)
        captionPaint.color = context.getColor(R.color.app_muted)
        applyShader(lastW, lastH)
        invalidate()
    }

    fun setPercent(value: Int) {
        target = value.coerceIn(0, 100)
        anim?.cancel()
        anim = ValueAnimator.ofFloat(this.value, target.toFloat()).apply {
            duration = 650
            addUpdateListener {
                this@QuotaGaugeView.value = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun applyShader(w: Int, h: Int) {
        if (w > 0 && h > 0 && brand) {
            val colors = intArrayOf(
                context.getColor(R.color.app_accent),
                context.getColor(R.color.app_hero_end),
                context.getColor(R.color.app_accent),
            )
            progressPaint.shader = SweepGradient(w / 2f, h / 2f, colors, null)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        lastW = w
        lastH = h
        applyShader(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = stroke / 2f + 2f
        val rect = RectF(inset, inset, w - inset, h - inset)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        canvas.drawArc(rect, -90f, 360f * value / 100f, false, progressPaint)
        canvas.drawText("${value.roundToInt()}%", w / 2f, h / 2f + textPaint.textSize * 0.30f, textPaint)
        canvas.drawText(label, w / 2f, h / 2f + textPaint.textSize * 0.62f, captionPaint)
    }
}
