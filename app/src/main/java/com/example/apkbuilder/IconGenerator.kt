package com.example.apkbuilder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import java.io.ByteArrayOutputStream

data class IconPreset(
    val id: Int,
    val label: String,
    val startColor: Int,
    val endColor: Int,
    val accentColor: Int
)

object IconGenerator {

    val PRESETS = listOf(
        IconPreset(0, "Cobalt", 0xFF1D4ED8.toInt(), 0xFF0EA5E9.toInt(), 0xFFFFFFFF.toInt()),
        IconPreset(1, "Emerald", 0xFF047857.toInt(), 0xFF10B981.toInt(), 0xFFFFFFFF.toInt()),
        IconPreset(2, "Amber", 0xFFB45309.toInt(), 0xFFF59E0B.toInt(), 0xFFFFFFFF.toInt()),
        IconPreset(3, "Crimson", 0xFFBE123C.toInt(), 0xFFF43F5E.toInt(), 0xFFFFFFFF.toInt()),
        IconPreset(4, "Obsidian", 0xFF0F172A.toInt(), 0xFF334155.toInt(), 0xFF38BDF8.toInt())
    )

    fun decodeAndNormalizeUri(context: Context, uri: Uri): ByteArray {
        val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IllegalArgumentException("Could not decode the selected icon image.")

        val size = 192
        val scaled = Bitmap.createScaledBitmap(rawBitmap, size, size, true)
        if (scaled !== rawBitmap) rawBitmap.recycle()

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        scaled.recycle()
        return out.toByteArray()
    }

    fun generatePresetIconPng(appName: String, presetIndex: Int): ByteArray {
        val preset = PRESETS.getOrElse(presetIndex) { PRESETS.first() }
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                preset.startColor, preset.endColor,
                Shader.TileMode.CLAMP
            )
        }
        val rect = RectF(8f, 8f, (size - 8).toFloat(), (size - 8).toFloat())
        canvas.drawRoundRect(rect, 44f, 44f, bgPaint)

        // Subtle inner highlight ring
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(60, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(14f, 14f, (size - 14).toFloat(), (size - 14).toFloat()), 38f, 38f, ringPaint)

        // Monogram letter from appName
        val letter = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = preset.accentColor
            textSize = 94f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fontMetrics = textPaint.fontMetrics
        val baseline = size / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(letter, size / 2f, baseline, textPaint)

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }
}
