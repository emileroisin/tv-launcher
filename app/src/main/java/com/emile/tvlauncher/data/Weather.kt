package com.emile.tvlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

const val WEATHER_CITY = "Lille"
private const val LATITUDE = 50.63
private const val LONGITUDE = 3.06

data class Weather(
    val temperature: Int,
    val label: String,
    val max: Int,
    val min: Int,
    val rainChance: Int,
)

/** Météo via Open-Meteo : gratuit, sans compte ni clé. */
suspend fun fetchWeather(): Weather? = withContext(Dispatchers.IO) {
    runCatching {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$LATITUDE&longitude=$LONGITUDE" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=Europe%2FParis&forecast_days=1"
        )
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        val text = try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
        val json = JSONObject(text)
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        Weather(
            temperature = current.getDouble("temperature_2m").roundToInt(),
            label = weatherLabel(current.getInt("weather_code")),
            max = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            min = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            rainChance = daily.getJSONArray("precipitation_probability_max").optInt(0, 0),
        )
    }.getOrNull()
}

private fun weatherLabel(code: Int): String = when (code) {
    0 -> "Ensoleillé"
    1, 2 -> "Éclaircies"
    3 -> "Couvert"
    45, 48 -> "Brouillard"
    in 51..57 -> "Bruine"
    in 61..67 -> "Pluie"
    in 71..77 -> "Neige"
    in 80..82 -> "Averses"
    85, 86 -> "Averses de neige"
    in 95..99 -> "Orage"
    else -> "Variable"
}
