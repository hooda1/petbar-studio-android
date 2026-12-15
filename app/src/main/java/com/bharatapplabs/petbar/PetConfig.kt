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
    const val WEB_URL = "https://petbar-studio-web.vercel.app"
    private const val PREFS = "petbar_prefs"

    val PETS = listOf(
        PetStyle("blue_cat", "Sly Blue Cat", "CAT", Color.parseColor("#7794B2"), Color.parseColor("#4B6584"), Color.parseColor("#FF9EAA")),
        PetStyle("cheeky_mouse", "Cheeky Mouse", "BEAR", Color.parseColor("#C98E5B"), Color.parseColor("#8D5B34"), Color.parseColor("#FF9FF3")),
        PetStyle("mochi_cat", "Mochi Cat", "CAT", Color.parseColor("#FFF4E4"), Color.parseColor("#FF9F43"), Color.parseColor("#FF7675")),
        PetStyle("pochi_shiba", "Pochi Shiba", "SHIBA", Color.parseColor("#FDCB6E"), Color.parseColor("#E17055"), Color.parseColor("#FF7675")),
        PetStyle("diwali_pup", "Diwali Pup", "SHIBA", Color.parseColor("#FFEAA7"), Color.parseColor("#D63031"), Color.parseColor("#FD79A8")),
        PetStyle("kumo_ghost", "Kumo Ghost", "GHOST", Color.parseColor("#EAF6FF"), Color.parseColor("#74B9FF"), Color.parseColor("#A29BFE")),
        PetStyle("pipi_duck", "Pipi Duck", "DUCK", Color.parseColor("#FFE47A"), Color.parseColor("#E67E22"), Color.parseColor("#FF7675")),
        PetStyle("boba_bear", "Boba Bear", "BEAR", Color.parseColor("#D7A86E"), Color.parseColor("#8D5B4C"), Color.parseColor("#FF9FF3")),
        PetStyle("kitsu_fox", "Kitsu Fox", "FOX", Color.parseColor("#FF7F50"), Color.parseColor("#2D3436"), Color.parseColor("#FFB8B8")),
        PetStyle("panda_bean", "Panda Bean", "PANDA", Color.parseColor("#F8FAFC"), Color.parseColor("#1E293B"), Color.parseColor("#FDA4AF")),
        PetStyle("matcha_frog", "Matcha Frog", "FROG", Color.parseColor("#86EFAC"), Color.parseColor("#16A34A"), Color.parseColor("#FDA4AF")),
        PetStyle("corgi_cloud", "Corgi Cloud", "SHIBA", Color.parseColor("#FDBA74"), Color.parseColor("#EA580C"), Color.parseColor("#FCA5A5"))
    )

    fun byId(id: String): PetStyle = PETS.firstOrNull { it.id == id } ?: PETS[0]

    fun cycleNextPet(ctx: Context): PetStyle {
        val cur = getSelectedPet(ctx)
        val idx = PETS.indexOfFirst { it.id == cur }.coerceAtLeast(0)
        val next = PETS[(idx + 1) % PETS.size]
        setSelectedPet(ctx, next.id)
        return next
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getSelectedPet(ctx: Context): String = sp(ctx).getString("pet_id", "blue_cat") ?: "blue_cat"
    fun setSelectedPet(ctx: Context, id: String) { sp(ctx).edit().putString("pet_id", id).apply() }

    fun isShowSignalPet(ctx: Context): Boolean = sp(ctx).getBoolean("signal_pet", true)
    fun setShowSignalPet(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("signal_pet", v).apply() }

    fun isShowFloatingPet(ctx: Context): Boolean = sp(ctx).getBoolean("floating_pet", true)
    fun setShowFloatingPet(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("floating_pet", v).apply() }

    fun isAutoWalk(ctx: Context): Boolean = sp(ctx).getBoolean("auto_walk", true)
    fun setAutoWalk(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("auto_walk", v).apply() }

    fun isAutoStartBoot(ctx: Context): Boolean = sp(ctx).getBoolean("auto_boot", true)
    fun setAutoStartBoot(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("auto_boot", v).apply() }

    fun isFpsSaver(ctx: Context): Boolean = sp(ctx).getBoolean("fps_saver", false)
    fun setFpsSaver(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("fps_saver", v).apply() }

    fun getPetSizeDp(ctx: Context): Int = sp(ctx).getInt("pet_size_dp", 96).coerceIn(56, 140)
    fun setPetSizeDp(ctx: Context, v: Int) { sp(ctx).edit().putInt("pet_size_dp", v.coerceIn(56, 140)).apply() }

    fun getBarScalePct(ctx: Context): Int = sp(ctx).getInt("bar_scale_pct", 105).coerceIn(80, 140)
    fun setBarScalePct(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_scale_pct", v.coerceIn(80, 140)).apply() }

    fun getBarOffsetX(ctx: Context): Int = sp(ctx).getInt("bar_x_dp", 120)
    fun setBarOffsetX(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_x_dp", v).apply() }

    fun getBarOffsetY(ctx: Context): Int = sp(ctx).getInt("bar_y_dp", 4)
    fun setBarOffsetY(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_y_dp", v).apply() }

    fun getPetCount(ctx: Context): Int = sp(ctx).getInt("pet_count", 1).coerceIn(1, 4)
    fun setPetCount(ctx: Context, v: Int) { sp(ctx).edit().putInt("pet_count", v.coerceIn(1, 4)).apply() }

    fun getChargeAlarmTarget(ctx: Context): Int = sp(ctx).getInt("charge_alarm", 0)
    fun setChargeAlarmTarget(ctx: Context, v: Int) { sp(ctx).edit().putInt("charge_alarm", v).apply() }

    fun getMoodOverride(ctx: Context): String = sp(ctx).getString("mood_override", "") ?: ""
    fun setMoodOverride(ctx: Context, v: String) { sp(ctx).edit().putString("mood_override", v).apply() }
}
