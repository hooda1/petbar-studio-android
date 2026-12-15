package com.bharatapplabs.petbar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

object PetSpriteBank {
    private val bitmapCache = mutableMapOf<String, Bitmap?>()

    val ILLUSTRATED_PETS = setOf(
        "blue_cat",
        "pochi_shiba",
        "chibi_bunny",
        "pixel_dragon",
        "naughty_tabby",
        "panda_bean"
    )

    fun hasIllustratedArt(petId: String): Boolean = ILLUSTRATED_PETS.contains(petId)

    fun loadSprite(context: Context, petId: String): Bitmap? {
        if (!ILLUSTRATED_PETS.contains(petId)) return null
        if (bitmapCache.containsKey(petId)) return bitmapCache[petId]
        val drawableId = when (petId) {
            "blue_cat" -> R.drawable.pet_sprite_blue_cat
            "pochi_shiba" -> R.drawable.pet_sprite_pochi_shiba
            "chibi_bunny" -> R.drawable.pet_sprite_chibi_bunny
            "pixel_dragon" -> R.drawable.pet_sprite_pixel_dragon
            "naughty_tabby" -> R.drawable.pet_sprite_naughty_tabby
            "panda_bean" -> R.drawable.pet_sprite_panda_bean
            else -> 0
        }
        val decoded = if (drawableId != 0) {
            runCatching { BitmapFactory.decodeResource(context.resources, drawableId) }.getOrNull()
        } else null
        bitmapCache[petId] = decoded
        return decoded
    }
}
