package com.emile.tvlauncher.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.emile.tvlauncher.R
import com.emile.tvlauncher.data.AppEntry
import com.emile.tvlauncher.data.WEATHER_CITY
import com.emile.tvlauncher.data.Weather
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/* ---------- Palette et typographie "Cinéma" (maquette G2) ---------- */

val Cream = Color(0xFFF4EFE6)
val Gold = Color(0xFFF0C896)
val Ink = Color(0xFF0D0B0A)
val CreamMuted = Cream.copy(alpha = 0.6f)
val Hairline = Cream.copy(alpha = 0.16f)

val Serif = FontFamily(
    Font(R.font.cormorant_light, FontWeight.Light),
    Font(R.font.cormorant_light_italic, FontWeight.Light, FontStyle.Italic),
    Font(R.font.cormorant_regular, FontWeight.Normal),
)

private val TileShape = RoundedCornerShape(8.dp)

private fun Modifier.onMenuKey(action: () -> Unit) = onPreviewKeyEvent {
    if (it.key == Key.Menu && it.type == KeyEventType.KeyUp) {
        action()
        true
    } else {
        false
    }
}

/** Logo blanc en filigrane, ou l'initiale en serif si l'app n'a pas de logo détouré. */
@Composable
fun AppMark(app: AppEntry, size: Dp, alpha: Float) {
    val logo = app.logo
    if (logo != null) {
        Image(
            bitmap = logo,
            contentDescription = app.label,
            colorFilter = ColorFilter.tint(Cream.copy(alpha = alpha)),
            modifier = Modifier.size(size),
        )
    } else {
        Text(
            text = app.label.take(1).uppercase(),
            fontFamily = Serif,
            fontWeight = FontWeight.Normal,
            fontSize = (size.value * 0.62f).sp,
            color = Cream.copy(alpha = alpha),
        )
    }
}

/** Contenu "couleur" d'une app : sa bannière officielle, ou son icône sur fond sombre. */
@Composable
private fun AppColor(app: AppEntry, height: Dp) {
    val banner = app.banner
    val icon = app.icon
    when {
        banner != null -> Image(
            bitmap = banner,
            contentDescription = app.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        icon != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(bitmap = icon, contentDescription = app.label, modifier = Modifier.size(height * 0.62f))
        }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(app.label, fontSize = 16.sp, color = Cream)
        }
    }
}

/**
 * Tuile de l'accueil (maquette G2) : en filigrane au repos,
 * elle s'agrandit et prend ses vraies couleurs quand elle est sélectionnée.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FiligraneTile(
    app: AppEntry,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (focused) 196.dp else 96.dp, tween(220), label = "tile")
    val height = width * 9 / 16
    Surface(
        onClick = onClick,
        onLongClick = onOptions,
        modifier = modifier
            .then(if (focused) Modifier.shadow(24.dp, TileShape) else Modifier)
            .size(width, height)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onMenuKey(onOptions),
        shape = ClickableSurfaceDefaults.shape(shape = TileShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Cream.copy(alpha = 0.05f),
            focusedContainerColor = Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, Hairline), shape = TileShape),
            focusedBorder = Border.None,
        ),
    ) {
        if (focused) {
            AppColor(app, height)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppMark(app, size = height * 0.72f, alpha = 0.55f)
            }
        }
    }
}

/** Carte "récemment ouverte" : bannière, nom et ligne de contexte (maquette G4). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RecentCard(
    app: AppEntry,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(200.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onOptions,
            modifier = modifier
                .size(200.dp, 112.dp)
                .onFocusChanged { focused = it.isFocused }
                .onMenuKey(onOptions),
            shape = ClickableSurfaceDefaults.shape(shape = TileShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Ink, focusedContainerColor = Ink),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(border = BorderStroke(2.dp, Cream), shape = TileShape),
            ),
        ) { AppColor(app, 112.dp) }
        Text(
            app.label,
            fontSize = 14.sp,
            color = if (focused) Cream else Cream.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(subtitle, fontSize = 12.sp, color = Cream.copy(alpha = 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Ligne de la grille "Applications" : logo en filigrane + nom (maquette G4). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppRowTile(
    label: String,
    app: AppEntry?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onOptions: () -> Unit = {},
) {
    Surface(
        onClick = onClick,
        onLongClick = onOptions,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .onMenuKey(onOptions),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Cream.copy(alpha = 0.03f),
            contentColor = Cream,
            focusedContainerColor = Cream.copy(alpha = 0.1f),
            focusedContentColor = Cream,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, Hairline), shape = RoundedCornerShape(6.dp)),
            focusedBorder = Border(border = BorderStroke(1.dp, Gold), shape = RoundedCornerShape(6.dp)),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                if (app != null) {
                    AppMark(app, size = 26.dp, alpha = 0.6f)
                } else {
                    Text("+", fontFamily = Serif, fontSize = 22.sp, color = Cream.copy(alpha = 0.6f))
                }
            }
            Text(label, fontSize = 13.sp, color = Cream.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Petit bouton texte discret (Réglages). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QuietButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = CreamMuted,
            focusedContainerColor = Cream,
            focusedContentColor = Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

/* ---------- Heure, date, météo ---------- */

@Composable
fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(((60 - now.second).coerceAtLeast(1)) * 1000L)
        }
    }
    return now
}

private val DateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

fun greeting(now: LocalDateTime): String = when (now.hour) {
    in 5..11 -> "Bonjour"
    in 12..17 -> "Bon après-midi"
    in 18..22 -> "Bonsoir"
    else -> "Bonne nuit"
}

fun dateLabel(now: LocalDateTime): String = now.format(DateFormat)

fun weatherLabel(weather: Weather?): String =
    if (weather == null) WEATHER_CITY else "$WEATHER_CITY, ${weather.temperature}° ${weather.label.lowercase(Locale.FRENCH)}"

/** Heure façon générique de film : "20h42", le h en italique adouci. */
@Composable
fun CinemaClock(now: LocalDateTime, fontSizeSp: Int, modifier: Modifier = Modifier) {
    val text = buildAnnotatedString {
        append("%02d".format(now.hour))
        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = Cream.copy(alpha = 0.5f))) { append(" h ") }
        append("%02d".format(now.minute))
    }
    Text(
        text = text,
        fontFamily = Serif,
        fontWeight = FontWeight.Light,
        fontSize = fontSizeSp.sp,
        lineHeight = fontSizeSp.sp,
        color = Cream,
        modifier = modifier,
    )
}

@Composable
fun SectionTitle(title: String, hint: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, fontFamily = Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Light, fontSize = 28.sp, color = Cream)
        if (hint != null) Text(hint, fontSize = 12.sp, color = Cream.copy(alpha = 0.45f), modifier = Modifier.padding(bottom = 5.dp))
    }
}

@Composable
fun EmptyNote(text: String) {
    Text(text, fontSize = 14.sp, color = Cream.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}
