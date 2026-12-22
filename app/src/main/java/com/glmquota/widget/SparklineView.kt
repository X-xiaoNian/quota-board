package com.glmquota.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * 迷你趋势线（7 日余额 sparkline）：平滑折线 + 渐隐面积 + 末点圆点。
 * 设计约束（ROADMAP §6）：只服务「数据形状」本身，不加坐标轴、不加网格；
 * 单点/空数据直接不画（视觉留白优于假曲线）。
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val linePath = Path()
    private val fillPath = Path()
    private var values: List<Double> = emptyList()

    /** 传入余额序列（时间升序）；<2 个点不绘制。 */
    fun setData(values: List<Double>) {
        this.values = values
        invalidate()
    }

    /** 线与末点用主色，面积用主色 10% 透明度。 */
    fun setTint(color: Int) {
        linePaint.color = color
        dotPaint.color = color
        fillPaint.color = color
        fillPaint.alpha = 26
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = values.size
        if (n < 2) return
        val padTop = paddingTop + (3f * density).toInt()
        val padBottom = paddingBottom + (3f * density).toInt()
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - padTop - padBottom).toFloat()
        if (w <= 0f || h <= 0f) return

        var min = Double.MAX_VALUE
        var max = -Double.MAX_VALUE
        for (v in values) {
            if (v < min) min = v
            if (v > max) max = v
        }
        val span = max - min
        val flat = span < 1e-9

        val stepX = w / (n - 1)
        fun yOf(v: Double): Float =
            if (flat) padTop + h / 2f
            else padTop + (h * (1.0 - (v - min) / span)).toFloat()

        linePath.reset()
        var px = paddingLeft.toFloat()
        var py = yOf(values[0])
        linePath.moveTo(px, py)
        for (i in 1 until n) {
            val cx = paddingLeft + stepX * i
            val cy = yOf(values[i])
            val midX = (px + cx) / 2f
            linePath.quadTo(midX, py, midX, (py + cy) / 2f)
            linePath.quadTo(midX, cy, cx, cy)
            px = cx
            py = cy
        }

        fillPath.set(linePath)
        fillPath.lineTo(px, padTop + h)
        fillPath.lineTo(paddingLeft.toFloat(), padTop + h)
        fillPath.close()
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
        canvas.drawCircle(px, py, 2.5f * density, dotPaint)
    }

    /** 布局最小高度建议（dp）。 */
    fun minSparkHeightDp(): Int = max(24, (24 * density).toInt())
}
