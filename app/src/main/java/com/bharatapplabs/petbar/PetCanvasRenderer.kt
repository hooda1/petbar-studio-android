package com.bharatapplabs.petbar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.sin

object PetCanvasRenderer {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#2D3436")
    }

    fun moodFor(level: Int, charging: Boolean): String = when {
        charging -> "CHARGING"
        level >= 80 -> "FULL"
        level >= 40 -> "HAPPY"
        level >= 20 -> "TIRED"
        level >= 10 -> "PANIC"
        else -> "CRITICAL"
    }

    fun drawMascot(canvas: Canvas, cx: Float, cy: Float, size: Float, pet: PetStyle, mood: String, phase: Float) {
        val bounce = sin(phase.toDouble()).toFloat() * (size * 0.045f)
        val shake = if (mood == "PANIC" || mood == "CRITICAL") sin((phase * 4.5f).toDouble()).toFloat() * 2.5f else 0f
        val r = size * 0.34f
        strokePaint.strokeWidth = maxOf(2.5f, size * 0.045f)

        canvas.save()
        canvas.translate(cx + shake, cy + bounce)

        // Ears
        fillPaint.color = pet.accent
        if (pet.species == "CAT" || pet.species == "FOX" || pet.species == "SHIBA") {
            for (d in listOf(-1f, 1f)) {
                val p = Path().apply {
                    moveTo(d * r * 0.78f, -r * 0.28f)
                    lineTo(d * r * 0.62f, -r * 1.18f)
                    lineTo(d * r * 0.12f, -r * 0.68f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, strokePaint)
            }
        } else if (pet.species == "BEAR") {
            for (d in listOf(-0.64f, 0.64f)) {
                canvas.drawCircle(d * r, -r * 0.68f, r * 0.30f, fillPaint)
                canvas.drawCircle(d * r, -r * 0.68f, r * 0.30f, strokePaint)
            }
        }

        // Body
        fillPaint.color = pet.primary
        val bodyRect = RectF(-r, -r * 0.88f, r, r * 0.96f)
        canvas.drawRoundRect(bodyRect, r * 0.85f, r * 0.85f, fillPaint)
        canvas.drawRoundRect(bodyRect, r * 0.85f, r * 0.85f, strokePaint)

        // Cheeks
        fillPaint.color = pet.cheek
        fillPaint.alpha = 150
        canvas.drawCircle(-r * 0.46f, r * 0.18f, r * 0.14f, fillPaint)
        canvas.drawCircle(r * 0.46f, r * 0.18f, r * 0.14f, fillPaint)
        fillPaint.alpha = 255

        // Eyes & Mouth
        val eyeY = -r * 0.02f
        val eyeOff = r * 0.32f
        val eyeR = r * 0.10f
        fillPaint.color = Color.parseColor("#2D3436")

        when (mood) {
            "CHARGING", "FULL" -> {
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawArc(RectF(ex - eyeR, eyeY - eyeR, ex + eyeR, eyeY + eyeR), 180f, 180f, false, strokePaint)
                }
                canvas.drawArc(RectF(-r * 0.15f, r * 0.02f, r * 0.15f, r * 0.28f), 0f, 180f, false, strokePaint)
            }
            "HAPPY" -> {
                for (ex in listOf(-eyeOff, eyeOff)) canvas.drawCircle(ex, eyeY, eyeR, fillPaint)
                canvas.drawArc(RectF(-r * 0.12f, r * 0.04f, r * 0.12f, r * 0.26f), 0f, 180f, false, strokePaint)
            }
            "TIRED" -> {
                for (ex in listOf(-eyeOff, eyeOff)) canvas.drawLine(ex - eyeR, eyeY, ex + eyeR, eyeY, strokePaint)
                canvas.drawCircle(0f, r * 0.24f, r * 0.07f, strokePaint)
            }
            else -> {
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawLine(ex - eyeR, eyeY - eyeR, ex + eyeR, eyeY + eyeR, strokePaint)
                    canvas.drawLine(ex + eyeR, eyeY - eyeR, ex - eyeR, eyeY + eyeR, strokePaint)
                }
                fillPaint.color = Color.parseColor("#D63031")
                canvas.drawCircle(0f, r * 0.26f, r * 0.14f, fillPaint)
                // Blue sweat drop
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(r * 0.78f, -r * 0.35f, r * 0.14f, fillPaint)
            }
        }
        canvas.restore()
    }
}
