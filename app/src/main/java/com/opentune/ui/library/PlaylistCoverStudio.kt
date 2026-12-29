package com.opentune.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

/**
 * Generates custom gradient + monogram playlist covers stored locally (Roadmap D4).
 */
object PlaylistCoverStudio {
    enum class Preset(val label: String, val startColor: Int, val endColor: Int, val accent: Int) {
        VELVET_ARC("Velvet Arc", 0xFF3E0A14.toInt(), 0xFF14070A.toInt(), 0xFFE5B869.toInt()),
        NOIR_GOLD("Noir Gold", 0xFF16161A.toInt(), 0xFF0A0A0C.toInt(), 0xFFF2C97D.toInt()),
        EMERALD_MIST("Emerald Mist", 0xFF0D2E26.toInt(), 0xFF081412.toInt(), 0xFF7CE8C1.toInt()),
        INDIGO_DUSK("Indigo Dusk", 0xFF1C1742.toInt(), 0xFF0B091D.toInt(), 0xFFA6A1FF.toInt()),
    }

    fun renderAndSave(context: Context, playlistId: String, title: String, preset: Preset): String {
        val size = 640
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(preset.startColor, preset.endColor),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = preset.accent
            alpha = 110
        }
        c.drawCircle(size * 0.5f, size * 0.44f, size * 0.24f, ring)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = preset.accent
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.16f
        }
        c.drawText(title.take(18), size * 0.5f, size * 0.78f, titlePaint)
        c.drawText("ARHYM STUDIO", size * 0.5f, size * 0.86f, tagPaint)

        val dir = File(context.filesDir, "playlist-covers").apply { mkdirs() }
        val file = File(dir, "${playlistId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        return file.toURI().toString()
    }
}
