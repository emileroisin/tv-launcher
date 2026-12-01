package com.emile.tvremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emile.tvremote.RemoteViewModel

@Composable
fun SetupScreen(vm: RemoteViewModel) {
    val found by vm.discovery.found.collectAsState()
    var manualIp by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Associer la TV", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "La TV doit être allumée et sur le même Wi-Fi que ton téléphone. " +
                "Un code va s'afficher sur l'écran de la TV.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Recherche des TV sur le Wi-Fi…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        found.forEach { tv ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !vm.busy) { vm.startPairing(tv.host, tv.name) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(tv.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(tv.host, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Ou saisis l'adresse IP de la TV", fontWeight = FontWeight.SemiBold)
        Text(
            "Sur la TV : Paramètres > Réseau et Internet > ton Wi-Fi > Adresse IP.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = manualIp,
            onValueChange = { manualIp = it },
            label = { Text("Adresse IP (ex. 192.168.1.20)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.startPairing(manualIp, "") },
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (vm.busy) "Connexion…" else "Associer") }

        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun CodeScreen(vm: RemoteViewModel) {
    var code by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Code affiché sur la TV", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "Recopie les 6 caractères (chiffres et lettres A à F).",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = code,
            onValueChange = { v -> code = v.uppercase().filter { it in "0123456789ABCDEF" }.take(6) },
            label = { Text("Code") },
            singleLine = true,
            textStyle = MaterialTheme.typography.headlineMedium,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.submitCode(code) },
            enabled = !vm.busy && code.length == 6,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (vm.busy) "Vérification…" else "Valider") }
        TextButton(onClick = { vm.cancelPairing() }, enabled = !vm.busy) { Text("Annuler") }
        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
