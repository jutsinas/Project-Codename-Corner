package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ServerHealthStatus(
    val isOnline: Boolean,
    val latencyMs: Long,
    val messageLt: String
)

/**
 * Manages the user's self-hosted PC server URL (Docker OSRM + Overpass + Nginx Tile Cache)
 * with instant fallback to public servers if the PC server is offline or unconfigured.
 */
object SelfHostedServerConfig {
    private const val PREFS_NAME = "trasa_self_hosted_server_prefs"
    private const val KEY_SERVER_URL = "custom_server_url"
    private const val KEY_USE_CUSTOM_TILES = "use_custom_tiles"

    private val _customServerUrl = MutableStateFlow("")
    val customServerUrl: StateFlow<String> = _customServerUrl.asStateFlow()

    private val _useCustomTiles = MutableStateFlow(true)
    val useCustomTiles: StateFlow<Boolean> = _useCustomTiles.asStateFlow()

    private val _lastHealthStatus = MutableStateFlow<ServerHealthStatus?>(null)
    val lastHealthStatus: StateFlow<ServerHealthStatus?> = _lastHealthStatus.asStateFlow()

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _customServerUrl.value = normalizeBaseUrl(prefs.getString(KEY_SERVER_URL, "").orEmpty())
        _useCustomTiles.value = prefs.getBoolean(KEY_USE_CUSTOM_TILES, true)
    }

    fun saveServerUrl(context: Context, rawUrl: String, enableCustomTiles: Boolean = _useCustomTiles.value) {
        val normalized = normalizeBaseUrl(rawUrl)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SERVER_URL, normalized)
            .putBoolean(KEY_USE_CUSTOM_TILES, enableCustomTiles)
            .apply()
        _customServerUrl.value = normalized
        _useCustomTiles.value = enableCustomTiles
        if (normalized.isBlank()) {
            _lastHealthStatus.value = null
        }
    }

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun getOverpassEndpoints(): List<String> {
        val base = _customServerUrl.value
        val publicMirrors = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"
        )
        return if (base.isNotBlank()) {
            listOf("$base/api/interpreter") + publicMirrors
        } else {
            publicMirrors
        }
    }

    fun getOsrmBaseUrls(): List<String> {
        val base = _customServerUrl.value
        val publicOsrm = "https://router.project-osrm.org"
        return if (base.isNotBlank()) {
            listOf(base, publicOsrm)
        } else {
            listOf(publicOsrm)
        }
    }

    fun getNominatimBaseUrls(): List<String> {
        val base = _customServerUrl.value
        val publicNominatim = "https://nominatim.openstreetmap.org"
        return if (base.isNotBlank()) {
            listOf("$base/nominatim", publicNominatim)
        } else {
            listOf(publicNominatim)
        }
    }

    fun buildTileUrl(zoom: Int, x: Int, y: Int): String {
        val base = _customServerUrl.value
        return if (base.isNotBlank() && _useCustomTiles.value) {
            "$base/tiles/$zoom/$x/$y.png"
        } else {
            "https://tile.openstreetmap.org/$zoom/$x/$y.png"
        }
    }

    suspend fun testConnection(rawUrl: String): ServerHealthStatus = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(rawUrl)
        if (base.isBlank()) {
            val status = ServerHealthStatus(
                isOnline = false,
                latencyMs = 0L,
                messageLt = "Naudojami standartiniai viešieji OSM / OSRM serveriai."
            )
            _lastHealthStatus.value = status
            return@withContext status
        }

        val startNs = System.nanoTime()
        try {
            val req = Request.Builder()
                .url("$base/health")
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .build()
            probeClient.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    val status = ServerHealthStatus(
                        isOnline = true,
                        latencyMs = elapsedMs,
                        messageLt = String.format(
                            Locale.US,
                            "Prisijungta prie TRASA kompiuterio serverio (%d ms) • Limitų nėra",
                            elapsedMs
                        )
                    )
                    _lastHealthStatus.value = status
                    return@withContext status
                }
            }
        } catch (_: Exception) {
            // Fall through to check direct OSRM or Overpass port if user entered raw container port
        }

        val fallbackStartNs = System.nanoTime()
        try {
            val req = Request.Builder()
                .url("$base/route/v1/driving/25.2797,54.6872;25.2850,54.6900?overview=false")
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .build()
            probeClient.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - fallbackStartNs) / 1_000_000L).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    val status = ServerHealthStatus(
                        isOnline = true,
                        latencyMs = elapsedMs,
                        messageLt = String.format(
                            Locale.US,
                            "Prisijungta prie OSRM maršrutų serverio (%d ms)",
                            elapsedMs
                        )
                    )
                    _lastHealthStatus.value = status
                    return@withContext status
                }
            }
        } catch (e: Exception) {
            val status = ServerHealthStatus(
                isOnline = false,
                latencyMs = 0L,
                messageLt = "Serveris nepasiekiamas (${e.localizedMessage ?: "patikrinkite IP ir ugniasienę"}). Automatiškai naudojamas atsarginis ryšys."
            )
            _lastHealthStatus.value = status
            return@withContext status
        }

        val status = ServerHealthStatus(
            isOnline = false,
            latencyMs = 0L,
            messageLt = "Serveris neatsakė tinkamu formatu. Patikrinkite, ar veikia Docker konteineriai (prievadas 8080)."
        )
        _lastHealthStatus.value = status
        status
    }
}
