package com.bharatapplabs.petbar

import android.content.Context
import android.graphics.Color

data class PetStyle(
    val id: String,
    val name: String,
    val species: String,
    val primary: Int,
    val accent: Int,
    val cheek: Int
)

object PetConfig {
    const val VERSION_URL = "https://petbar-studio-web.vercel.app/version.json"
    private const val PREFS = "petbar_prefs"

    val PETS = listOf(
        PetStyle("blue_cat", "Sly Blue Cat", "CAT", Color.parseColor("#778CA3"), Color.parseColor("#4B6584"), Color.parseColor("#FFB8B8")),
        PetStyle("cheeky_mouse", "Cheeky Mouse", "BEAR", Color.parseColor("#C58B59"), Color.parseColor("#8D5B34"), Color.parseColor("#FF9FF3")),
        PetStyle("mochi_cat", "Mochi Cat", "CAT", Color.parseColor("#FFF3E0"), Color.parseColor("#FF9F43"), Color.parseColor("#FF7675")),
        PetStyle("pochi_shiba", "Pochi Shiba", "SHIBA", Color.parseColor("#FDCB6E"), Color.parseColor("#E17055"), Color.parseColor("#FF7675")),
        PetStyle("diwali_pup", "Diwali Pup", "SHIBA", Color.parseColor("#FFEAA7"), Color.parseColor("#D63031"), Color.parseColor("#FD79A8")),
        PetStyle("kumo_ghost", "Kumo Ghost", "GHOST", Color.parseColor("#E8F4FD"), Color.parseColor("#74B9FF"), Color.parseColor("#A29BFE")),
        PetStyle("pipi_duck", "Pipi Duck", "DUCK", Color.parseColor("#FFEAA7"), Color.parseColor("#E67E22"), Color.parseColor("#FF7675")),
        PetStyle("boba_bear", "Boba Bear", "BEAR", Color.parseColor("#D7A86E"), Color.parseColor("#8D5B4C"), Color.parseColor("#FF9FF3")),
        PetStyle("kitsu_fox", "Kitsu Fox", "FOX", Color.parseColor("#FF7F50"), Color.parseColor("#2D3436"), Color.parseColor("#FFB8B8"))
    )

    fun byId(id: String): PetStyle = PETS.firstOrNull { it.id == id } ?: PETS[0]

    fun getSelectedPet(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pet_id", "blue_cat") ?: "blue_cat"

    fun setSelectedPet(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("pet_id", id).apply()
    }

    fun isShowSignalPet(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("signal_pet", true)

    fun setShowSignalPet(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("signal_pet", v).apply()
    }

    fun isShowFloatingPet(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("floating_pet", true)

    fun setShowFloatingPet(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("floating_pet", v).apply()
    }

    fun isFpsSaver(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("fps_saver", true)

    fun setFpsSaver(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("fps_saver", v).apply()
    }
}
