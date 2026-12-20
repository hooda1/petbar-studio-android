package com.bharatapplabs.petbar

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.roundToLong

data class AgentActionResult(
    val message: String,
    val petBubble: String,
    val closeSheet: Boolean = false,
    val refreshOverlay: Boolean = false
)

object SmartAgentEngine {

    private val NUM_TOKEN = "(?:\\d+(?:\\.\\d+)?|half\\s+an?|a|an|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty|forty[\\s-]?five|forty|sixty)"
    private val UNIT_TOKEN = "(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours)"

    private val AT_TIME_PATTERN = Pattern.compile(
        "(?:at|@)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?",
        Pattern.CASE_INSENSITIVE
    )
    private val REL_PREFIX_PATTERN = Pattern.compile(
        "\\b(?:in|after|within|for)\\s+($NUM_TOKEN)\\s*$UNIT_TOKEN\\b",
        Pattern.CASE_INSENSITIVE
    )
    private val REL_SUFFIX_PATTERN = Pattern.compile(
        "\\b($NUM_TOKEN)\\s*$UNIT_TOKEN\\s+(?:later|from\\s+now)\\b",
        Pattern.CASE_INSENSITIVE
    )
    private val EVERY_PATTERN = Pattern.compile(
        "\\bevery\\s+(?:($NUM_TOKEN)\\s*)?(m|min|mins|minute|minutes|h|hr|hrs|hour|hours)\\b",
        Pattern.CASE_INSENSITIVE
    )
    private val PCT_OF_PATTERN = Pattern.compile(
        "^\\s*(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:of)\\s*(\\d+(?:\\.\\d+)?)\\s*$",
        Pattern.CASE_INSENSITIVE
    )
    private val MATH_PATTERN = Pattern.compile(
        "^\\s*(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/x×÷])\\s*(-?\\d+(?:\\.\\d+)?)\\s*$"
    )

    private fun parseAmount(token: String?): Double {
        val clean = token?.trim()?.lowercase(Locale.getDefault())?.replace("-", " ")?.replace(Regex("\\s+"), " ") ?: return 1.0
        clean.toDoubleOrNull()?.let { return it }
        return when (clean) {
            "half a", "half an", "half" -> 0.5
            "a", "an", "one" -> 1.0
            "two" -> 2.0
            "three" -> 3.0
            "four" -> 4.0
            "five" -> 5.0
            "six" -> 6.0
            "seven" -> 7.0
            "eight" -> 8.0
            "nine" -> 9.0
            "ten" -> 10.0
            "fifteen" -> 15.0
            "twenty" -> 20.0
            "thirty" -> 30.0
            "forty" -> 40.0
            "forty five" -> 45.0
            "sixty" -> 60.0
            else -> 1.0
        }
    }

    private fun unitToMs(amount: Double, unitRaw: String?): Long {
        val unit = unitRaw?.lowercase(Locale.getDefault()) ?: "m"
        val mul = when {
            unit.startsWith("h") -> 3_600_000.0
            unit.startsWith("s") -> 1_000.0
            else -> 60_000.0
        }
        return (amount * mul).roundToLong().coerceAtLeast(1_000L)
    }

    private fun formatDurationShort(ms: Long): String {
        val totalMin = (ms / 60_000L).toInt()
        return when {
            ms < 60_000L -> "${(ms / 1000L).coerceAtLeast(1)}s"
            totalMin % 60 == 0 && totalMin >= 60 -> "${totalMin / 60}h"
            totalMin > 60 -> "${totalMin / 60}h ${totalMin % 60}m"
            else -> "${totalMin}m"
        }
    }

    fun execute(ctx: Context, rawInput: String): AgentActionResult {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return AgentActionResult("Type a reminder, timer, math, or command!", "Tell me! ✨")
        }
        val lower = raw.lowercase(Locale.getDefault())

        // 1. Recurring habit reminder ("water every 1 hour", "every hour hydrate", "blink every 20m")
        val everyMatcher = EVERY_PATTERN.matcher(raw)
        if (everyMatcher.find()) {
            val amount = parseAmount(everyMatcher.group(1))
            val unit = everyMatcher.group(2) ?: "m"
            val repeatMs = unitToMs(amount, unit)
            val title = cleanReminderTitle(raw, everyMatcher.group(0) ?: "")
            val triggerAt = System.currentTimeMillis() + repeatMs
            PetConfig.addReminder(ctx, title, triggerAt, repeatMs)
            val durLabel = formatDurationShort(repeatMs)
            return AgentActionResult(
                "Recurring reminder set: \"$title\" every $durLabel",
                "Every $durLabel: $title 🔁",
                closeSheet = false
            )
        }

        // 2. Relative reminder/timer ("after 1 hour", "in 15 min", "after half an hour", "2 hours later", "water in 20m")
        val relPrefix = REL_PREFIX_PATTERN.matcher(raw)
        val relSuffix = REL_SUFFIX_PATTERN.matcher(raw)
        val matchedRel = when {
            relPrefix.find() -> Triple(relPrefix.group(0) ?: "", relPrefix.group(1), relPrefix.group(2))
            relSuffix.find() -> Triple(relSuffix.group(0) ?: "", relSuffix.group(1), relSuffix.group(2))
            else -> null
        }
        if (matchedRel != null) {
            val (matchedStr, amtTok, unitTok) = matchedRel
            val amount = parseAmount(amtTok)
            val deltaMs = unitToMs(amount, unitTok)
            val title = cleanReminderTitle(raw, matchedStr)
            val triggerAt = System.currentTimeMillis() + deltaMs
            PetConfig.addReminder(ctx, title, triggerAt, 0L)
            val timeStr = formatTime(triggerAt)
            val durLabel = formatDurationShort(deltaMs)
            return AgentActionResult(
                "Reminder set (+${durLabel} • $timeStr): \"$title\"",
                "⏰ $timeStr: $title",
                closeSheet = false
            )
        }

        // 3. Clock-time reminder ("remind me of water at 3:20 pm", "call mom at 6pm", "calendar meeting at 4pm")
        val atMatcher = AT_TIME_PATTERN.matcher(raw)
        if (atMatcher.find()) {
            var hour = atMatcher.group(1)?.toIntOrNull() ?: 12
            val minute = atMatcher.group(2)?.toIntOrNull() ?: 0
            val ampm = atMatcher.group(3)?.lowercase(Locale.getDefault())?.replace(".", "") ?: ""

            if (ampm == "pm" && hour < 12) hour += 12
            else if (ampm == "am" && hour == 12) hour = 0
            else if (ampm.isEmpty() && hour in 1..11) {
                val nowCal = Calendar.getInstance()
                val nowHour = nowCal.get(Calendar.HOUR_OF_DAY)
                if (hour < nowHour && (hour + 12) >= nowHour) hour += 12
            }

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (lower.contains("tomorrow")) {
                    add(Calendar.DAY_OF_YEAR, 1)
                } else if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            val title = cleanReminderTitle(raw, atMatcher.group(0) ?: "")
            val triggerAt = cal.timeInMillis

            if (lower.contains("calendar") || lower.contains("meeting") || lower.contains("schedule")) {
                PetConfig.addReminder(ctx, title, triggerAt, 0L)
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_INSERT).apply {
                        data = CalendarContract.Events.CONTENT_URI
                        putExtra(CalendarContract.Events.TITLE, title)
                        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, triggerAt)
                        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, triggerAt + 30 * 60_000L)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    })
                }
                val timeStr = formatTime(triggerAt)
                return AgentActionResult("Scheduled \"$title\" at $timeStr + opening Calendar", "📅 $timeStr!", closeSheet = true)
            }

            PetConfig.addReminder(ctx, title, triggerAt, 0L)
            val timeStr = formatTime(triggerAt)
            return AgentActionResult(
                "Reminder set for $timeStr: \"$title\"",
                "⏰ $timeStr: $title",
                closeSheet = false
            )
        }

        // 4. Bare "remind me ..." without explicit time -> default 15 min
        if (lower.startsWith("remind") || lower.startsWith("remember")) {
            val title = cleanReminderTitle(raw, "")
            val triggerAt = System.currentTimeMillis() + 15 * 60_000L
            PetConfig.addReminder(ctx, title, triggerAt, 0L)
            val timeStr = formatTime(triggerAt)
            return AgentActionResult(
                "No time given — set for +15m ($timeStr): \"$title\"",
                "⏰ $timeStr: $title",
                closeSheet = false
            )
        }

        // 5. Offline Math & Percentage Calculator
        val pctMatcher = PCT_OF_PATTERN.matcher(raw)
        if (pctMatcher.find()) {
            val p = pctMatcher.group(1)?.toDoubleOrNull() ?: 0.0
            val base = pctMatcher.group(2)?.toDoubleOrNull() ?: 0.0
            val ans = (p / 100.0) * base
            val str = formatNum(ans)
            return AgentActionResult("${formatNum(p)}% of ${formatNum(base)} = $str", "🧮 = $str")
        }
        val mathMatcher = MATH_PATTERN.matcher(raw)
        if (mathMatcher.find()) {
            val a = mathMatcher.group(1)?.toDoubleOrNull() ?: 0.0
            val op = mathMatcher.group(2) ?: "+"
            val b = mathMatcher.group(3)?.toDoubleOrNull() ?: 0.0
            val ans = when (op) {
                "+" -> a + b
                "-" -> a - b
                "*", "x", "×" -> a * b
                "/", "÷" -> if (b != 0.0) a / b else Double.NaN
                else -> 0.0
            }
            val str = if (ans.isNaN()) "Can't divide by 0" else formatNum(ans)
            return AgentActionResult("Result: $str", "🧮 = $str")
        }

        // 6. Focus / Pomodoro / Timer
        if (lower.contains("focus") || lower.contains("pomodoro")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 120) ?: 25
            PetConfig.setPomodoroEnd(ctx, System.currentTimeMillis() + mins * 60_000L)
            return AgentActionResult("${mins}-min Focus Pomodoro started!", "🍅 ${mins}m Focus ON!", closeSheet = true)
        }
        if (lower.startsWith("timer")) {
            val mins = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 180) ?: 15
            runCatching {
                ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, mins * 60)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "PetBar Timer")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }
            return AgentActionResult("Opening ${mins}m Clock Timer", "⏱️ ${mins}m Timer!", closeSheet = true)
        }

        // 7. PetBar Self-Controls
        if (lower.contains("ghost")) {
            val nv = !PetConfig.isGhostMode(ctx)
            PetConfig.setGhostMode(ctx, nv)
            return AgentActionResult("Ghost Mode ${if (nv) "ON" else "OFF"}", "👻 Ghost ${if (nv) "ON" else "OFF"}", closeSheet = true, refreshOverlay = true)
        }
        if (lower.contains("prank")) {
            val mode = if (lower.contains("999")) 999 else if (lower.contains("off") || lower.contains("real")) 0 else 1
            PetConfig.setTrollMode(ctx, mode)
            return AgentActionResult("Battery Prank updated", "😈 Prank!", closeSheet = true, refreshOverlay = true)
        }
        if (lower.contains("theme")) {
            val next = PetConfig.cycleNextPillTheme(ctx)
            return AgentActionResult("Pill Theme: ${next.second}", "🎨 ${next.second}", refreshOverlay = true)
        }

        // 8. System Settings & Safe App Launchers
        val settingsAction = when {
            lower.contains("wifi") -> Settings.ACTION_WIFI_SETTINGS
            lower.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            lower.contains("battery") -> Intent.ACTION_POWER_USAGE_SUMMARY
            lower.contains("display") || lower.contains("brightness") -> Settings.ACTION_DISPLAY_SETTINGS
            lower.contains("sound") || lower.contains("volume") -> Settings.ACTION_SOUND_SETTINGS
            else -> null
        }
        if (settingsAction != null) {
            runCatching { ctx.startActivity(Intent(settingsAction).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }) }
            return AgentActionResult("Opening system settings...", "⚙️ Opening!", closeSheet = true)
        }

        if (lower.startsWith("open ")) {
            val target = lower.removePrefix("open ").trim()
            val opened = tryOpenApp(ctx, target)
            return if (opened) {
                AgentActionResult("Opening $target...", "🚀 Opening $target", closeSheet = true)
            } else {
                AgentActionResult("Couldn't find $target app on device", "🤔 Not found")
            }
        }

        // 9. Fallback: Save as Sticky Note
        PetConfig.setQuickNote(ctx, raw)
        return AgentActionResult("Saved sticky note: \"$raw\"", "📝 Noted!", closeSheet = false)
    }

    private fun tryOpenApp(ctx: Context, target: String): Boolean {
        val pkg = when {
            target.contains("whatsapp") -> {
                if (ctx.packageManager.getLaunchIntentForPackage("com.whatsapp") != null) "com.whatsapp"
                else "com.whatsapp.w4b"
            }
            target.contains("youtube") -> "com.google.android.youtube"
            target.contains("chrome") -> "com.android.chrome"
            target.contains("instagram") -> "com.instagram.android"
            target.contains("calc") -> "com.google.android.calculator"
            target.contains("clock") -> "com.google.android.deskclock"
            target.contains("calendar") -> "com.google.android.calendar"
            target.contains("maps") -> "com.google.android.apps.maps"
            target.contains("gmail") -> "com.google.android.gm"
            target.contains("camera") -> null
            else -> null
        }
        if (target.contains("camera")) {
            return runCatching {
                ctx.startActivity(Intent("android.media.action.IMAGE_CAPTURE").apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
                true
            }.getOrDefault(false)
        }
        if (pkg != null) {
            val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                ctx.startActivity(launch)
                return true
            }
        }
        if (target.contains("calc")) {
            return runCatching {
                ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                true
            }.getOrDefault(false)
        }
        return false
    }

    private fun cleanReminderTitle(raw: String, matchedTime: String): String {
        var s = raw
        if (matchedTime.isNotEmpty()) {
            s = s.replace(matchedTime, " ", ignoreCase = true)
        }
        s = s.replace(Regex("(?i)^\\s*(please\\s+)?(remind\\s+me\\s*(to|of|about)?|remember\\s*(to)?|set\\s+(a\\s+)?(reminder|alarm|timer)\\s*(for|to|of)?|schedule\\s*(a)?|calendar\\s*)"), " ")
        s = s.replace(Regex("(?i)\\b(tomorrow)\\b"), " ")
        s = s.replace(Regex("(?i)^\\s*(to|for|of|about)\\s+"), " ")
        s = s.replace(Regex("\\s+"), " ").trim().trim('-', ':', ',')
        if (s.isEmpty()) return "Reminder"
        return s.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }

    fun formatTime(ts: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(ts)

    private fun formatNum(v: Double): String {
        val r = v.roundToLong()
        return if (kotlin.math.abs(v - r.toDouble()) < 1e-6) r.toString() else String.format(Locale.getDefault(), "%.2f", v)
    }
}
