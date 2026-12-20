package com.bharatapplabs.petbar

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PetStyle(
    val id: String,
    val name: String,
    val species: String,
    val primary: Int,
    val accent: Int,
    val cheek: Int
)

data class PetReminder(
    val id: String,
    val title: String,
    val triggerAtMs: Long,
    val repeatMs: Long = 0L
)

data class ProactiveSuggestion(
    val bubbleText: String,
    val actionCommand: String
)

object PetConfig {
    const val WEB_URL = "https://petbar-studio-web.vercel.app"
    private const val PREFS = "petbar_studio_v3"

    const val CUSTOM_PET_ID = "custom_photo"
    val CUSTOM_PET_STYLE = PetStyle(
        CUSTOM_PET_ID, "My Photo Pet", "CUSTOM",
        Color.parseColor("#00FFA3"), Color.parseColor("#38BDF8"), Color.parseColor("#FF7675")
    )

    // 12 Full-Body Illustrated Hero Pets first (zero circle blobs in multi-pet swarm), followed by 6 classic chibi pets
    val PETS = listOf(
        PetStyle("blue_cat", "Sly Blue Cat", "CAT", Color.parseColor("#7794B2"), Color.parseColor("#4B6584"), Color.parseColor("#FF9EAA")),
        PetStyle("pochi_shiba", "Pochi Shiba", "SHIBA", Color.parseColor("#FDCB6E"), Color.parseColor("#E17055"), Color.parseColor("#FF7675")),
        PetStyle("chibi_bunny", "Chibi Bunny", "BUNNY", Color.parseColor("#FDF2F8"), Color.parseColor("#F472B6"), Color.parseColor("#FDA4AF")),
        PetStyle("pixel_dragon", "Pixel Dragon", "DRAGON", Color.parseColor("#6EE7B7"), Color.parseColor("#047857"), Color.parseColor("#FDE047")),
        PetStyle("naughty_tabby", "Naughty Tabby", "CAT", Color.parseColor("#FF9F43"), Color.parseColor("#D35400"), Color.parseColor("#FF7675")),
        PetStyle("panda_bean", "Panda Bean", "PANDA", Color.parseColor("#F8FAFC"), Color.parseColor("#1E293B"), Color.parseColor("#FDA4AF")),
        PetStyle("kitsu_fox", "Kitsu Fox", "FOX", Color.parseColor("#FF7F50"), Color.parseColor("#2D3436"), Color.parseColor("#FFB8B8")),
        PetStyle("corgi_cloud", "Corgi Cloud", "SHIBA", Color.parseColor("#FDBA74"), Color.parseColor("#EA580C"), Color.parseColor("#FCA5A5")),
        PetStyle("matcha_frog", "Matcha Frog", "FROG", Color.parseColor("#86EFAC"), Color.parseColor("#16A34A"), Color.parseColor("#FDA4AF")),
        PetStyle("cosmic_axolotl", "Axolotl Spark", "AXOLOTL", Color.parseColor("#FBCFE8"), Color.parseColor("#EC4899"), Color.parseColor("#F43F5E")),
        PetStyle("sleepy_koala", "Sleepy Koala", "KOALA", Color.parseColor("#CBD5E1"), Color.parseColor("#64748B"), Color.parseColor("#FDA4AF")),
        PetStyle("kumo_ghost", "Kumo Ghost", "GHOST", Color.parseColor("#EAF6FF"), Color.parseColor("#74B9FF"), Color.parseColor("#A29BFE")),
        PetStyle("cheeky_mouse", "Cheeky Mouse", "BEAR", Color.parseColor("#C98E5B"), Color.parseColor("#8D5B34"), Color.parseColor("#FF9FF3")),
        PetStyle("grumpy_bulldog", "Grumpy Bulldog", "BULLDOG", Color.parseColor("#B0A8B9"), Color.parseColor("#6D6875"), Color.parseColor("#FF8FA3")),
        PetStyle("mochi_cat", "Mochi Cat", "CAT", Color.parseColor("#FFF4E4"), Color.parseColor("#FF9F43"), Color.parseColor("#FF7675")),
        PetStyle("diwali_pup", "Diwali Pup", "SHIBA", Color.parseColor("#FFEAA7"), Color.parseColor("#D63031"), Color.parseColor("#FD79A8")),
        PetStyle("pipi_duck", "Pipi Duck", "DUCK", Color.parseColor("#FFE47A"), Color.parseColor("#E67E22"), Color.parseColor("#FF7675")),
        PetStyle("boba_bear", "Boba Bear", "BEAR", Color.parseColor("#D7A86E"), Color.parseColor("#8D5B4C"), Color.parseColor("#FF9FF3"))
    )

    val HATS = listOf(
        "NONE" to "None",
        "CROWN" to "👑 Crown",
        "SHADES" to "🕶️ Shades",
        "HEADPHONES" to "🎧 Studio",
        "HALO" to "😇 Halo",
        "PARTY" to "🎉 Party"
    )

    val PILL_THEMES = listOf(
        "MIDNIGHT" to "Midnight",
        "FROST" to "Glass Frost",
        "PINK" to "Pastel Pink",
        "GOLD" to "Cyber Gold",
        "CLEAR" to "Clear",
        "AMOLED" to "AMOLED"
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

    fun byId(id: String): PetStyle {
        if (id == CUSTOM_PET_ID) return CUSTOM_PET_STYLE
        return PETS.firstOrNull { it.id == id } ?: PETS[0]
    }

    fun cycleNextPet(ctx: Context): PetStyle {
        val pool = mutableListOf<PetStyle>()
        if (PetSpriteBank.hasCustomPetPhoto(ctx)) pool.add(CUSTOM_PET_STYLE)
        pool.addAll(PETS.filter { PetSpriteBank.hasIllustratedArt(it.id) })
        val cur = getSelectedPet(ctx)
        val idx = pool.indexOfFirst { it.id == cur }.coerceAtLeast(0)
        val next = pool[(idx + 1) % pool.size]
        setSelectedPet(ctx, next.id)
        return next
    }

    fun cycleNextPillTheme(ctx: Context): Pair<String, String> {
        val cur = getPillTheme(ctx)
        val idx = PILL_THEMES.indexOfFirst { it.first == cur }.coerceAtLeast(0)
        val next = PILL_THEMES[(idx + 1) % PILL_THEMES.size]
        setPillTheme(ctx, next.first)
        return next
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getSelectedPet(ctx: Context): String = sp(ctx).getString("pet_id", "blue_cat") ?: "blue_cat"
    fun setSelectedPet(ctx: Context, id: String) { sp(ctx).edit().putString("pet_id", id).apply() }

    fun getHat(ctx: Context): String = sp(ctx).getString("hat_id", "NONE") ?: "NONE"
    fun setHat(ctx: Context, id: String) { sp(ctx).edit().putString("hat_id", id).apply() }

    fun getPillTheme(ctx: Context): String = sp(ctx).getString("pill_theme", "MIDNIGHT") ?: "MIDNIGHT"
    fun setPillTheme(ctx: Context, id: String) { sp(ctx).edit().putString("pill_theme", id).apply() }

    fun getXp(ctx: Context): Int = sp(ctx).getInt("pet_xp", 0)
    fun addXp(ctx: Context, delta: Int): Int {
        val nv = getXp(ctx) + delta
        sp(ctx).edit().putInt("pet_xp", nv).apply()
        return nv
    }
    fun getLevel(ctx: Context): Int = 1 + (getXp(ctx) / 50)

    fun isShowBatteryPill(ctx: Context): Boolean = sp(ctx).getBoolean("show_pill", true)
    fun setShowBatteryPill(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("show_pill", v).apply() }

    fun isPillLocked(ctx: Context): Boolean = sp(ctx).getBoolean("pill_locked", false)
    fun setPillLocked(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("pill_locked", v).apply() }

    fun isPillShowTemp(ctx: Context): Boolean = sp(ctx).getBoolean("pill_temp", false)
    fun setPillShowTemp(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("pill_temp", v).apply() }

    fun isAutoHideLandscape(ctx: Context): Boolean = sp(ctx).getBoolean("auto_hide_land", true)
    fun setAutoHideLandscape(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("auto_hide_land", v).apply() }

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

    fun getPetSizeDp(ctx: Context): Int = sp(ctx).getInt("pet_size_dp", 96).coerceIn(48, 160)
    fun setPetSizeDp(ctx: Context, v: Int) { sp(ctx).edit().putInt("pet_size_dp", v.coerceIn(48, 160)).apply() }

    fun getBarScalePct(ctx: Context): Int = sp(ctx).getInt("bar_scale_pct", 105).coerceIn(70, 160)
    fun setBarScalePct(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_scale_pct", v.coerceIn(70, 160)).apply() }

    fun getOverlayAlphaPct(ctx: Context): Int = sp(ctx).getInt("alpha_pct", 100).coerceIn(40, 100)
    fun setOverlayAlphaPct(ctx: Context, v: Int) { sp(ctx).edit().putInt("alpha_pct", v.coerceIn(40, 100)).apply() }

    fun getBarPosX(ctx: Context): Int = sp(ctx).getInt("bar_pos_x", -1)
    fun setBarPosX(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_pos_x", v).apply() }

    fun getBarPosY(ctx: Context): Int = sp(ctx).getInt("bar_pos_y", -9999)
    fun setBarPosY(ctx: Context, v: Int) { sp(ctx).edit().putInt("bar_pos_y", v).apply() }

    fun getPetCount(ctx: Context): Int = sp(ctx).getInt("pet_count", 1).coerceIn(1, 4)
    fun setPetCount(ctx: Context, v: Int) { sp(ctx).edit().putInt("pet_count", v.coerceIn(1, 4)).apply() }

    fun getChargeAlarmTarget(ctx: Context): Int = sp(ctx).getInt("charge_alarm", 0)
    fun setChargeAlarmTarget(ctx: Context, v: Int) { sp(ctx).edit().putInt("charge_alarm", v).apply() }

    fun getMoodOverride(ctx: Context): String = sp(ctx).getString("mood_override", "") ?: ""
    fun setMoodOverride(ctx: Context, v: String) { sp(ctx).edit().putString("mood_override", v).apply() }

    fun getTrollMode(ctx: Context): Int = sp(ctx).getInt("troll_mode", 0)
    fun setTrollMode(ctx: Context, v: Int) { sp(ctx).edit().putInt("troll_mode", v).apply() }

    fun getAgeMode(ctx: Context): String = sp(ctx).getString("age_mode", "ADULT") ?: "ADULT"
    fun setAgeMode(ctx: Context, v: String) { sp(ctx).edit().putString("age_mode", v).apply() }

    fun getCompanionFreq(ctx: Context): Int = sp(ctx).getInt("companion_freq", 1)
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
            "TEENS" -> pool.addAll(listOf("Wanna set a study timer? ⏰", "Hydrate check! 💧", "You got this! ✨", "Pinch me to resize! 😜"))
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

    // Offline Scheduled Reminders & Recurring Habits
    fun getReminders(ctx: Context): List<PetReminder> {
        val raw = sp(ctx).getString("reminders_json", "[]") ?: "[]"
        val out = mutableListOf<PetReminder>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(PetReminder(
                    o.getString("id"),
                    o.getString("title"),
                    o.getLong("triggerAtMs"),
                    o.optLong("repeatMs", 0L)
                ))
            }
        }
        return out.sortedBy { it.triggerAtMs }
    }

    private fun saveReminders(ctx: Context, list: List<PetReminder>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("triggerAtMs", r.triggerAtMs)
                put("repeatMs", r.repeatMs)
            })
        }
        sp(ctx).edit().putString("reminders_json", arr.toString()).apply()
    }

    fun addReminder(ctx: Context, title: String, triggerAtMs: Long, repeatMs: Long = 0L): PetReminder {
        val list = getReminders(ctx).toMutableList()
        val item = PetReminder(System.currentTimeMillis().toString() + "_" + (100..999).random(), title, triggerAtMs, repeatMs)
        list.add(item)
        saveReminders(ctx, list)
        return item
    }

    fun removeReminder(ctx: Context, id: String) {
        saveReminders(ctx, getReminders(ctx).filterNot { it.id == id })
    }

    fun popDueReminders(ctx: Context, now: Long): List<PetReminder> {
        val list = getReminders(ctx)
        val due = list.filter { it.triggerAtMs <= now }
        if (due.isEmpty()) return emptyList()
        val remaining = mutableListOf<PetReminder>()
        for (r in list) {
            if (r.triggerAtMs <= now) {
                if (r.repeatMs > 0L) {
                    var nextTs = r.triggerAtMs + r.repeatMs
                    while (nextTs <= now) nextTs += r.repeatMs
                    remaining.add(r.copy(triggerAtMs = nextTs))
                }
            } else {
                remaining.add(r)
            }
        }
        saveReminders(ctx, remaining)
        return due
    }

    fun nextProactiveSuggestion(ctx: Context): ProactiveSuggestion {
        val age = getAgeMode(ctx)
        val interests = getInterests(ctx)
        val pool = mutableListOf(
            ProactiveSuggestion("Water check? Tap for 1h 💧", "water every 1 hour"),
            ProactiveSuggestion("Need a reminder? Tap me ⏰", "OPEN_ASSIST"),
            ProactiveSuggestion("25m focus sprint? Tap me 🍅", "focus 25m")
        )
        when (age) {
            "TEENS" -> pool.add(ProactiveSuggestion("20m study timer? Tap me 📚", "study in 20m"))
            "PRO" -> pool.add(ProactiveSuggestion("Eye break in 20m? Tap 👀", "eye break in 20m"))
            "SENIOR" -> pool.add(ProactiveSuggestion("Set a gentle reminder? ☀️", "OPEN_ASSIST"))
        }
        if (interests.contains("Fitness")) pool.add(ProactiveSuggestion("Stretch in 30m? Tap 💪", "stretch in 30m"))
        if (interests.contains("Coding & AI")) pool.add(ProactiveSuggestion("Ship win! 25m focus? 💻", "focus 25m"))
        if (interests.contains("Mindfulness")) pool.add(ProactiveSuggestion("Breathe break in 15m? 🌿", "deep breath in 15m"))
        return pool.random()
    }

    fun getMoodOverrideUntil(ctx: Context): Long = sp(ctx).getLong("mood_override_until", 0L)
    fun setMoodOverrideTimed(ctx: Context, mood: String, durationMs: Long = 10_000L) {
        val until = if (mood.isEmpty()) 0L else System.currentTimeMillis() + durationMs
        sp(ctx).edit().putString("mood_override", mood).putLong("mood_override_until", until).apply()
    }
    fun getActiveMoodOverride(ctx: Context): String {
        val m = getMoodOverride(ctx)
        if (m.isEmpty()) return ""
        val until = getMoodOverrideUntil(ctx)
        if (until > 0L && System.currentTimeMillis() > until) {
            setMoodOverride(ctx, "")
            return ""
        }
        return m
    }

    // Quick Copy Snippet (1-Tap Clipboard Vault)
    fun getQuickSnippet(ctx: Context): String = sp(ctx).getString("quick_snippet", "") ?: ""
    fun setQuickSnippet(ctx: Context, v: String) { sp(ctx).edit().putString("quick_snippet", v).apply() }

    // Daily Habits (auto-resets each calendar day)
    val DAILY_HABITS = listOf("water" to "💧 Water", "move" to "🚶 Move", "focus" to "📚 Focus", "breathe" to "🌿 Breathe")
    private fun todayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    fun isHabitDone(ctx: Context, id: String): Boolean = sp(ctx).getBoolean("habit_${todayKey()}_$id", false)
    fun toggleHabit(ctx: Context, id: String): Boolean {
        val key = "habit_${todayKey()}_$id"
        val nv = !sp(ctx).getBoolean(key, false)
        sp(ctx).edit().putBoolean(key, nv).apply()
        if (nv) addXp(ctx, 15)
        return nv
    }

    // PetBar Studio 2.0: Full-Width Status Bar + Dynamic Pet Island + Presets + Evolution
    val STATUS_GRADIENTS = listOf(
        Triple("MINT_BREEZE", "Mint Breeze", intArrayOf(Color.parseColor("#00FFA3"), Color.parseColor("#38BDF8"))),
        Triple("CYBER_AURORA", "Cyber Aurora", intArrayOf(Color.parseColor("#7C3AED"), Color.parseColor("#06B6D4"))),
        Triple("SUNSET_PASTEL", "Sunset Pastel", intArrayOf(Color.parseColor("#FBCFE8"), Color.parseColor("#FDE68A"))),
        Triple("DEEP_VELVET", "Deep Velvet", intArrayOf(Color.parseColor("#1E1B4B"), Color.parseColor("#4C1D95"))),
        Triple("NEON_CANDY", "Neon Candy", intArrayOf(Color.parseColor("#F472B6"), Color.parseColor("#38BDF8"))),
        Triple("PURE_AMOLED", "Pure AMOLED", intArrayOf(Color.parseColor("#05070D"), Color.parseColor("#111827")))
    )

    fun gradientColors(id: String): IntArray =
        STATUS_GRADIENTS.firstOrNull { it.first == id }?.third ?: STATUS_GRADIENTS[0].third

    fun isLightGradient(id: String): Boolean = id == "SUNSET_PASTEL" || id == "MINT_BREEZE"

    fun isFullStatusBar(ctx: Context): Boolean = sp(ctx).getBoolean("full_status_bar", true)
    fun setFullStatusBar(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("full_status_bar", v).apply() }

    fun isDynamicIsland(ctx: Context): Boolean = sp(ctx).getBoolean("dynamic_island", true)
    fun setDynamicIsland(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("dynamic_island", v).apply() }

    fun getStatusBarGradient(ctx: Context): String = sp(ctx).getString("sb_gradient", "CYBER_AURORA") ?: "CYBER_AURORA"
    fun setStatusBarGradient(ctx: Context, id: String) { sp(ctx).edit().putString("sb_gradient", id).apply() }

    fun getStatusBarHeightDp(ctx: Context): Int = sp(ctx).getInt("sb_height_dp", 30).coerceIn(24, 44)
    fun setStatusBarHeightDp(ctx: Context, v: Int) { sp(ctx).edit().putInt("sb_height_dp", v.coerceIn(24, 44)).apply() }

    fun getStatusBarMarginDp(ctx: Context): Int = sp(ctx).getInt("sb_margin_dp", 8).coerceIn(0, 24)
    fun setStatusBarMarginDp(ctx: Context, v: Int) { sp(ctx).edit().putInt("sb_margin_dp", v.coerceIn(0, 24)).apply() }

    fun isStatusBarRounded(ctx: Context): Boolean = sp(ctx).getBoolean("sb_rounded", true)
    fun setStatusBarRounded(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("sb_rounded", v).apply() }

    fun getEvolutionStage(ctx: Context): Int {
        val lv = getLevel(ctx)
        return when {
            lv >= 12 -> 3
            lv >= 5 -> 2
            else -> 1
        }
    }

    fun getEvolutionTitle(ctx: Context): String = when (getEvolutionStage(ctx)) {
        3 -> "Stage 3 • Mythic Legend"
        2 -> "Stage 2 • Studio Pro"
        else -> "Stage 1 • Baby Sprout"
    }

    fun applyThemePreset(ctx: Context, presetId: String) {
        when (presetId) {
            "PASTEL_KAWAII" -> {
                setStatusBarGradient(ctx, "SUNSET_PASTEL")
                setPillTheme(ctx, "PINK")
                setSelectedPet(ctx, "chibi_bunny")
                setHat(ctx, "NONE")
                setFullStatusBar(ctx, true)
                setDynamicIsland(ctx, true)
                setStatusBarRounded(ctx, true)
            }
            "CYBER_AMOLED" -> {
                setStatusBarGradient(ctx, "CYBER_AURORA")
                setPillTheme(ctx, "AMOLED")
                setSelectedPet(ctx, "pixel_dragon")
                setHat(ctx, "SHADES")
                setFullStatusBar(ctx, true)
                setDynamicIsland(ctx, true)
                setStatusBarRounded(ctx, true)
            }
            "GLASS_FROST" -> {
                setStatusBarGradient(ctx, "MINT_BREEZE")
                setPillTheme(ctx, "FROST")
                setSelectedPet(ctx, "blue_cat")
                setHat(ctx, "HEADPHONES")
                setFullStatusBar(ctx, true)
                setDynamicIsland(ctx, true)
                setStatusBarRounded(ctx, true)
            }
            "COZY_STUDY" -> {
                setStatusBarGradient(ctx, "DEEP_VELVET")
                setPillTheme(ctx, "MIDNIGHT")
                setSelectedPet(ctx, "panda_bean")
                setHat(ctx, "HALO")
                setFullStatusBar(ctx, true)
                setDynamicIsland(ctx, true)
                setStatusBarRounded(ctx, false)
            }
        }
    }
}
