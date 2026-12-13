package com.studio.launcher

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Focus log: what you made and for how long. Stored on the phone.
class FocusEntry(val t: Long, val what: String, val min: Int, val done: Boolean, val learn: String = "", val note: String = "")

// Minutes as "45 min", "1 h" or "1 h 30 min".
fun fmtDur(min: Int): String = if (min < 60) "$min min" else "${min / 60} h" + (if (min % 60 == 0) "" else " ${min % 60} min")

fun loadFocusLog(prefs: SharedPreferences): List<FocusEntry> = try {
    val a = org.json.JSONArray(prefs.getString("focusLog", "[]") ?: "[]")
    List(a.length()) { val o = a.getJSONObject(it); FocusEntry(o.getLong("t"), o.optString("w", ""), o.getInt("m"), o.optBoolean("d", true), o.optString("l", ""), o.optString("n", "")) }
} catch (e: Exception) { emptyList() }

fun logFocus(prefs: SharedPreferences, what: String, minutes: Int, done: Boolean, learn: String = "", note: String = "") {
    if (minutes < 1) return
    val list = (loadFocusLog(prefs) + FocusEntry(System.currentTimeMillis(), what.trim().take(80), minutes, done, learn.trim().take(60), note.trim().take(200))).takeLast(2000)
    val a = org.json.JSONArray()
    for (e in list) a.put(org.json.JSONObject().put("t", e.t).put("w", e.what).put("m", e.min).put("d", e.done).put("l", e.learn).put("n", e.note))
    prefs.edit().putString("focusLog", a.toString()).apply()
}

private fun dayOf(t: Long): LocalDate = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

fun streakFreezeOn(prefs: SharedPreferences) = prefs.getBoolean("streakFreeze", true)

// Days in a row with focus. With the freeze on, one missed day does not break it, at most once every 7 days.
fun computeStreak(days: Set<LocalDate>, today: LocalDate, freeze: Boolean): Int {
    var streak = 0
    var d = if (days.contains(today)) today else today.minusDays(1)
    var lastFreeze: LocalDate? = null
    while (true) {
        if (days.contains(d)) { streak++; d = d.minusDays(1) }
        else if (freeze && days.contains(d.minusDays(1)) && (lastFreeze == null || lastFreeze.toEpochDay() - d.toEpochDay() >= 7)) { lastFreeze = d; d = d.minusDays(1) }
        else break
    }
    return streak
}

// (minutes today, streak in days). The streak keeps going if you have not focused yet today but did yesterday.
fun focusStats(prefs: SharedPreferences): Pair<Int, Int> {
    val today = LocalDate.now()
    val days = loadFocusLog(prefs).groupBy { dayOf(it.t) }
    val streak = computeStreak(days.keys, today, streakFreezeOn(prefs))
    return (days[today]?.sumOf { it.min } ?: 0) to streak
}

fun focusSummary(prefs: SharedPreferences): String {
    val today = LocalDate.now()
    val m = loadFocusLog(prefs).filter { dayOf(it.t) == today }.sumOf { it.min }
    return if (m > 0) "${fmtDur(m)} today" else "No sessions today"
}

@Composable
fun FocusLogScreen(prefs: SharedPreferences, ink: Color, mute: Color, surface: Color, line: Color, accent: Color, onClose: () -> Unit) {
    var log by remember { mutableStateOf(loadFocusLog(prefs)) }
    var confirm by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val days = log.groupBy { dayOf(it.t) }
    val intentionDayList = remember { intentionDays(prefs) }
    val dayKeys = (days.keys + intentionDayList).distinct()
    val todayMin = days[today]?.sumOf { it.min } ?: 0
    val totalMin = log.sumOf { it.min }
    val weekMin = log.filter { !dayOf(it.t).isBefore(today.minusDays(6)) }.sumOf { it.min }
    val streak = computeStreak(days.keys, today, streakFreezeOn(prefs))
    val fmt = DateTimeFormatter.ofPattern("EEE, MMM d")

    Box(
        Modifier.fillMaxSize().background(surface).pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Focus log"), color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(tr("Close"), color = accent, fontSize = 16.sp, modifier = Modifier.clickable { onClose() }.padding(8.dp))
            }
            Spacer(Modifier.height(10.dp))
            val streakText = "$streak day" + (if (streak == 1) "" else "s")
            for (pair in listOf(listOf("Today" to fmtDur(todayMin), "Last 7 days" to fmtDur(weekMin)), listOf("Total" to fmtDur(totalMin), "Streak" to streakText))) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    for ((label, value) in pair) {
                        Column(Modifier.weight(1f)) {
                            Text(value, color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text(label, color = mute, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.5.dp).background(line))
            if (log.isEmpty() && intentionDayList.isEmpty()) Text(tr("Nothing yet. Finish a focus session and it shows up here."), color = mute, fontSize = 15.sp, modifier = Modifier.padding(top = 24.dp))
            LazyColumn(Modifier.weight(1f)) {
                for (day in dayKeys.sortedDescending()) {
                    val entries = (days[day] ?: emptyList()).sortedByDescending { it.t }
                    val intents = loadIntentions(prefs, day)
                    item(key = "h$day") {
                        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp)) {
                            Text(
                                if (day == today) "Today" else if (day == today.minusDays(1)) "Yesterday" else day.format(fmt),
                                color = mute, fontSize = 13.sp, modifier = Modifier.weight(1f)
                            )
                            if (entries.isNotEmpty()) Text(fmtDur(entries.sumOf { it.min }), color = mute, fontSize = 13.sp)
                        }
                    }
                    if (intents.isNotEmpty()) item(key = "i$day") {
                        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            Text(tr("Intentions"), color = mute, fontSize = 12.sp, letterSpacing = 1.sp)
                            for (i in intents) Text((if (i.done) "✓ " else "○ ") + i.text, color = if (i.done) ink else mute, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    items(entries, key = { "e${it.t}" }) { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (e.done) "✓" else "·", color = if (e.done) accent else mute, fontSize = 16.sp, modifier = Modifier.width(24.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.what.ifBlank { "Focus" }, color = ink, fontSize = 17.sp, maxLines = 2)
                                if (e.learn.isNotBlank()) Text("Learning: ${e.learn}", color = mute, fontSize = 13.sp, maxLines = 2)
                                if (e.note.isNotBlank()) Text(e.note, color = mute, fontSize = 14.sp, maxLines = 4)
                                if (!e.done) Text(tr("Stopped early"), color = mute, fontSize = 12.sp)
                            }
                            Text(fmtDur(e.min), color = mute, fontSize = 14.sp)
                        }
                    }
                }
            }
            if (log.isNotEmpty()) {
                Text(
                    if (confirm) "Tap again to clear the whole log" else "Clear log", color = accent, fontSize = 15.sp,
                    modifier = Modifier.clickable {
                        if (!confirm) confirm = true else { prefs.edit().putString("focusLog", "[]").apply(); log = emptyList(); confirm = false }
                    }.padding(vertical = 12.dp)
                )
            }
        }
    }
}
