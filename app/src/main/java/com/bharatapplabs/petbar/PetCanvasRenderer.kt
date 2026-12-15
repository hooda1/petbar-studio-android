package com.bharatapplabs.petbar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.sin

object PetCanvasRenderer {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#222A36")
    }
    private val fxTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val bubbleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#EE161B26")
    }
    private val bubbleBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#00FFA3")
    }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    fun moodFor(level: Int, charging: Boolean, override: String = ""): String {
        if (override.isNotEmpty()) return override
        return when {
            charging -> "CHARGING"
            level >= 80 -> "FULL"
            level >= 40 -> "HAPPY"
            level >= 15 -> "TIRED"
            else -> "PANIC"
        }
    }

    fun drawMascot(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        pet: PetStyle,
        mood: String,
        phase: Float,
        showFx: Boolean = true,
        loveProgress: Float = 0f,
        speech: String? = null
    ) {
        val bounceAmp = when (mood) {
            "CHARGING" -> size * 0.060f
            "TIRED" -> size * 0.020f
            else -> size * 0.042f
        }
        val speedMul = when (mood) {
            "CHARGING" -> 1.45f
            "TIRED" -> 0.55f
            else -> 1.0f
        }
        val loveHop = if (loveProgress > 0f) -abs(sin((loveProgress * Math.PI * 2.0))) .toFloat() * size * 0.12f else 0f
        val bounce = sin((phase * speedMul).toDouble()).toFloat() * bounceAmp + loveHop
        val shake = if (mood == "PANIC" || mood == "CRITICAL") sin((phase * 5.2f).toDouble()).toFloat() * (size * 0.04f) else 0f
        val r = size * 0.34f
        strokePaint.strokeWidth = maxOf(2.4f, size * 0.046f)

        canvas.save()
        canvas.translate(cx + shake, cy + bounce)

        // Mood Aura Halo (unmistakable visual cue!)
        if (showFx && mood == "CHARGING") {
            val pulse = 0.72f + 0.28f * sin((phase * 2.2f).toDouble()).toFloat()
            fillPaint.color = Color.parseColor("#00FFA3")
            fillPaint.alpha = (85 * pulse).toInt()
            canvas.drawCircle(0f, 0f, r * 1.24f, fillPaint)
            fillPaint.alpha = 255
        } else if (showFx && (mood == "PANIC" || mood == "CRITICAL")) {
            val pulse = 0.6f + 0.4f * abs(sin((phase * 3.0f).toDouble()).toFloat())
            fillPaint.color = Color.parseColor("#FF5252")
            fillPaint.alpha = (95 * pulse).toInt()
            canvas.drawCircle(0f, 0f, r * 1.22f, fillPaint)
            fillPaint.alpha = 255
        }

        // Ears / Head Features by Species
        fillPaint.color = pet.accent
        when (pet.species) {
            "CAT", "FOX", "SHIBA" -> {
                for (d in listOf(-1f, 1f)) {
                    val p = Path().apply {
                        moveTo(d * r * 0.80f, -r * 0.24f)
                        lineTo(d * r * 0.64f, -r * 1.20f)
                        lineTo(d * r * 0.12f, -r * 0.68f)
                        close()
                    }
                    canvas.drawPath(p, fillPaint)
                    canvas.drawPath(p, strokePaint)
                }
            }
            "BEAR", "PANDA" -> {
                for (d in listOf(-0.66f, 0.66f)) {
                    canvas.drawCircle(d * r, -r * 0.68f, r * 0.31f, fillPaint)
                    canvas.drawCircle(d * r, -r * 0.68f, r * 0.31f, strokePaint)
                }
            }
            "FROG" -> {
                fillPaint.color = pet.primary
                for (d in listOf(-0.56f, 0.56f)) {
                    canvas.drawCircle(d * r, -r * 0.72f, r * 0.28f, fillPaint)
                    canvas.drawCircle(d * r, -r * 0.72f, r * 0.28f, strokePaint)
                }
            }
            "DUCK" -> {
                val tuft = Path().apply {
                    moveTo(-r * 0.12f, -r * 0.86f)
                    quadTo(0f, -r * 1.28f, r * 0.16f, -r * 0.86f)
                }
                canvas.drawPath(tuft, strokePaint)
            }
        }

        // Body
        fillPaint.color = pet.primary
        val bodyRect = RectF(-r, -r * 0.86f, r, r * 0.94f)
        canvas.drawRoundRect(bodyRect, r * 0.84f, r * 0.84f, fillPaint)
        canvas.drawRoundRect(bodyRect, r * 0.84f, r * 0.84f, strokePaint)

        // Panda eye patches
        if (pet.species == "PANDA") {
            fillPaint.color = pet.accent
            canvas.drawOval(RectF(-r * 0.56f, -r * 0.24f, -r * 0.12f, r * 0.16f), fillPaint)
            canvas.drawOval(RectF(r * 0.12f, -r * 0.24f, r * 0.56f, r * 0.16f), fillPaint)
        }

        // Cheeks (extra rosy when petted or charging!)
        fillPaint.color = if (loveProgress > 0f) Color.parseColor("#FF5C8A") else pet.cheek
        fillPaint.alpha = if (loveProgress > 0f) 225 else 175
        canvas.drawCircle(-r * 0.48f, r * 0.20f, r * 0.15f, fillPaint)
        canvas.drawCircle(r * 0.48f, r * 0.20f, r * 0.15f, fillPaint)
        fillPaint.alpha = 255

        // Eyes & Mouth
        val eyeY = -r * 0.04f
        val eyeOff = r * 0.33f
        val eyeR = r * 0.12f
        val eyeDark = if (pet.species == "PANDA") Color.WHITE else Color.parseColor("#222A36")

        when {
            loveProgress > 0f || mood == "CHARGING" || mood == "FULL" -> {
                // Big joyful ^ ^ arcs
                val prevColor = strokePaint.color
                strokePaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawArc(RectF(ex - eyeR, eyeY - eyeR, ex + eyeR, eyeY + eyeR), 190f, 160f, false, strokePaint)
                }
                strokePaint.color = prevColor
                // Beaming open happy mouth
                fillPaint.color = Color.parseColor("#FF6B81")
                val mouthRect = RectF(-r * 0.18f, r * 0.06f, r * 0.18f, r * 0.34f)
                canvas.drawArc(mouthRect, 0f, 180f, true, fillPaint)
                canvas.drawArc(mouthRect, 0f, 180f, true, strokePaint)
            }
            mood == "HAPPY" -> {
                fillPaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawCircle(ex, eyeY, eyeR, fillPaint)
                    fillPaint.color = Color.WHITE
                    canvas.drawCircle(ex - eyeR * 0.32f, eyeY - eyeR * 0.32f, eyeR * 0.36f, fillPaint)
                    fillPaint.color = eyeDark
                }
                // Cute w-smile
                canvas.drawArc(RectF(-r * 0.16f, r * 0.08f, 0f, r * 0.26f), 0f, 180f, false, strokePaint)
                canvas.drawArc(RectF(0f, r * 0.08f, r * 0.16f, r * 0.26f), 0f, 180f, false, strokePaint)
            }
            mood == "TIRED" -> {
                // Heavy droopy half-closed sleepy eyes + yawn
                val prevColor = strokePaint.color
                strokePaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawArc(RectF(ex - eyeR, eyeY - eyeR * 0.5f, ex + eyeR, eyeY + eyeR * 0.7f), 10f, 160f, false, strokePaint)
                }
                strokePaint.color = prevColor
                fillPaint.color = Color.parseColor("#FF9EAA")
                canvas.drawOval(RectF(-r * 0.11f, r * 0.14f, r * 0.11f, r * 0.36f), fillPaint)
                canvas.drawOval(RectF(-r * 0.11f, r * 0.14f, r * 0.11f, r * 0.36f), strokePaint)
            }
            else -> {
                // PANIC / CRITICAL: dizzy X X eyes + wide open panic mouth + blue sweat drop
                val prevColor = strokePaint.color
                strokePaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawLine(ex - eyeR, eyeY - eyeR, ex + eyeR, eyeY + eyeR, strokePaint)
                    canvas.drawLine(ex + eyeR, eyeY - eyeR, ex - eyeR, eyeY + eyeR, strokePaint)
                }
                strokePaint.color = prevColor
                fillPaint.color = Color.parseColor("#E63946")
                canvas.drawOval(RectF(-r * 0.18f, r * 0.12f, r * 0.18f, r * 0.42f), fillPaint)
                canvas.drawOval(RectF(-r * 0.18f, r * 0.12f, r * 0.18f, r * 0.42f), strokePaint)
                // Animated blue sweat drop
                val dropY = -r * 0.45f + ((phase * 6f) % (r * 0.35f))
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(r * 0.78f, dropY, r * 0.15f, fillPaint)
            }
        }

        // Duck beak accent
        if (pet.species == "DUCK") {
            fillPaint.color = Color.parseColor("#FF9F1C")
            canvas.drawOval(RectF(-r * 0.20f, r * 0.04f, r * 0.20f, r * 0.26f), fillPaint)
        }

        // Floating Mood FX Badges (clearly visible at any size!)
        if (showFx) {
            when {
                loveProgress > 0f -> {
                    val rise = (1f - loveProgress) * r * 0.9f
                    fxTextPaint.textSize = r * 0.56f
                    fxTextPaint.color = Color.parseColor("#FF4D88")
                    fxTextPaint.alpha = (255 * loveProgress.coerceIn(0f, 1f)).toInt()
                    canvas.drawText("♥", -r * 0.55f, -r * 0.85f - rise, fxTextPaint)
                    canvas.drawText("♥", r * 0.58f, -r * 0.60f - rise * 1.15f, fxTextPaint)
                    fxTextPaint.alpha = 255
                }
                mood == "CHARGING" -> {
                    val bob = sin((phase * 2.6f).toDouble()).toFloat() * r * 0.12f
                    val bx = r * 0.82f
                    val by = -r * 0.68f + bob
                    fillPaint.color = Color.parseColor("#181E2C")
                    canvas.drawCircle(bx, by, r * 0.34f, fillPaint)
                    fxTextPaint.textSize = r * 0.48f
                    fxTextPaint.color = Color.parseColor("#FFE047")
                    canvas.drawText("⚡", bx, by + r * 0.17f, fxTextPaint)
                }
                mood == "FULL" -> {
                    val tw = 0.5f + 0.5f * sin((phase * 2.4f).toDouble()).toFloat()
                    fxTextPaint.textSize = r * 0.42f
                    fxTextPaint.color = Color.parseColor("#FFD166")
                    fxTextPaint.alpha = (120 + 135 * tw).toInt()
                    canvas.drawText("✦", r * 0.86f, -r * 0.62f, fxTextPaint)
                    fxTextPaint.alpha = 255
                }
                mood == "TIRED" -> {
                    val drift = ((phase * 0.35f) % 1.0f)
                    fxTextPaint.color = Color.parseColor("#60A5FA")
                    fxTextPaint.textSize = r * 0.36f
                    fxTextPaint.alpha = ((1f - drift) * 230).toInt().coerceIn(40, 230)
                    canvas.drawText("z", r * 0.72f + drift * r * 0.22f, -r * 0.55f - drift * r * 0.45f, fxTextPaint)
                    fxTextPaint.textSize = r * 0.48f
                    canvas.drawText("Z", r * 0.94f + drift * r * 0.16f, -r * 0.85f - drift * r * 0.35f, fxTextPaint)
                    fxTextPaint.alpha = 255
                }
                mood == "PANIC" || mood == "CRITICAL" -> {
                    fxTextPaint.textSize = r * 0.46f
                    fxTextPaint.color = Color.parseColor("#FF4D4F")
                    canvas.drawText("!", -r * 0.86f, -r * 0.60f, fxTextPaint)
                }
            }
        }

        // Optional Speech Bubble above pet
        if (!speech.isNullOrEmpty() && size >= 54f) {
            bubbleTextPaint.textSize = maxOf(20f, size * 0.145f)
            val tw = bubbleTextPaint.measureText(speech)
            val padX = size * 0.12f
            val bh = bubbleTextPaint.textSize * 1.75f
            val bw = tw + padX * 2f
            val by = -r * 1.48f - bh * 0.5f
            val brect = RectF(-bw / 2f, by - bh / 2f, bw / 2f, by + bh / 2f)
            bubbleBorderPaint.strokeWidth = maxOf(2f, size * 0.022f)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBgPaint)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBorderPaint)
            canvas.drawText(speech, 0f, by + bubbleTextPaint.textSize * 0.36f, bubbleTextPaint)
        }

        canvas.restore()
    }
}
