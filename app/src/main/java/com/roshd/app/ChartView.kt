package com.roshd.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.max

class ChartView(
    context: Context,
    private val values: List<Int>,
    private val type: String,
    private val primary: Int,
    private val muted: Int,
    private val textColor: Int
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        if (values.isEmpty() || w <= 0f || h <= 0f) return

        if (type == "pie") {
            drawPie(canvas, w, h)
            return
        }

        val left = 42f
        val right = w - 12f
        val top = 14f
        val bottom = h - 34f

        val maxValue = max(1, values.maxOrNull() ?: 1)

        paint.color = muted
        paint.strokeWidth = 1f

        for (i in 0..4) {
            val y = top + (bottom - top) * i / 4f
            canvas.drawLine(left, y, right, y, paint)
        }

        if (type == "bar") {
            val slot = (right - left) / values.size
            val barW = (slot * .62f).coerceAtLeast(2f)

            values.forEachIndexed { i, value ->
                val bh = (bottom - top) *
                    value.coerceAtLeast(0) / maxValue.toFloat()

                val x = left + slot * i + (slot - barW) / 2f

                paint.color = primary

                canvas.drawRoundRect(
                    RectF(x, bottom - bh, x + barW, bottom),
                    barW / 2f,
                    barW / 2f,
                    paint
                )
            }

        } else {
            val points = values.mapIndexed { i, value ->
                val x = if (values.size == 1) {
                    (left + right) / 2f
                } else {
                    left + (right - left) * i / (values.size - 1)
                }

                val y = bottom -
                    (bottom - top) *
                    value.coerceAtLeast(0) / maxValue.toFloat()

                x to y
            }

            if (type == "line") {
                paint.color = primary
                paint.strokeWidth = 4f
                paint.style = Paint.Style.STROKE

                for (i in 0 until points.size - 1) {
                    canvas.drawLine(
                        points[i].first,
                        points[i].second,
                        points[i + 1].first,
                        points[i + 1].second,
                        paint
                    )
                }

                paint.style = Paint.Style.FILL
            }

            points.forEach { point ->
                paint.color = primary
                canvas.drawCircle(
                    point.first,
                    point.second,
                    5f,
                    paint
                )
            }
        }

        paint.color = textColor
        paint.textSize = 10f
        paint.textAlign = Paint.Align.CENTER

        val count = values.size

        values.indices.forEach { i ->
            if (count <= 7 || i % 5 == 0 || i == count - 1) {
                val x = left +
                    (right - left) * (i + .5f) / count

                canvas.drawText(
                    (i + 1).toString(),
                    x,
                    h - 10f,
                    paint
                )
            }
        }
    }

    private fun drawPie(
        canvas: Canvas,
        w: Float,
        h: Float
    ) {
        val total = values.sumOf {
            it.coerceAtLeast(0)
        }.coerceAtLeast(1)

        val size = minOf(w, h - 12f) * .70f

        val rect = RectF(
            (w - size) / 2f,
            (h - size) / 2f,
            (w + size) / 2f,
            (h + size) / 2f
        )

        val colors = intArrayOf(
            primary,
            0xFF31A98B.toInt(),
            0xFFE2A64D.toInt(),
            0xFF8A78C7.toInt(),
            0xFF5C91C9.toInt()
        )

        var start = -90f

        values.forEachIndexed { i, value ->
            val sweep = 360f *
                value.coerceAtLeast(0) / total

            paint.color = colors[i % colors.size]
            paint.style = Paint.Style.FILL

            canvas.drawArc(
                rect,
                start,
                sweep,
                true,
                paint
            )

            start += sweep
        }

        paint.color = textColor
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12f

        canvas.drawText(
            "${values.sum()}",
            w / 2f,
            h - 4f,
            paint
        )
    }
}
