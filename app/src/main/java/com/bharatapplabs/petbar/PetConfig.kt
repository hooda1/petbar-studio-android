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
    const val WEB_URL = "https://petbar-studio-web.vercel.app"
    private const val PREFS = "petbar_studio_v3"

    val PETS = listOf(
        PetStyle("blue_cat", "Sly Blue Cat", "CAT", Color.parseColor("#7794B2"), Color.parseColor("#4B6584"), Color.parseColor("#FF9EAA")),
        PetStyle("cheeky_mouse", "Cheeky Mouse", "BEAR", Color.parseColor("#C98E5B"), Color.parseColor("#8D5B34"), Color.parseColor("#FF9FF3")),
        PetStyle("grumpy_bulldog", "Grumpy Bulldog", "BULLDOG", Color.parseColor("#B0A8B9"), Color.parseColor("#6D6875"), Color.parseColor("#FF8FA3")),
        PetStyle("naughty_tabby", "Naughty Tabby", "CAT", Color.parseColor("#FF9F43"), Color.parseColor("#D35400"), Color.parseColor("#FF7675")),
        PetStyle("mochi_cat", "Mochi Cat", "CAT", Color.parseColor("#FFF4E4"), Color.parseColor("#FF9F43"), Color.parseColor("#FF7675")),
        PetStyle("pochi_shiba", "Pochi Shiba", "SHIBA", Color.parseColor("#FDCB6E"), Color.parseColor("#E17055"), Color.parseColor("#FF7675")),
        PetStyle("diwali_pup", "Diwali Pup", "SHIBA", Color.parseColor("#FFEAA7"), Color.parseColor("#D63031"), Color.parseColor("#FD79A8")),
        PetStyle("kumo_ghost", "Kumo Ghost", "GHOST", Color.parseColor("#EAF6FF"), Color.parseColor("#74B9FF"), Color.parseColor("#A29BFE")),
        PetStyle("pipi_duck", "Pipi Duck", "DUCK", Color.parseColor("#FFE47A"), Color.parseColor("#E67E22"), Color.parseColor("#FF7675")),
        PetStyle("boba_bear", "Boba Bear", "BEAR", Color.parseColor("#D7A86E"), Color.parseColor("#8D5B4C"), Color.parseColor("#FF9FF3")),
        PetStyle("kitsu_fox", "Kitsu Fox", "FOX", Color.parseColor("#FF7F50"), Color.parseColor("#2D3436"), Color.parseColor("#FFB8B8")),
        PetStyle("panda_bean", "Panda Bean", "PANDA", Color.parseColor("#F8FAFC"), Color.parseColor("#1E293B"), Color.parseColor("#FDA4AF")),
        PetStyle("matcha_frog", "Matcha Frog", "FROG", Color.parseColor("#86EFAC"), Color.parseColor("#16A34A"), Color.parseColor("#FDA4AF")),
        PetStyle("corgi_cloud", "Corgi Cloud", "SHIBA", Color.parseColor("#FDBA74"), Color.parseColor("#EA580C"), Color.parseColor("#FCA5A5")),
        PetStyle("chibi_bunny", "Chibi Bunny", "BUNNY", Color.parseColor("#FDF2F8"), Color.parseColor("#F472B6"), Color.parseColor("#FDA4AF")),
        PetStyle("cosmic_axolotl", "Axolotl Spark", "AXOLOTL", Color.parseColor("#FBCFE8"), Color.parseColor("#EC4899"), Color.parseColor("#F43F5E")),
        PetStyle("sleepy_koala", "Sleepy Koala", "KOALA", Color.parseColor("#CBD5E1"), Color.parseColor("#64748B"), Color.parseColor("#FDA4AF")),
        PetStyle("pixel_dragon", "Pixel Dragon", "DRAGON", Color.parseColor("#6EE7B7"), Color.parseColor("#047857"), Color.parseColor("#FDE047"))
    )

    val HATS = listOf(
        "NONE" to "None",
        "CROWN" to "👑 Crown",
        "SHADES" to "🕶️ Shades",
        "HEADPHONES" to "🎧 Studio",
        "HALO" to "😇 Halo",
        "PARTY" to "🎉 Party"
    )

    val AGE_MODES = listOf(
        "TEENS" to "Kids/Teens",
        "ADULT" to "Creator",
        "PRO" to "Pro/Focus",
        "SENIOR" to "Cozy"
    )

    val INTEREST_OPTIONS = listOf(
        "Coding & AI", "Sports", "Gaming", "Fitness",
        "Study", "Business", "Music", "Mindfulness"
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

    fun getHat(ctx: Context): String = sp(ctx).getString("hat_id", "NONE") ?: "NONE"
    fun setHat(ctx: Context, id: String) { sp(ctx).edit().putString("hat_id", id).apply() }

    fun getXp(ctx: Context): Int = sp(ctx).getInt("pet_xp", 0)
    fun addXp(ctx: Context, delta: Int): Int {
        val nv = getXp(ctx) + delta
        sp(ctx).edit().putInt("pet_xp", nv).apply()
        return nv
    }
    fun getLevel(ctx: Context): Int = 1 + (getXp(ctx) / 50)

    fun isShowSignalPet(ctx: Context): Boolean = sp(ctx).getBoolean("signal_pet", true)
    fun setShowSignalPet(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("signal_pet", v).apply() }

    fun isShowFloatingPet(ctx: Context): Boolean = sp(ctx).getBoolean("floating_pet", true)
    fun setShowFloatingPet(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("floating_pet", v).apply() }

    fun isAutoWalk(ctx: Context): Boolean = sp(ctx).getBoolean("auto_walk", true)
    fun setAutoWalk(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("auto_walk", v).apply() }

    fun isGhostMode(ctx: Context): Boolean = sp(ctx).getBoolean("ghost_mode", false)
    fun setGhostMode(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("ghost_mode", v).apply() }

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

    fun getTrollMode(ctx: Context): Int = sp(ctx).getInt("troll_mode", 0) // 0=Real, 1=Fake 1%, 999=Fake 999%
    fun setTrollMode(ctx: Context, v: Int) { sp(ctx).edit().putInt("troll_mode", v).apply() }

    fun getAgeMode(ctx: Context): String = sp(ctx).getString("age_mode", "ADULT") ?: "ADULT"
    fun setAgeMode(ctx: Context, v: String) { sp(ctx).edit().putString("age_mode", v).apply() }

    fun getCompanionFreq(ctx: Context): Int = sp(ctx).getInt("companion_freq", 1) // 0=Off, 1=Gentle, 2=Playful
    fun setCompanionFreq(ctx: Context, v: Int) { sp(ctx).edit().putInt("companion_freq", v).apply() }

    fun getInterests(ctx: Context): Set<String> =
        sp(ctx).getStringSet("interests", setOf("Coding & AI", "Mindfulness")) ?: emptySet()
    fun toggleInterest(ctx: Context, item: String) {
        val cur = getInterests(ctx).toMutableSet()
        if (cur.contains(item)) cur.remove(item) else cur.add(item)
        sp(ctx).edit().putStringSet("interests", cur).apply()
    }

    fun getQuickNote(ctx: Context): String = sp(ctx).getString("quick_note", "") ?: ""
    fun setQuickNote(ctx: Context, v: String) { sp(ctx).edit().putString("quick_note", v).apply() }

    fun getPomodoroEnd(ctx: Context): Long = sp(ctx).getLong("pomo_end", 0L)
    fun setPomodoroEnd(ctx: Context, ts: Long) { sp(ctx).edit().putLong("pomo_end", ts).apply() }

    fun nextCompanionQuip(ctx: Context): String {
        val age = getAgeMode(ctx)
        val interests = getInterests(ctx)
        val pool = mutableListOf<String>()

        when (age) {
            "TEENS" -> pool.addAll(listOf("Wanna set a study timer? ⏰", "Hydrate check! 💧", "You got this! ✨", "Hold me for tricks! 😜"))
            "PRO" -> pool.addAll(listOf("25m focus sprint? 🍅", "Need a quick reminder? ⏰", "Posture & eye break! 👀", "Hold me for Assist ✨"))
            "SENIOR" -> pool.addAll(listOf("Time for a glass of water 💧", "Need a gentle reminder? ⏰", "Hope your day is bright ☀️", "Tap me anytime ♥"))
            else -> pool.addAll(listOf("Need help or a reminder? ⏰", "Quick 25m focus mode? 🍅", "Stretch & sip water! 💧", "Hold me for menu ✨"))
        }
        if (interests.contains("Coding & AI")) pool.add("Ship one clean win today! 💻")
        if (interests.contains("Fitness")) pool.add("10-sec shoulder stretch! 💪")
        if (interests.contains("Study")) pool.add("1 Pomodoro = big progress! 📚")
        if (interests.contains("Business")) pool.add("Log your next big idea! 📝")
        if (interests.contains("Gaming")) pool.add("Use Ghost Mode for games! 👻")
        if (interests.contains("Sports")) pool.add("Stay hydrated, champ! 🏆")
        if (interests.contains("Music")) pool.add("Good vibes only! 🎧")
        if (interests.contains("Mindfulness")) pool.add("Deep breath in... & out 🌿")

        return pool.random()
    }
}
