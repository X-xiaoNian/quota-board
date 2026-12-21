package com.glmquota.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * 细进度条：圆角轨道 + 品牌渐变（默认）或单色填充，500ms 出现动画。
 * 高度由布局决定（建议 5–6dp），圆角取高度一半。
 */
class SlimBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var fraction = 0f
    private var brand = true
    private var anim: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ui_track)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ui_brand)
    }

    fun setFraction(f: Float) {
        val t = f.coerceIn(0f, 1f)
        anim?.cancel()
        anim = ValueAnimator.ofFloat(fraction, t).apply {
            duration = 500
            addUpdateListener {
                fraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setColor(res: Int) {
        brand = false
        fillPaint.shader = null
        fillPaint.color = context.getColor(res)
        invalidate()
    }

    fun resetBrand() {
        brand = true
        applyShader(width)
        invalidate()
    }

    private fun applyShader(w: Int) {
        if (w > 0 && brand) {
            fillPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                context.getColor(R.color.ui_brand),
                context.getColor(R.color.ui_brand_2),
                Shader.TileMode.CLAMP,
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyShader(w)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, trackPaint)
        if (fraction > 0f) {
            val fw = max(h, w * fraction)
            canvas.drawRoundRect(RectF(0f, 0f, fw, h), r, r, fillPaint)
        }
    }
}
