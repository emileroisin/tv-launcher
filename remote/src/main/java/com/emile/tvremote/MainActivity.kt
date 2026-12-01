package com.emile.tvremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.emile.tvremote.ui.AiScreen
import com.emile.tvremote.ui.CodeScreen
import com.emile.tvremote.ui.RemoteScreen
import com.emile.tvremote.ui.SettingsScreen
import com.emile.tvremote.ui.SetupScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RemoteApp() }
    }
}

// Palette "Cinéma", assortie au launcher (maquette G2)
private val Colors = darkColorScheme(
    primary = Color(0xFFF0C896),
    onPrimary = Color(0xFF0B0A09),
    background = Color(0xFF0B0A09),
    onBackground = Color(0xFFF4EFE6),
    surface = Color(0xFF0B0A09),
    onSurface = Color(0xFFF4EFE6),
    surfaceVariant = Color(0xFF171412),
    onSurfaceVariant = Color(0xFFB8AFA3),
    outline = Color(0xFF3A322C),
)

@Composable
fun RemoteApp(vm: RemoteViewModel = viewModel()) {
    // Connexion active seulement quand l'app est à l'écran
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.resume() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pause() }

    MaterialTheme(colorScheme = Colors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when (vm.screen) {
                    Screen.Setup -> SetupScreen(vm)
                    Screen.Code -> CodeScreen(vm)
                    Screen.Remote -> MainTabs(vm)
                }
            }
        }
    }
}

/** Les trois onglets une fois la TV associée : télécommande, IA, réglages. */
@Composable
private fun MainTabs(vm: RemoteViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(4.dp)
        ) {
            listOf("Télécommande", "IA", "Réglages").forEachIndexed { index, label ->
                val selected = tab == index
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) Color(0xFF2A2420) else Color.Transparent)
                        .clickable { tab = index }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> RemoteScreen(vm)
                1 -> AiScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }
}
