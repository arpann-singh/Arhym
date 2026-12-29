package com.opentune.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.opentune.data.history.History
import com.opentune.data.history.Wrapped
import java.io.File
import java.io.FileOutputStream

/**
 * Generates and shares a 1080x1350 Arhym Velvet Arc Listening Digest card (Roadmap B3).
 */
object DigestCard {
    fun share(context: Context, periodLabel: String = "Weekly Digest") {
        val summary = Wrapped.summarize(
            records = History.records.value,
            sinceMs = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000,
        )
        val bmp = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 1080f, 1350f,
                intArrayOf(0xFF1A070B.toInt(), 0xFF3E0A14.toInt(), 0xFF0E090B.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 1080f, 1350f, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0x55E5B869
        }
        c.drawRoundRect(RectF(36f, 36f, 1044f, 1314f), 44f, 44f, borderPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE5B869.toInt()
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        c.drawText("ARHYM  •  ${periodLabel.uppercase()}", 90f, 130f, brandPaint)

        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 86f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("${summary.minutes} min", 90f, 270f, heroPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xBBFFFFFF.toInt()
            textSize = 34f
        }
        c.drawText("${summary.plays} plays  •  ${summary.songs} tracks  •  ${summary.artists} artists", 90f, 330f, subPaint)

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE5B869.toInt()
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            textSize = 28f
        }

        c.drawText("TOP SONGS", 90f, 450f, sectionPaint)
        summary.topSongs.take(5).forEachIndexed { idx, entry ->
            val y = 520f + idx * 104f
            c.drawText("${idx + 1}. ${entry.title.take(30)}", 90f, y, rowPaint)
            c.drawText("${entry.subtitle.take(36)} • ${entry.plays} plays", 136f, y + 36f, rowSubPaint)
        }

        c.drawText("TOP ARTISTS", 90f, 1060f, sectionPaint)
        val artistsLine = summary.topArtists.take(3).joinToString("  •  ") { it.title }
        c.drawText(artistsLine.ifBlank { "Keep listening to build your digest" }.take(46), 90f, 1120f, rowPaint.apply { textSize = 32f })

        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x88FFFFFF.toInt()
            textSize = 26f
        }
        c.drawText("Your Sound, Your Rhythm", 90f, 1255f, footPaint)

        val file = File(context.cacheDir, "arhym-digest.png")
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share Listening Digest").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
