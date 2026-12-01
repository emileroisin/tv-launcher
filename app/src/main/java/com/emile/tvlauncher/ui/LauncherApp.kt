package com.emile.tvlauncher.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import com.emile.tvlauncher.BuildConfig
import com.emile.tvlauncher.LauncherViewModel
import com.emile.tvlauncher.data.AppEntry
import com.emile.tvlauncher.data.Wallpaper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val GRID_COLUMNS = 6

private sealed interface Cell {
    data class App(val app: AppEntry) : Cell
    data object Add : Cell
}

@Composable
fun LauncherApp(vm: LauncherViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val now = rememberNow()

    // Une "poignée" de focus par tuile, pour remettre le focus au bon endroit après une fenêtre
    val focusers = remember { mutableMapOf<String, FocusRequester>() }
    fun focuser(key: String) = focusers.getOrPut(key) { FocusRequester() }
    val firstHomeTile = remember { FocusRequester() }

    var dialog by remember { mutableStateOf<DialogSpec?>(null) }
    var focusedHomeApp by remember { mutableStateOf<AppEntry?>(null) }

    // Accès aux images pour les fonds d'écran
    val imagePermission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.loadWallpapers(advance = false)
    }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, imagePermission) == PackageManager.PERMISSION_GRANTED
        if (!granted && !vm.askedImagePermission) {
            vm.markImagePermissionAsked()
            permissionLauncher.launch(imagePermission)
        }
    }

    // À chaque ouverture : fond d'écran suivant ; à chaque retour : liste des apps à jour
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.loadWallpapers(advance = true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshApps() }

    // Premier focus sur la première app épinglée
    val hasApps = vm.apps.isNotEmpty()
    LaunchedEffect(hasApps) {
        if (hasApps) {
            delay(150)
            runCatching { firstHomeTile.requestFocus() }
        }
    }

    // Retour : si on est descendu, on remonte à l'accueil (sinon l'app se ferme normalement)
    BackHandler(enabled = scroll.value > 0 && dialog == null) {
        scope.launch {
            scroll.animateScrollTo(0)
            runCatching { firstHomeTile.requestFocus() }
        }
    }

    fun appOptions(app: AppEntry, onHome: Boolean, focusKey: String) = DialogSpec(
        title = app.label,
        returnFocusKey = focusKey,
        actions = listOf(
            (if (vm.isPinned(app.pkg)) "Retirer de l'accueil" else "Épingler sur l'accueil") to { vm.togglePin(app.pkg) },
            "Déplacer à gauche" to { vm.move(app.pkg, -1, onHome) },
            "Déplacer à droite" to { vm.move(app.pkg, 1, onHome) },
            "Masquer" to { vm.hide(app.pkg) },
            "Infos de l'app" to { vm.openAppInfo(app.pkg) },
        ),
    )

    fun recentOptions(app: AppEntry, focusKey: String) = DialogSpec(
        title = app.label,
        returnFocusKey = focusKey,
        actions = listOf(
            "Retirer de Récemment ouvertes" to { vm.removeRecent(app.pkg) },
            "Infos de l'app" to { vm.openAppInfo(app.pkg) },
        ),
    )

    fun addDialog(): DialogSpec {
        val hidden = vm.hiddenApps()
        return DialogSpec(
            title = "Ajouter une app",
            returnFocusKey = "add",
            message = if (hidden.isEmpty()) {
                "Toutes tes apps sont déjà affichées. Les nouvelles apps installées apparaissent automatiquement."
            } else {
                "Apps masquées :"
            },
            actions = hidden.map { app -> "Afficher ${app.label}" to { vm.unhide(app.pkg) } },
        )
    }

    fun settingsDialog() = DialogSpec(
        title = "Réglages",
        returnFocusKey = "settings",
        message = "Fonds d'écran trouvés : ${vm.wallpaperCount}. Dépose tes images dans le dossier " +
            "Download de la TV ou dans un dossier nommé TVLauncher. Version ${BuildConfig.VERSION_NAME}.",
        actions = listOf(
            "Fond d'écran suivant" to { vm.loadWallpapers(advance = true) },
            "Autoriser l'accès aux images" to { permissionLauncher.launch(imagePermission) },
            "Recharger les fonds d'écran" to { vm.loadWallpapers(advance = false) },
            "Paramètres de la TV" to { vm.openTvSettings() },
        ),
    )

    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            WallpaperLayer(vm.wallpaper)

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val screenHeight = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {

                    // ---------- Accueil (maquette G2), un écran de haut ----------
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(screenHeight)
                            .padding(horizontal = 48.dp, vertical = 28.dp)
                    ) {
                        // Bandeau du haut : salutation et date à gauche, météo et réglages à droite
                        Row(
                            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${greeting(now)} · ${dateLabel(now)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Light,
                                color = CreamMuted,
                                modifier = Modifier.weight(1f),
                            )
                            Text(weatherLabel(vm.weather), fontSize = 14.sp, fontWeight = FontWeight.Light, color = CreamMuted)
                            Spacer(Modifier.padding(start = 10.dp))
                            QuietButton("Réglages", modifier = Modifier.focusRequester(focuser("settings"))) {
                                dialog = settingsDialog()
                            }
                        }

                        // L'heure, au centre, façon générique
                        CinemaClock(
                            now = now,
                            fontSizeSp = 124,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 82.dp),
                        )

                        // Les apps épinglées en filigrane ; la sélectionnée prend ses couleurs
                        Column(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            val favorites = vm.favoriteApps()
                            if (favorites.isEmpty()) {
                                EmptyNote("Épingle tes apps préférées : descends, puis appui long (ou touche Menu) sur une app.")
                            }
                            Row(
                                modifier = Modifier.height(116.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                favorites.forEachIndexed { index, app ->
                                    key(app.pkg) {
                                        val focusKey = "home:${app.pkg}"
                                        FiligraneTile(
                                            app = app,
                                            modifier = Modifier
                                                .then(if (index == 0) Modifier.focusRequester(firstHomeTile) else Modifier)
                                                .focusRequester(focuser(focusKey)),
                                            onFocused = { focusedHomeApp = app },
                                            onClick = { vm.launch(app.pkg) },
                                            onOptions = { dialog = appOptions(app, onHome = true, focusKey = focusKey) },
                                        )
                                    }
                                }
                            }
                            val selected = focusedHomeApp?.takeIf { f -> favorites.any { it.pkg == f.pkg } }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.height(58.dp),
                            ) {
                                if (selected != null) {
                                    Text(
                                        selected.label,
                                        fontFamily = Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.Light,
                                        fontSize = 26.sp,
                                        color = Cream,
                                    )
                                    Text(vm.contextLine(selected.pkg), fontSize = 13.sp, fontWeight = FontWeight.Light, color = CreamMuted)
                                }
                            }
                        }
                    }

                    // ---------- En descendant (maquette G4) ----------
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Ink.copy(alpha = 0.94f))
                            .padding(horizontal = 56.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("↑  Accueil", fontSize = 13.sp, fontWeight = FontWeight.Light, color = Cream.copy(alpha = 0.5f), modifier = Modifier.weight(1f))
                            CinemaClock(now = now, fontSizeSp = 24)
                        }

                        SectionTitle("Récemment ouvertes", "Les apps reprennent là où tu t'étais arrêté")
                        val recents = vm.recentApps()
                        if (recents.isEmpty()) {
                            EmptyNote("Les apps que tu ouvres depuis le launcher apparaîtront ici.")
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(22.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            ) {
                                items(recents, key = { it.pkg }) { app ->
                                    val focusKey = "recent:${app.pkg}"
                                    RecentCard(
                                        app = app,
                                        subtitle = vm.contextLine(app.pkg),
                                        modifier = Modifier.focusRequester(focuser(focusKey)),
                                        onClick = { vm.launch(app.pkg) },
                                        onOptions = { dialog = recentOptions(app, focusKey) },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        SectionTitle("Applications", "Appui long ou touche Menu : épingler, déplacer, masquer")
                        val cells: List<Cell> = vm.visibleApps().map { Cell.App(it) } + Cell.Add
                        Column(
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            cells.chunked(GRID_COLUMNS).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    row.forEach { cell ->
                                        Box(Modifier.weight(1f)) {
                                            when (cell) {
                                                is Cell.App -> key(cell.app.pkg) {
                                                    val focusKey = "grid:${cell.app.pkg}"
                                                    AppRowTile(
                                                        label = cell.app.label,
                                                        app = cell.app,
                                                        modifier = Modifier.focusRequester(focuser(focusKey)),
                                                        onClick = { vm.launch(cell.app.pkg) },
                                                        onOptions = { dialog = appOptions(cell.app, onHome = false, focusKey = focusKey) },
                                                    )
                                                }
                                                Cell.Add -> AppRowTile(
                                                    label = "Ajouter une app",
                                                    app = null,
                                                    modifier = Modifier.focusRequester(focuser("add")),
                                                    onClick = { dialog = addDialog() },
                                                )
                                            }
                                        }
                                    }
                                    repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            dialog?.let { spec ->
                OptionsDialog(spec, Gold) {
                    dialog = null
                    scope.launch {
                        delay(120)
                        val target = spec.returnFocusKey?.let { focusers[it] }
                        val ok = target != null && runCatching { target.requestFocus() }.isSuccess
                        if (!ok) runCatching { firstHomeTile.requestFocus() }
                    }
                }
            }
        }
    }
}

/** Fond d'écran plein écran + vignettage façon cinéma, dosé selon la luminosité de l'image. */
@Composable
private fun WallpaperLayer(wallpaper: Wallpaper?) {
    Crossfade(targetState = wallpaper, label = "wallpaper") { wp ->
        if (wp != null) {
            Image(
                bitmap = wp.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xFF191512), Color(0xFF4A3528), Color(0xFF8A5A3C)))
                )
            )
        }
    }
    val lum = (wallpaper?.luminance ?: 0.35f).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val vignette = Brush.radialGradient(
                    0.45f to Color.Transparent,
                    1f to Color.Black.copy(alpha = (0.7f + lum * 0.2f).coerceAtMost(0.92f)),
                    center = Offset(size.width * 0.5f, size.height * 0.4f),
                    radius = size.maxDimension * 0.75f,
                )
                val bottom = Brush.verticalGradient(
                    0.45f to Color.Transparent,
                    1f to Color.Black.copy(alpha = (0.75f + lum * 0.15f).coerceAtMost(0.92f)),
                )
                onDrawBehind {
                    drawRect(vignette)
                    drawRect(bottom)
                }
            }
    )
}
