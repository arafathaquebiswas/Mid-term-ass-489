package com.cse489.smartlandmarks.ui.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import kotlin.math.cos
import kotlin.math.sin

/** Draws teardrop map pins in any colour (cached per colour). */
object MarkerIcons {

    private val cache = HashMap<Int, Bitmap>()

    fun drawable(resources: Resources, color: Int): BitmapDrawable =
        cache.getOrPut(color) { draw(resources.displayMetrics.density, color) }.toDrawable(resources)

    private fun draw(density: Float, color: Int): Bitmap {
        val width = (32 * density).toInt()
        val height = (44 * density).toInt()
        val stroke = 2f * density
        val radius = width / 2f - stroke
        val cx = width / 2f
        val cy = radius + stroke
        val start = Math.toRadians(135.0)

        val pin = Path().apply {
            moveTo(cx, height - stroke)
            lineTo((cx + radius * cos(start)).toFloat(), (cy + radius * sin(start)).toFloat())
            arcTo(RectF(cx - radius, cy - radius, cx + radius, cy + radius), 135f, 270f)
            close()
        }
        val bitmap = createBitmap(width, height)
        Canvas(bitmap).apply {
            drawPath(pin, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color })
            drawPath(
                pin,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeJoin = Paint.Join.ROUND
                    this.color = Color.WHITE
                },
            )
            drawCircle(cx, cy, radius * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE })
        }
        return bitmap
    }
}
