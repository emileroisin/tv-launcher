package com.emile.tvremote.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.emile.tvremote.RemoteViewModel
import com.emile.tvremote.ai.FilmIdea
import com.emile.tvremote.ai.NowPlaying
import com.emile.tvremote.ai.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private val Card = Color(0xFF171412)
private val CardLine = Color(0xFF2B2521)
private val Gold = Color(0xFFF0C896)
private val Soft = Color(0xFFB8AFA3)

private val QuickQuestions = listOf(
    "Qui est ce personnage ?",
    "Résume jusqu'ici, sans spoiler",
    "Qui joue dedans ?",
    "Trouve-moi un bon film pour ce soir",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScreen(vm: RemoteViewModel) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }

    // Lecture en cours sur la TV, rafraîchie toutes les 5 secondes tant que l'onglet est ouvert
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshNowPlaying()
            delay(5000)
        }
    }

    // Dictée vocale (reconnaissance vocale Google du téléphone)
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) vm.ask(text)
    }
    fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Pose ta question")
        runCatching { speech.launch(intent) }.onFailure { info = "Reconnaissance vocale indisponible : tape ta question" }
    }

    // Photo de l'écran de la TV, envoyée à Gemini avec la question
    val scope = rememberCoroutineScope()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var photoQuestion by remember { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingUri
        if (ok && uri != null) {
            scope.launch {
                val encoded = withContext(Dispatchers.IO) { encodeJpeg(context, uri) }
                if (encoded != null) vm.ask(photoQuestion, encoded) else info = "Photo illisible, réessaie"
            }
        }
    }
    fun takePhoto() {
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".photos", File(dir, "ecran.jpg"))
        pendingUri = uri
        photoQuestion = input
        input = ""
        runCatching { camera.launch(uri) }.onFailure { info = "Appareil photo indisponible" }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (vm.apiKey.isBlank() && vm.tvAiConfigured == false) {
            Note("L'IA n'est pas encore activée : ajoute la clé Google (Gemini) une fois dans l'onglet Réglages, elle sera enregistrée sur la TV pour tout le foyer.")
        }

        NowPlayingCard(vm.nowPlaying, vm.companionReachable, vm.nowPlayingArt)

        Button(
            onClick = {
                vm.pauseForQuestion()
                listen()
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Pause et poser une question", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }

        OutlinedButton(onClick = { vm.resumePlayback() }, modifier = Modifier.fillMaxWidth()) {
            Text("Reprendre la lecture")
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickQuestions.forEach { q ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, CardLine, RoundedCornerShape(50))
                        .clickable(enabled = !vm.aiBusy) { vm.ask(q) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) { Text(q, fontSize = 13.sp) }
            }
        }

        AnswerCard(vm)

        vm.ideas.forEach { idea ->
            IdeaCard(idea) {
                vm.openIdea(idea)
                info = "Ouverture de ${idea.platform} sur la TV. Le titre est prêt dans le clavier de la télécommande."
            }
        }

        info?.let { Text(it, fontSize = 13.sp, color = Soft) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ou tape ta question…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    vm.ask(input)
                    input = ""
                }),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    vm.ask(input)
                    input = ""
                },
                enabled = !vm.aiBusy,
                modifier = Modifier.height(56.dp),
            ) { Text("OK") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { listen() }, modifier = Modifier.weight(1f)) { Text("Dicter") }
            OutlinedButton(onClick = { takePhoto() }, modifier = Modifier.weight(1f)) { Text("Photo de l'écran") }
        }
        Text(
            "La photo sert pour les détails visuels : Netflix, Prime ou Canal+ bloquent les captures, " +
                "l'IA ne voit donc pas l'image du film autrement.",
            fontSize = 12.sp,
            color = Soft,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Note(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) { Text(text, fontSize = 14.sp) }
}

// Hauteur de la carte quand l'image du film est en fond, plafonnée pour ne pas manger l'écran
private val ArtCardHeight = 132.dp
private val ArtCardMaxHeight = 150.dp

@Composable
private fun NowPlayingCard(np: NowPlaying?, reachable: Boolean?, art: ImageBitmap?) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = ArtCardMaxHeight)
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, CardLine, RoundedCornerShape(14.dp))
    ) {
        // L'image du film en fond, sous un voile sombre pour que le texte reste lisible
        if (art != null && np != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.88f),
                            0.65f to Color.Black.copy(alpha = 0.6f),
                            1f to Color.Black.copy(alpha = 0.35f),
                        )
                    )
            )
        }
        NowPlayingText(np, reachable, tall = art != null && np != null)
    }
}

@Composable
private fun NowPlayingText(np: NowPlaying?, reachable: Boolean?, tall: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (tall) Modifier.height(ArtCardHeight) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, if (tall) Alignment.Bottom else Alignment.Top),
    ) {
        Text("En cours sur la TV", fontSize = 12.sp, color = Soft)
        when {
            reachable == false -> Text(
                "Le compagnon de TV Launcher ne répond pas. Il doit être installé et autorisé sur la TV (voir README).",
                fontSize = 13.sp,
            )
            np == null -> Text("Rien en lecture pour le moment", fontSize = 15.sp)
            else -> {
                Text(np.title, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 24.sp)
                val sub = listOf(np.subtitle, np.app).filter { it.isNotBlank() }.joinToString(" · ")
                val time = if (np.durationMs > 0) "${formatTime(np.positionMs)} sur ${formatTime(np.durationMs)}" else formatTime(np.positionMs)
                Text("$sub · $time${if (np.paused) " · en pause" else ""}", fontSize = 13.sp, color = Soft)
                if (np.durationMs > 0) {
                    val fraction = (np.positionMs.toFloat() / np.durationMs).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(2.dp).background(Color(0x26F4EFE6))) {
                        Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Gold))
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerCard(vm: RemoteViewModel) {
    if (!vm.aiBusy && vm.lastAnswer.isBlank() && vm.aiError == null) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, CardLine, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (vm.lastQuestion.isNotBlank()) {
            Text("« ${vm.lastQuestion} »", fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 19.sp)
            Box(Modifier.width(40.dp).height(1.dp).background(Gold))
        }
        when {
            vm.aiBusy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Gemini réfléchit…", fontSize = 14.sp, color = Soft)
            }
            vm.aiError != null -> Text(vm.aiError ?: "", fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
            else -> Text(vm.lastAnswer, fontSize = 15.sp, lineHeight = 22.sp)
        }
    }
}

@Composable
private fun IdeaCard(idea: FilmIdea, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, CardLine, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(idea.title, fontFamily = FontFamily.Serif, fontSize = 22.sp, modifier = Modifier.weight(1f))
            Text(
                idea.platform,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2A2420))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        val meta = listOf(idea.year, idea.duration).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotBlank()) Text(meta, fontSize = 13.sp, color = Soft)
        if (idea.why.isNotBlank()) Text(idea.why, fontSize = 14.sp)
        Text("Toucher pour l'ouvrir sur la TV", fontSize = 12.sp, color = Gold)
    }
}

/** Réduit la photo (1280 px max) et l'encode en JPEG base64 pour Gemini. */
private fun encodeJpeg(context: Context, uri: Uri): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 2560 || bounds.outHeight / sample > 2560) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val scale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height))
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
    } else {
        bitmap
    }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()
