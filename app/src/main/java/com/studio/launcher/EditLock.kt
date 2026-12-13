package com.studio.launcher

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.security.MessageDigest

// Edit lock: protects Calm tools, the focus lengths in Kettings, app pause and limit changes, and Restore.
// Choose a PIN, or a wait of 1, 5 or 15 minutes. After you enter the PIN or finish the wait, things stay open for 10 minutes.
// It lives inside Kauncher, so it cannot stop someone from uninstalling the app. It is never included in backups.
object EditLock {
    private const val OPEN_MS = 10 * 60 * 1000L
    fun mode(p: SharedPreferences): Int = p.getInt("elMode", 0)          // 0 off, 1 PIN, 2 wait
    fun waitMin(p: SharedPreferences): Int = p.getInt("elWait", 5)
    fun isOpen(p: SharedPreferences): Boolean = mode(p) == 0 || System.currentTimeMillis() < p.getLong("elOpen", 0L)
    fun grant(p: SharedPreferences) { p.edit().putLong("elOpen", System.currentTimeMillis() + OPEN_MS).putLong("elStart", 0L).apply() }
    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("kauncher-edit-lock:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    fun pinOk(p: SharedPreferences, pin: String): Boolean = hash(pin) == (p.getString("elHash", "") ?: "")
    fun setPin(p: SharedPreferences, pin: String) {
        p.edit().putInt("elMode", 1).putString("elHash", hash(pin)).putLong("elOpen", System.currentTimeMillis() + OPEN_MS).apply()
    }
    fun setWait(p: SharedPreferences, min: Int) {
        p.edit().putInt("elMode", 2).putInt("elWait", min).remove("elHash").putLong("elOpen", System.currentTimeMillis() + OPEN_MS).apply()
    }
    fun off(p: SharedPreferences) { p.edit().putInt("elMode", 0).remove("elHash").putLong("elStart", 0L).apply() }
    fun label(p: SharedPreferences): String = when (mode(p)) { 1 -> "PIN"; 2 -> "Wait ${waitMin(p)} min"; else -> "Off" }

    // Waiting: the start time is saved, so closing Kauncher does not reset it. Returns seconds left.
    fun startWait(p: SharedPreferences, min: Int): Long {
        val now = System.currentTimeMillis()
        val len = min * 60_000L
        var s = p.getLong("elStart", 0L)
        if (s == 0L || now - s > len + OPEN_MS || p.getInt("elStartLen", 0) != min) {
            s = now
            p.edit().putLong("elStart", s).putInt("elStartLen", min).apply()
        }
        return maxOf(0L, (s + len - now + 999) / 1000)
    }
    fun waitLeft(p: SharedPreferences): Long {
        val s = p.getLong("elStart", 0L)
        val len = p.getInt("elStartLen", 0) * 60_000L
        return maxOf(0L, (s + len - System.currentTimeMillis() + 999) / 1000)
    }
}

@Composable
private fun PinPad(title: String, note: String, ink: Color, mute: Color, line: Color, accent: Color, onSubmit: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    fun press(k: String) {
        if (k == "⌫") pin = pin.dropLast(1)
        else if (k == "OK") { if (pin.length >= 4) { val p = pin; pin = ""; onSubmit(p) } }
        else if (pin.length < 6) pin += k
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(note, color = mute, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        Text(if (pin.isEmpty()) "–" else "●".repeat(pin.length), color = ink, fontSize = 28.sp, modifier = Modifier.padding(bottom = 12.dp))
        val keys = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
        for (row in keys) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                for (k in row) {
                    Box(
                        Modifier.size(62.dp).clip(RoundedCornerShape(31.dp)).border(1.5.dp, line, RoundedCornerShape(31.dp)).clickable { press(k) },
                        contentAlignment = Alignment.Center
                    ) { Text(k, color = if (k == "OK") accent else ink, fontSize = 20.sp) }
                }
            }
        }
    }
}

@Composable
fun EditLockGate(prefs: SharedPreferences, ink: Color, mute: Color, surface: Color, line: Color, accent: Color, onGranted: () -> Unit, onCancel: () -> Unit) {
    var bad by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(EditLock.mode(prefs) == 2) }
    var left by remember { mutableStateOf(0L) }
    val wmin = if (EditLock.mode(prefs) == 2) EditLock.waitMin(prefs) else 15
    LaunchedEffect(waiting) {
        if (waiting) {
            left = EditLock.startWait(prefs, wmin)
            while (left > 0L) { delay(1000); left = EditLock.waitLeft(prefs) }
            EditLock.grant(prefs)
            onGranted()
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable { onCancel() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(32.dp).clip(RoundedCornerShape(24.dp)).background(surface).pointerInput(Unit) { detectTapGestures { } }.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (waiting) {
                Text(tr("Edit lock"), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(tr("Wait for the timer to finish. Then you can make changes for 10 minutes."), color = mute, fontSize = 14.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                Text("%d:%02d".format(left / 60, left % 60), color = ink, fontSize = 44.sp, fontWeight = FontWeight.Light)
            } else {
                PinPad(tr("Enter your PIN"), if (bad) tr("That PIN was not right.") else tr("Needed to change this."), ink, mute, line, accent) { entered ->
                    if (EditLock.pinOk(prefs, entered)) { EditLock.grant(prefs); onGranted() } else bad = true
                }
                Text(tr("Forgot PIN? Wait 15 minutes"), color = accent, fontSize = 14.sp, modifier = Modifier.clickable { waiting = true }.padding(8.dp))
            }
            Text(tr("Cancel"), color = mute, fontSize = 16.sp, modifier = Modifier.clickable { onCancel() }.padding(10.dp))
        }
    }
}

@Composable
private fun LockOpt(text: String, ink: Color, onClick: () -> Unit) {
    Text(text, color = ink, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 10.dp))
}

@Composable
fun EditLockSetup(prefs: SharedPreferences, ink: Color, mute: Color, surface: Color, line: Color, accent: Color, onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }       // 0 menu, 1 choose PIN, 2 repeat PIN
    var first by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable { onDone() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(32.dp).clip(RoundedCornerShape(24.dp)).background(surface).pointerInput(Unit) { detectTapGestures { } }.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (step == 0) {
                Column(Modifier.fillMaxWidth()) {
                    Text(tr("Edit lock"), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(tr("Protects Calm tools, focus lengths, app pause and limits, and Restore. It lives inside Kauncher, so it cannot stop someone from uninstalling the app."),
                        color = mute, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                    Text(tr("Now: ") + EditLock.label(prefs), color = accent, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
                    LockOpt(tr("Use a PIN"), ink) { note = ""; step = 1 }
                    LockOpt(tr("Wait 1 minute"), ink) { EditLock.setWait(prefs, 1); onDone() }
                    LockOpt(tr("Wait 5 minutes"), ink) { EditLock.setWait(prefs, 5); onDone() }
                    LockOpt(tr("Wait 15 minutes"), ink) { EditLock.setWait(prefs, 15); onDone() }
                    if (EditLock.mode(prefs) != 0) LockOpt(tr("Turn off"), ink) { EditLock.off(prefs); onDone() }
                }
            } else {
                key(step) {
                    if (step == 1) PinPad(tr("Choose a PIN"), if (note.isNotEmpty()) note else tr("4 to 6 digits, then OK"), ink, mute, line, accent) { p -> first = p; step = 2 }
                    else PinPad(tr("Enter it again"), tr("To make sure it is right"), ink, mute, line, accent) { p ->
                        if (p == first) { EditLock.setPin(prefs, p); onDone() } else { note = tr("Those did not match. Try again."); step = 1 }
                    }
                }
            }
            Text(tr("Close"), color = mute, fontSize = 16.sp, modifier = Modifier.clickable { onDone() }.padding(10.dp))
        }
    }
}
