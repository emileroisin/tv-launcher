package com.emile.tvlauncher.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.palette.graphics.Palette

val DefaultAccent = Color(0xFFF0A46B)

/** Un fond d'écran prêt à afficher, avec sa couleur d'accent et sa luminosité moyenne (0 à 1). */
data class Wallpaper(
    val image: ImageBitmap,
    val accent: Color,
    val luminance: Float,
)

/**
 * Cherche les images dans un dossier "TVLauncher" (n'importe où) ou dans "Download".
 * Les apps d'envoi de fichiers vers la TV déposent en général les images dans Download.
 */
fun queryWallpapers(context: Context): List<Uri> {
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Images.Media._ID)
    val selection =
        "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
    val args = arrayOf("%TVLauncher%", "Download/%")
    val result = mutableListOf<Uri>()
    try {
        context.contentResolver.query(
            collection, projection, selection, args,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            while (cursor.moveToNext()) {
                result += ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
            }
        }
    } catch (e: SecurityException) {
        // Pas encore d'autorisation d'accès aux images : on garde le fond par défaut
    }
    return result
}

fun loadWallpaper(context: Context, uri: Uri): Wallpaper? = runCatching {
    val raw = context.contentResolver.loadThumbnail(uri, Size(1920, 1080), null)
    val bitmap = if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) else raw

    val palette = Palette.from(bitmap).generate()
    val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch
    val accent = swatch?.let { Color(it.rgb) } ?: DefaultAccent

    val small = Bitmap.createScaledBitmap(bitmap, 32, 18, true)
    var sum = 0f
    for (x in 0 until small.width) {
        for (y in 0 until small.height) {
            val p = small.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            sum += (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        }
    }
    Wallpaper(bitmap.asImageBitmap(), accent, sum / (small.width * small.height))
}.getOrNull()
