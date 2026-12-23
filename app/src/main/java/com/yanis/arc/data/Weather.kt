package com.yanis.arc.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/* ============================================================
   MÉTÉO RÉELLE — Open-Meteo (aucune clé API requise, gratuit)
   Position réelle si permission accordée, sinon Le Tampon (RE).
   ============================================================ */

@Immutable
data class WeatherNow(
    val city: String = "LE TAMPON",
    val tempC: Int = 0,
    val feelsC: Int = 0,
    val humidity: Int = 0,
    val windKmh: Int = 0,
    val code: Int = -1,
    val isDay: Boolean = true,
    val forecast: List<DayForecast> = emptyList(),
    val loaded: Boolean = false
) {
    val condition: String get() = wmoLabel(code)
    /** famille d'animation du fond météo */
    val kind: WeatherKind
        get() = when (code) {
            0, 1 -> WeatherKind.CLEAR
            2, 3, 45, 48 -> WeatherKind.CLOUD
            in 51..67, in 80..82 -> WeatherKind.RAIN
            in 71..77, 85, 86 -> WeatherKind.SNOW
            in 95..99 -> WeatherKind.STORM
            else -> WeatherKind.CLOUD
        }
}

enum class WeatherKind { CLEAR, CLOUD, RAIN, SNOW, STORM }

@Immutable
data class DayForecast(val day: String, val max: Int, val min: Int, val code: Int)

fun wmoLabel(c: Int): String = when (c) {
    0 -> "CIEL DÉGAGÉ"
    1 -> "PEU NUAGEUX"
    2 -> "NUAGES ÉPARS"
    3 -> "COUVERT"
    45, 48 -> "BROUILLARD"
    51, 53, 55 -> "BRUINE"
    56, 57 -> "BRUINE VERGLAÇANTE"
    61, 63, 65 -> "PLUIE"
    66, 67 -> "PLUIE VERGLAÇANTE"
    71, 73, 75 -> "NEIGE"
    77 -> "GRAINS DE NEIGE"
    80, 81, 82 -> "AVERSES"
    85, 86 -> "AVERSES DE NEIGE"
    95 -> "ORAGE"
    96, 99 -> "ORAGE GRÊLE"
    else -> "—"
}

/** Récupère la météo réelle, rafraîchie toutes les 15 min. */
@Composable
fun rememberWeather(): State<WeatherNow> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(WeatherNow()) }

    LaunchedEffect(Unit) {
        while (true) {
            val w = withContext(Dispatchers.IO) {
                val (lat, lon, name) = resolveLocation(ctx)
                runCatching { fetchWeather(lat, lon, name) }.getOrNull()
            }
            if (w != null) state.value = w
            delay(15 * 60 * 1000L)
        }
    }
    return state
}

private fun resolveLocation(ctx: Context): Triple<Double, Double, String> {
    val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    if (coarse || fine) {
        val loc = runCatching {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            // NETWORK_PROVIDER = COARSE ; GPS_PROVIDER = FINE
            val candidates = mutableListOf<String>()
            if (coarse) candidates += LocationManager.NETWORK_PROVIDER
            if (fine) candidates += LocationManager.GPS_PROVIDER
            candidates.firstNotNullOfOrNull { p -> lm.getLastKnownLocation(p) }
        }.getOrNull()
        if (loc != null) return Triple(loc.latitude, loc.longitude, cityName(ctx, loc.latitude, loc.longitude))
    }
    // repli : Le Tampon, La Réunion
    return Triple(-21.2783, 55.5153, "LE TAMPON")
}

/** Nom de la commune ; sinon la dernière connue si elle est proche ; sinon une mention honnête. Bloquant. */
private fun cityName(ctx: Context, lat: Double, lon: Double): String {
    val p = ctx.getSharedPreferences("yanis_city", Context.MODE_PRIVATE)
    @Suppress("DEPRECATION")
    val found = runCatching {
        android.location.Geocoder(ctx, java.util.Locale.FRANCE).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea }
    }.getOrNull()?.trim().orEmpty()
    if (found.isNotEmpty()) {
        p.edit().putString("name", found).putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()
        return found.uppercase(java.util.Locale.FRANCE)
    }
    return knownCity(p.getString("name", "").orEmpty(), p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble(), lat, lon)
}

/** La dernière commune n'est reprise qu'à moins de 15 km environ. Pur : testable. */
internal fun knownCity(name: String, lat0: Double, lon0: Double, lat: Double, lon: Double): String {
    val dy = (lat - lat0) * 111.0
    val dx = (lon - lon0) * 111.0 * kotlin.math.cos(Math.toRadians(lat))
    return if (name.isNotBlank() && dx * dx + dy * dy <= 225.0) name.uppercase(java.util.Locale.FRANCE) else "TA POSITION"
}

private fun fetchWeather(lat: Double, lon: Double, name: String): WeatherNow {
    val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=4"

    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000; readTimeout = 8000
        setRequestProperty("User-Agent", "YANIS/1.0")
    }
    val body = try {
        conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }

    val json = JSONObject(body)
    val cur = json.getJSONObject("current")
    val daily = json.getJSONObject("daily")

    val days = listOf("DIM", "LUN", "MAR", "MER", "JEU", "VEN", "SAM")
    val cal = java.util.Calendar.getInstance()
    val fc = mutableListOf<DayForecast>()
    val codes = daily.getJSONArray("weather_code")
    val maxs = daily.getJSONArray("temperature_2m_max")
    val mins = daily.getJSONArray("temperature_2m_min")
    for (i in 1 until minOf(4, codes.length())) {
        val c2 = cal.clone() as java.util.Calendar
        c2.add(java.util.Calendar.DAY_OF_YEAR, i)
        fc += DayForecast(
            day = days[c2.get(java.util.Calendar.DAY_OF_WEEK) - 1],
            max = maxs.getDouble(i).toInt(),
            min = mins.getDouble(i).toInt(),
            code = codes.getInt(i)
        )
    }

    return WeatherNow(
        city = name,
        tempC = cur.getDouble("temperature_2m").toInt(),
        feelsC = cur.getDouble("apparent_temperature").toInt(),
        humidity = cur.getInt("relative_humidity_2m"),
        windKmh = cur.getDouble("wind_speed_10m").toInt(),
        code = cur.getInt("weather_code"),
        isDay = cur.getInt("is_day") == 1,
        forecast = fc,
        loaded = true
    )
}
