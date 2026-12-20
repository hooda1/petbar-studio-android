package com.bharatapplabs.petbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object PetSpriteBank {
    private val bitmapCache = mutableMapOf<String, Bitmap?>()

    val ILLUSTRATED_PETS = setOf(
        "blue_cat",
        "pochi_shiba",
        "chibi_bunny",
        "pixel_dragon",
        "naughty_tabby",
        "panda_bean",
        "kitsu_fox",
        "corgi_cloud",
        "matcha_frog",
        "cosmic_axolotl",
        "sleepy_koala",
        "kumo_ghost"
    )

    fun hasIllustratedArt(petId: String): Boolean = ILLUSTRATED_PETS.contains(petId)

    fun customPetFile(context: Context): File = File(context.filesDir, "custom_pet.png")

    fun hasCustomPetPhoto(context: Context): Boolean = customPetFile(context).exists()

    fun invalidateCustomSprite() {
        bitmapCache.remove(PetConfig.CUSTOM_PET_ID)
    }

    fun deleteCustomPhoto(context: Context) {
        runCatching { customPetFile(context).delete() }
        invalidateCustomSprite()
    }

    fun loadSprite(context: Context, petId: String): Bitmap? {
        if (petId == PetConfig.CUSTOM_PET_ID) {
            if (bitmapCache.containsKey(petId)) return bitmapCache[petId]
            val f = customPetFile(context)
            val decoded = if (f.exists()) {
                runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
            } else null
            bitmapCache[petId] = decoded
            return decoded
        }
        if (!ILLUSTRATED_PETS.contains(petId)) return null
        if (bitmapCache.containsKey(petId)) return bitmapCache[petId]
        val drawableId = when (petId) {
            "blue_cat" -> R.drawable.pet_sprite_blue_cat
            "pochi_shiba" -> R.drawable.pet_sprite_pochi_shiba
            "chibi_bunny" -> R.drawable.pet_sprite_chibi_bunny
            "pixel_dragon" -> R.drawable.pet_sprite_pixel_dragon
            "naughty_tabby" -> R.drawable.pet_sprite_naughty_tabby
            "panda_bean" -> R.drawable.pet_sprite_panda_bean
            "kitsu_fox" -> R.drawable.pet_sprite_kitsu_fox
            "corgi_cloud" -> R.drawable.pet_sprite_corgi_cloud
            "matcha_frog" -> R.drawable.pet_sprite_matcha_frog
            "cosmic_axolotl" -> R.drawable.pet_sprite_cosmic_axolotl
            "sleepy_koala" -> R.drawable.pet_sprite_sleepy_koala
            "kumo_ghost" -> R.drawable.pet_sprite_kumo_ghost
            else -> 0
        }
        val decoded = if (drawableId != 0) {
            runCatching { BitmapFactory.decodeResource(context.resources, drawableId) }.getOrNull()
        } else null
        bitmapCache[petId] = decoded
        return decoded
    }

    /**
     * Imports any gallery photo or transparent PNG as a crisp 256x256 floating pet sprite.
     * Transparent PNG stickers keep their exact cutout; opaque photos become a clean circular sticker badge.
     */
    fun saveCustomPhotoFromUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 512) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return false

            val outSize = 256
            val outBmp = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            // Detect whether source PNG already has transparent corners
            val hasTransparentCorners = raw.hasAlpha() && listOf(
                raw.getPixel(0, 0),
                raw.getPixel(raw.width - 1, 0),
                raw.getPixel(0, raw.height - 1),
                raw.getPixel(raw.width - 1, raw.height - 1)
            ).any { Color.alpha(it) < 200 }

            if (hasTransparentCorners) {
                val pad = 10f
                val avail = outSize - pad * 2f
                val scale = minOf(avail / raw.width.toFloat(), avail / raw.height.toFloat())
                val dw = raw.width * scale
                val dh = raw.height * scale
                val left = (outSize - dw) / 2f
                val top = (outSize - dh) / 2f
                canvas.drawBitmap(raw, null, RectF(left, top, left + dw, top + dh), paint)
            } else {
                // Center-crop opaque photo into a sleek circular sticker with neon-mint + white rim
                val minSide = minOf(raw.width, raw.height)
                val sx = (raw.width - minSide) / 2
                val sy = (raw.height - minSide) / 2
                val sq = Bitmap.createBitmap(raw, sx, sy, minSide, minSide)

                val cx = outSize / 2f
                val cy = outSize / 2f
                val clipRadius = outSize * 0.43f

                canvas.save()
                val clipPath = Path().apply { addCircle(cx, cy, clipRadius, Path.Direction.CW) }
                canvas.clipPath(clipPath)
                canvas.drawBitmap(sq, null, RectF(cx - clipRadius, cy - clipRadius, cx + clipRadius, cy + clipRadius), paint)
                canvas.restore()

                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 8f
                    color = Color.WHITE
                }
                canvas.drawCircle(cx, cy, clipRadius, ringPaint)
                ringPaint.strokeWidth = 4f
                ringPaint.color = Color.parseColor("#00FFA3")
                canvas.drawCircle(cx, cy, clipRadius + 5f, ringPaint)

                if (sq != raw) sq.recycle()
            }
            raw.recycle()

            FileOutputStream(customPetFile(context)).use { fos ->
                outBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            outBmp.recycle()
            invalidateCustomSprite()
            true
        }.getOrDefault(false)
    }
}
