package com.bharatapplabs.petbar

import android.graphics.Bitmap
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
        color = Color.parseColor("#F0161B26")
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
            level >= 20 -> "TIRED"
            level >= 11 -> "LOW"
            else -> "PANIC"
        }
    }

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun drawIllustratedPet(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        bitmap: Bitmap,
        mood: String,
        phase: Float,
        showFx: Boolean = true,
        loveProgress: Float = 0f,
        speech: String? = null,
        hat: String = "NONE",
        spinDeg: Float = 0f,
        facingLeft: Boolean = false,
        evolutionStage: Int = 1,
        climbingEdge: Int = 0
    ) {
        val bounceAmp = when (mood) {
            "CHARGING" -> size * 0.055f
            "TIRED" -> size * 0.018f
            else -> size * 0.042f
        }
        val speedMul = when (mood) {
            "CHARGING" -> 1.45f
            "TIRED" -> 0.55f
            else -> 1.05f
        }
        val loveHop = if (loveProgress > 0f) -abs(sin(loveProgress * Math.PI * 2.0)).toFloat() * size * 0.14f else 0f
        val bounce = sin((phase * speedMul).toDouble()).toFloat() * bounceAmp + loveHop
        val shake = if (mood == "PANIC") sin((phase * 5.4f).toDouble()).toFloat() * (size * 0.045f) else 0f
        val squash = 1f + sin((phase * speedMul * 2f).toDouble()).toFloat() * 0.035f
        val r = size * 0.44f

        canvas.save()
        canvas.translate(cx + shake, cy + bounce)
        if (climbingEdge == -1) canvas.rotate(18f)
        else if (climbingEdge == 1) canvas.rotate(-18f)
        if (spinDeg != 0f) canvas.rotate(spinDeg)

        // Stage 3 Mythic Aura or Charging/Panic Aura
        if (showFx && evolutionStage >= 3) {
            val pulse = 0.72f + 0.28f * sin((phase * 1.8f).toDouble()).toFloat()
            fillPaint.color = Color.parseColor("#A855F7")
            fillPaint.alpha = (70 * pulse).toInt()
            canvas.drawCircle(0f, 0f, r * 1.18f, fillPaint)
            fillPaint.alpha = 255
        }
        if (showFx && mood == "CHARGING") {
            val pulse = 0.7f + 0.3f * sin((phase * 2.3f).toDouble()).toFloat()
            fillPaint.color = Color.parseColor("#00FFA3")
            fillPaint.alpha = (85 * pulse).toInt()
            canvas.drawCircle(0f, 0f, r * 1.16f, fillPaint)
            fillPaint.alpha = 255
        } else if (showFx && (mood == "PANIC" || mood == "LOW")) {
            val pulse = 0.6f + 0.4f * abs(sin((phase * 3.0f).toDouble()).toFloat())
            fillPaint.color = Color.parseColor("#FF5252")
            fillPaint.alpha = (90 * pulse).toInt()
            canvas.drawCircle(0f, 0f, r * 1.14f, fillPaint)
            fillPaint.alpha = 255
        }

        // Draw crisp full-body illustrated sprite with subtle squash/stretch + direction flip
        canvas.save()
        val dirScale = if (facingLeft) -1f else 1f
        canvas.scale(dirScale * (2f - squash), squash)
        val half = size * 0.48f
        val dst = RectF(-half, -half, half, half)
        canvas.drawBitmap(bitmap, null, dst, bmpPaint)
        canvas.restore()

        // Optional Hat or Stage 3 Mythic Crown on top of sprite
        val effectiveHat = if (hat == "NONE" && evolutionStage >= 3) "CROWN" else hat
        if (effectiveHat != "NONE" && size >= 46f) {
            strokePaint.strokeWidth = maxOf(2.2f, size * 0.036f)
            when (effectiveHat) {
                "CROWN" -> {
                    fillPaint.color = Color.parseColor("#FACC15")
                    val cr = Path().apply {
                        moveTo(-r * 0.36f, -r * 0.72f)
                        lineTo(-r * 0.40f, -r * 1.14f)
                        lineTo(-r * 0.14f, -r * 0.92f)
                        lineTo(0f, -r * 1.22f)
                        lineTo(r * 0.14f, -r * 0.92f)
                        lineTo(r * 0.40f, -r * 1.14f)
                        lineTo(r * 0.36f, -r * 0.72f)
                        close()
                    }
                    canvas.drawPath(cr, fillPaint)
                    canvas.drawPath(cr, strokePaint)
                }
                "HALO" -> {
                    val prevC = strokePaint.color
                    strokePaint.color = Color.parseColor("#FDE047")
                    canvas.drawOval(RectF(-r * 0.46f, -r * 1.16f, r * 0.46f, -r * 0.92f), strokePaint)
                    strokePaint.color = prevC
                }
                "PARTY" -> {
                    fillPaint.color = Color.parseColor("#F43F5E")
                    val ph = Path().apply {
                        moveTo(-r * 0.28f, -r * 0.74f)
                        lineTo(0f, -r * 1.32f)
                        lineTo(r * 0.28f, -r * 0.74f)
                        close()
                    }
                    canvas.drawPath(ph, fillPaint)
                    canvas.drawPath(ph, strokePaint)
                    fillPaint.color = Color.parseColor("#FDE047")
                    canvas.drawCircle(0f, -r * 1.34f, r * 0.10f, fillPaint)
                }
            }
        }

        // Mood FX Badges
        if (showFx) {
            when {
                loveProgress > 0f -> {
                    val rise = (1f - loveProgress) * r * 0.85f
                    fxTextPaint.textSize = r * 0.48f
                    fxTextPaint.color = Color.parseColor("#FF4D88")
                    fxTextPaint.alpha = (255 * loveProgress.coerceIn(0f, 1f)).toInt()
                    canvas.drawText("♥", -r * 0.55f, -r * 0.75f - rise, fxTextPaint)
                    canvas.drawText("♥", r * 0.58f, -r * 0.55f - rise * 1.15f, fxTextPaint)
                    fxTextPaint.alpha = 255
                }
                mood == "CHARGING" -> {
                    val bob = sin((phase * 2.6f).toDouble()).toFloat() * r * 0.10f
                    val bx = r * 0.76f
                    val by = -r * 0.62f + bob
                    fillPaint.color = Color.parseColor("#181E2C")
                    canvas.drawCircle(bx, by, r * 0.28f, fillPaint)
                    fxTextPaint.textSize = r * 0.40f
                    fxTextPaint.color = Color.parseColor("#FFE047")
                    canvas.drawText("⚡", bx, by + r * 0.14f, fxTextPaint)
                }
                mood == "TIRED" -> {
                    val drift = ((phase * 0.35f) % 1.0f)
                    fxTextPaint.color = Color.parseColor("#60A5FA")
                    fxTextPaint.textSize = r * 0.34f
                    fxTextPaint.alpha = ((1f - drift) * 230).toInt().coerceIn(40, 230)
                    canvas.drawText("zZ", r * 0.70f + drift * r * 0.20f, -r * 0.55f - drift * r * 0.40f, fxTextPaint)
                    fxTextPaint.alpha = 255
                }
                mood == "PANIC" || mood == "LOW" -> {
                    fxTextPaint.textSize = r * 0.44f
                    fxTextPaint.color = Color.parseColor("#FF4D4F")
                    canvas.drawText("!", -r * 0.76f, -r * 0.55f, fxTextPaint)
                }
            }
        }

        // Speech Bubble
        if (!speech.isNullOrEmpty() && size >= 54f) {
            if (spinDeg != 0f) canvas.rotate(-spinDeg)
            if (climbingEdge == -1) canvas.rotate(-18f)
            else if (climbingEdge == 1) canvas.rotate(18f)
            bubbleTextPaint.textSize = maxOf(19f, size * 0.135f)
            val tw = bubbleTextPaint.measureText(speech)
            val padX = size * 0.11f
            val bh = bubbleTextPaint.textSize * 1.75f
            val bw = tw + padX * 2f
            val by = -r * 1.24f - bh * 0.5f
            val brect = RectF(-bw / 2f, by - bh / 2f, bw / 2f, by + bh / 2f)
            bubbleBorderPaint.strokeWidth = maxOf(2f, size * 0.022f)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBgPaint)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBorderPaint)
            canvas.drawText(speech, 0f, by + bubbleTextPaint.textSize * 0.36f, bubbleTextPaint)
        }

        canvas.restore()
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
        speech: String? = null,
        hat: String = "NONE",
        antic: String = "",
        spinDeg: Float = 0f
    ) {
        val bounceAmp = when (mood) {
            "CHARGING" -> size * 0.060f
            "TIRED" -> size * 0.020f
            else -> size * 0.044f
        }
        val speedMul = when (mood) {
            "CHARGING" -> 1.45f
            "TIRED" -> 0.55f
            else -> 1.0f
        }
        val loveHop = if (loveProgress > 0f) -abs(sin(loveProgress * Math.PI * 2.0)).toFloat() * size * 0.13f else 0f
        val bounce = sin((phase * speedMul).toDouble()).toFloat() * bounceAmp + loveHop
        val shake = if (mood == "PANIC" || mood == "CRITICAL") sin((phase * 5.2f).toDouble()).toFloat() * (size * 0.04f) else 0f
        val r = size * 0.34f
        strokePaint.strokeWidth = maxOf(2.4f, size * 0.046f)

        canvas.save()
        canvas.translate(cx + shake, cy + bounce)
        if (spinDeg != 0f) canvas.rotate(spinDeg)

        // Mood Aura Halo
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

        // Species Ears / Frills / Horns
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
            "BULLDOG" -> {
                for (d in listOf(-1f, 1f)) {
                    val ear = RectF(d * r * 0.65f - r * 0.26f, -r * 0.78f, d * r * 0.65f + r * 0.26f, -r * 0.16f)
                    canvas.drawRoundRect(ear, r * 0.18f, r * 0.18f, fillPaint)
                    canvas.drawRoundRect(ear, r * 0.18f, r * 0.18f, strokePaint)
                }
            }
            "BUNNY" -> {
                fillPaint.color = pet.primary
                for (d in listOf(-0.42f, 0.42f)) {
                    val ear = RectF(d * r - r * 0.20f, -r * 1.48f, d * r + r * 0.20f, -r * 0.56f)
                    canvas.drawRoundRect(ear, r * 0.20f, r * 0.20f, fillPaint)
                    canvas.drawRoundRect(ear, r * 0.20f, r * 0.20f, strokePaint)
                    fillPaint.color = pet.accent
                    canvas.drawRoundRect(RectF(d * r - r * 0.09f, -r * 1.32f, d * r + r * 0.09f, -r * 0.66f), r * 0.09f, r * 0.09f, fillPaint)
                    fillPaint.color = pet.primary
                }
            }
            "KOALA" -> {
                for (d in listOf(-0.88f, 0.88f)) {
                    canvas.drawCircle(d * r, -r * 0.42f, r * 0.38f, fillPaint)
                    canvas.drawCircle(d * r, -r * 0.42f, r * 0.38f, strokePaint)
                }
            }
            "AXOLOTL" -> {
                for (d in listOf(-1f, 1f)) {
                    for (oy in listOf(-0.36f, -0.04f, 0.28f)) {
                        canvas.drawCircle(d * r * 1.06f, r * oy, r * 0.18f, fillPaint)
                        canvas.drawCircle(d * r * 1.06f, r * oy, r * 0.18f, strokePaint)
                    }
                }
            }
            "DRAGON" -> {
                fillPaint.color = Color.parseColor("#FDE047")
                for (d in listOf(-1f, 1f)) {
                    val horn = Path().apply {
                        moveTo(d * r * 0.52f, -r * 0.64f)
                        lineTo(d * r * 0.78f, -r * 1.24f)
                        lineTo(d * r * 0.24f, -r * 0.78f)
                        close()
                    }
                    canvas.drawPath(horn, fillPaint)
                    canvas.drawPath(horn, strokePaint)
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

        // Cute bouncing chibi paws (drawn under body for walking/hopping life!)
        if (size >= 40f) {
            val stepL = sin((phase * 2.1f).toDouble()).toFloat() * r * 0.14f
            val stepR = -stepL
            fillPaint.color = pet.accent
            val leftPaw = RectF(-r * 0.62f, r * 0.66f + stepL, -r * 0.16f, r * 1.12f + stepL)
            val rightPaw = RectF(r * 0.16f, r * 0.66f + stepR, r * 0.62f, r * 1.12f + stepR)
            canvas.drawRoundRect(leftPaw, r * 0.22f, r * 0.22f, fillPaint)
            canvas.drawRoundRect(leftPaw, r * 0.22f, r * 0.22f, strokePaint)
            canvas.drawRoundRect(rightPaw, r * 0.22f, r * 0.22f, fillPaint)
            canvas.drawRoundRect(rightPaw, r * 0.22f, r * 0.22f, strokePaint)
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

        // Cheeks
        fillPaint.color = if (loveProgress > 0f) Color.parseColor("#FF5C8A") else pet.cheek
        fillPaint.alpha = if (loveProgress > 0f) 225 else 175
        canvas.drawCircle(-r * 0.48f, r * 0.20f, r * 0.15f, fillPaint)
        canvas.drawCircle(r * 0.48f, r * 0.20f, r * 0.15f, fillPaint)
        fillPaint.alpha = 255

        // Eyes & Mouth (Naughty Antics override normal HAPPY/FULL!)
        val eyeY = -r * 0.04f
        val eyeOff = r * 0.33f
        val eyeR = r * 0.12f
        val eyeDark = if (pet.species == "PANDA") Color.WHITE else Color.parseColor("#222A36")

        when {
            loveProgress > 0f || mood == "CHARGING" || mood == "FULL" -> {
                val prevColor = strokePaint.color
                strokePaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawArc(RectF(ex - eyeR, eyeY - eyeR, ex + eyeR, eyeY + eyeR), 190f, 160f, false, strokePaint)
                }
                strokePaint.color = prevColor
                fillPaint.color = Color.parseColor("#FF6B81")
                val mouthRect = RectF(-r * 0.18f, r * 0.06f, r * 0.18f, r * 0.34f)
                canvas.drawArc(mouthRect, 0f, 180f, true, fillPaint)
                canvas.drawArc(mouthRect, 0f, 180f, true, strokePaint)
            }
            antic == "WINK_TONGUE" -> {
                // Naughty wink + cheeky pink tongue out!
                fillPaint.color = eyeDark
                canvas.drawCircle(-eyeOff, eyeY, eyeR, fillPaint)
                fillPaint.color = Color.WHITE
                canvas.drawCircle(-eyeOff - eyeR * 0.3f, eyeY - eyeR * 0.3f, eyeR * 0.35f, fillPaint)
                val prevColor = strokePaint.color
                strokePaint.color = eyeDark
                canvas.drawArc(RectF(eyeOff - eyeR, eyeY - eyeR, eyeOff + eyeR, eyeY + eyeR), 190f, 160f, false, strokePaint)
                strokePaint.color = prevColor
                // Tongue out
                fillPaint.color = Color.parseColor("#FF5C8A")
                val tongue = RectF(-r * 0.12f, r * 0.14f, r * 0.12f, r * 0.44f)
                canvas.drawRoundRect(tongue, r * 0.12f, r * 0.12f, fillPaint)
                canvas.drawRoundRect(tongue, r * 0.12f, r * 0.12f, strokePaint)
            }
            antic == "SIDE_EYE" -> {
                // Sneaky mischievous side-eye glance!
                fillPaint.color = Color.WHITE
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawCircle(ex, eyeY, eyeR * 1.25f, fillPaint)
                    canvas.drawCircle(ex, eyeY, eyeR * 1.25f, strokePaint)
                    fillPaint.color = eyeDark
                    canvas.drawCircle(ex + eyeR * 0.45f, eyeY, eyeR * 0.65f, fillPaint)
                    fillPaint.color = Color.WHITE
                }
                // Smirk
                canvas.drawArc(RectF(-r * 0.05f, r * 0.10f, r * 0.24f, r * 0.28f), 10f, 150f, false, strokePaint)
            }
            mood == "HAPPY" -> {
                fillPaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawCircle(ex, eyeY, eyeR, fillPaint)
                    fillPaint.color = Color.WHITE
                    canvas.drawCircle(ex - eyeR * 0.32f, eyeY - eyeR * 0.32f, eyeR * 0.36f, fillPaint)
                    fillPaint.color = eyeDark
                }
                canvas.drawArc(RectF(-r * 0.16f, r * 0.08f, 0f, r * 0.26f), 0f, 180f, false, strokePaint)
                canvas.drawArc(RectF(0f, r * 0.08f, r * 0.16f, r * 0.26f), 0f, 180f, false, strokePaint)
            }
            mood == "TIRED" -> {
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
            mood == "LOW" -> {
                fillPaint.color = eyeDark
                for (ex in listOf(-eyeOff, eyeOff)) {
                    canvas.drawCircle(ex, eyeY, eyeR * 1.05f, fillPaint)
                    fillPaint.color = Color.WHITE
                    canvas.drawCircle(ex - eyeR * 0.25f, eyeY - eyeR * 0.25f, eyeR * 0.32f, fillPaint)
                    fillPaint.color = eyeDark
                }
                // Worried frown
                canvas.drawArc(RectF(-r * 0.16f, r * 0.16f, r * 0.16f, r * 0.36f), 200f, 140f, false, strokePaint)
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(r * 0.76f, -r * 0.28f, r * 0.13f, fillPaint)
            }
            else -> {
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
                val dropY = -r * 0.45f + ((phase * 6f) % (r * 0.35f))
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(r * 0.78f, dropY, r * 0.15f, fillPaint)
            }
        }

        // Duck beak / Bulldog fangs
        if (pet.species == "DUCK") {
            fillPaint.color = Color.parseColor("#FF9F1C")
            canvas.drawOval(RectF(-r * 0.20f, r * 0.04f, r * 0.20f, r * 0.26f), fillPaint)
        } else if (pet.species == "BULLDOG") {
            fillPaint.color = Color.WHITE
            canvas.drawCircle(-r * 0.16f, r * 0.24f, r * 0.06f, fillPaint)
            canvas.drawCircle(r * 0.16f, r * 0.24f, r * 0.06f, fillPaint)
        }

        // Wearable Accessories / Hats!
        if (hat != "NONE" && size >= 44f) {
            when (hat) {
                "CROWN" -> {
                    fillPaint.color = Color.parseColor("#FACC15")
                    val cr = Path().apply {
                        moveTo(-r * 0.42f, -r * 0.78f)
                        lineTo(-r * 0.46f, -r * 1.24f)
                        lineTo(-r * 0.16f, -r * 1.00f)
                        lineTo(0f, -r * 1.32f)
                        lineTo(r * 0.16f, -r * 1.00f)
                        lineTo(r * 0.46f, -r * 1.24f)
                        lineTo(r * 0.42f, -r * 0.78f)
                        close()
                    }
                    canvas.drawPath(cr, fillPaint)
                    canvas.drawPath(cr, strokePaint)
                }
                "SHADES" -> {
                    fillPaint.color = Color.parseColor("#0F172A")
                    canvas.drawRoundRect(RectF(-r * 0.62f, eyeY - eyeR * 1.3f, -r * 0.08f, eyeY + eyeR * 1.3f), r * 0.12f, r * 0.12f, fillPaint)
                    canvas.drawRoundRect(RectF(r * 0.08f, eyeY - eyeR * 1.3f, r * 0.62f, eyeY + eyeR * 1.3f), r * 0.12f, r * 0.12f, fillPaint)
                    canvas.drawLine(-r * 0.08f, eyeY, r * 0.08f, eyeY, strokePaint)
                }
                "HEADPHONES" -> {
                    val prevC = strokePaint.color
                    strokePaint.color = Color.parseColor("#00FFA3")
                    canvas.drawArc(RectF(-r * 1.02f, -r * 1.08f, r * 1.02f, r * 0.5f), 190f, 160f, false, strokePaint)
                    strokePaint.color = prevC
                    fillPaint.color = Color.parseColor("#1E293B")
                    canvas.drawRoundRect(RectF(-r * 1.15f, -r * 0.25f, -r * 0.85f, r * 0.30f), r * 0.12f, r * 0.12f, fillPaint)
                    canvas.drawRoundRect(RectF(r * 0.85f, -r * 0.25f, r * 1.15f, r * 0.30f), r * 0.12f, r * 0.12f, fillPaint)
                }
                "HALO" -> {
                    val prevC = strokePaint.color
                    strokePaint.color = Color.parseColor("#FDE047")
                    canvas.drawOval(RectF(-r * 0.50f, -r * 1.24f, r * 0.50f, -r * 0.96f), strokePaint)
                    strokePaint.color = prevC
                }
                "PARTY" -> {
                    fillPaint.color = Color.parseColor("#F43F5E")
                    val ph = Path().apply {
                        moveTo(-r * 0.34f, -r * 0.78f)
                        lineTo(0f, -r * 1.44f)
                        lineTo(r * 0.34f, -r * 0.78f)
                        close()
                    }
                    canvas.drawPath(ph, fillPaint)
                    canvas.drawPath(ph, strokePaint)
                    fillPaint.color = Color.parseColor("#FDE047")
                    canvas.drawCircle(0f, -r * 1.46f, r * 0.12f, fillPaint)
                }
            }
        }

        // Mood FX Badges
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

        // Speech Bubble (drawn upright even if pet spins)
        if (!speech.isNullOrEmpty() && size >= 54f) {
            if (spinDeg != 0f) canvas.rotate(-spinDeg)
            bubbleTextPaint.textSize = maxOf(19f, size * 0.135f)
            val tw = bubbleTextPaint.measureText(speech)
            val padX = size * 0.11f
            val bh = bubbleTextPaint.textSize * 1.75f
            val bw = tw + padX * 2f
            val by = -r * 1.50f - bh * 0.5f
            val brect = RectF(-bw / 2f, by - bh / 2f, bw / 2f, by + bh / 2f)
            bubbleBorderPaint.strokeWidth = maxOf(2f, size * 0.022f)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBgPaint)
            canvas.drawRoundRect(brect, bh / 2f, bh / 2f, bubbleBorderPaint)
            canvas.drawText(speech, 0f, by + bubbleTextPaint.textSize * 0.36f, bubbleTextPaint)
        }

        canvas.restore()
    }
}
