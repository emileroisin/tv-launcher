package com.emile.tvremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emile.tvremote.RemoteViewModel
import com.emile.tvremote.ai.DEFAULT_MODEL

private val Soft = Color(0xFFB8AFA3)

@Composable
fun SettingsScreen(vm: RemoteViewModel) {
    var key by remember { mutableStateOf(vm.apiKey) }
    var model by remember { mutableStateOf(vm.model) }
    var onTv by remember { mutableStateOf(vm.showOnTv) }
    var showKey by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Intelligence artificielle", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Crée une clé gratuite sur Google AI Studio (aistudio.google.com, « Get API key ») puis colle-la ici. " +
                "Elle reste sur ce téléphone et n'est envoyée qu'à Google.",
            fontSize = 13.sp,
            color = Soft,
        )
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                saved = false
            },
            label = { Text("Clé API Google (Gemini)") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Masquer" else "Voir") } },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                saved = false
            },
            label = { Text("Modèle Gemini") },
            supportingText = { Text("Par défaut : $DEFAULT_MODEL. À changer seulement si Google le retire.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Afficher les réponses sur la TV", fontSize = 15.sp)
                Text("Par-dessus le film en pause", fontSize = 12.sp, color = Soft)
            }
            Switch(checked = onTv, onCheckedChange = {
                onTv = it
                saved = false
            })
        }
        Button(
            onClick = {
                vm.saveAiSettings(key, model, onTv)
                saved = true
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text(if (saved) "Enregistré" else "Enregistrer") }

        Spacer(Modifier.height(10.dp))
        Text("TV", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Associée : ${vm.tvName.ifBlank { "TV" }}", fontSize = 15.sp)
        OutlinedButton(onClick = { vm.forgetTv(resetIdentity = false) }, modifier = Modifier.fillMaxWidth()) {
            Text("Changer de TV / réassocier")
        }

        Spacer(Modifier.height(10.dp))
        Text("Activer le compagnon sur la TV (une seule fois)", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Pour que l'IA sache ce que tu regardes et puisse afficher ses réponses sur la TV, TV Launcher a besoin " +
                "de deux autorisations. Depuis un PC avec ADB connecté à la TV :",
            fontSize = 13.sp,
            color = Soft,
        )
        SelectionContainer {
            Text(
                "adb shell cmd notification allow_listener com.emile.tvlauncher/com.emile.tvlauncher.companion.NowPlayingService\n\n" +
                    "adb shell appops set com.emile.tvlauncher SYSTEM_ALERT_WINDOW allow",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
