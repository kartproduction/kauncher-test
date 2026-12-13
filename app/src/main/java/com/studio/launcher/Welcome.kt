package com.studio.launcher

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Shown once on a new install, and again from Kettings > Help > Welcome guide.
@Composable
fun WelcomeScreen(ink: Color, mute: Color, surface: Color, line: Color, accent: Color, onDone: () -> Unit) {
    val steps = listOf(R.string.welcome_1, R.string.welcome_2, R.string.welcome_3, R.string.welcome_4, R.string.welcome_5)
    val kp = kPalette(surface.luminance() < 0.5f)
    Box(Modifier.fillMaxSize().background(kp.bg).pointerInput(Unit) { detectTapGestures { } }.padding(horizontal = 18.dp, vertical = 18.dp)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.welcome_title), color = kp.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.welcome_sub), color = kp.mute, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
            steps.forEachIndexed { i, id ->
                KCard(kp, Modifier.fillMaxWidth().padding(top = 10.dp), radius = 20.dp) {
                    Column(Modifier.fillMaxWidth()) {
                        KLabel("0${i + 1}", kp)
                        Text(stringResource(id), color = kp.ink, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.align(Alignment.CenterHorizontally)) { KPill(stringResource(R.string.welcome_done), kp) { onDone() } }
        }
    }
}
