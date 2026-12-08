package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SelfHostedServerConfig
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun SelfHostedServerTabContent(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val savedUrl by SelfHostedServerConfig.customServerUrl.collectAsStateWithLifecycle()
    val useCustomTiles by SelfHostedServerConfig.useCustomTiles.collectAsStateWithLifecycle()
    val healthStatus by SelfHostedServerConfig.lastHealthStatus.collectAsStateWithLifecycle()

    var urlInput by remember(savedUrl) { mutableStateOf(savedUrl) }
    var tilesToggle by remember(useCustomTiles) { mutableStateOf(useCustomTiles) }
    var isTesting by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.2.dp,
                        if (savedUrl.isNotBlank()) AcidLime else ChromeOutline,
                        RoundedCornerShape(18.dp)
                    )
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Dns,
                            contentDescription = null,
                            tint = AcidLime,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Nuosavas kompiuterio serveris (Be limitų)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (savedUrl.isNotBlank()) {
                                    "Aktyvus: $savedUrl"
                                } else {
                                    "Šiuo metu naudojami viešieji OSM / OSRM serveriai"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (savedUrl.isNotBlank()) AcidLime else TextSecondary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it.take(180) },
                        label = { Text("Tavo kompiuterio serverio adresas (URL)") },
                        placeholder = { Text("pvz. http://192.168.1.50:8080 arba https://...trycloudflare.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_custom_server_url_input")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Krauti ir žemėlapio plyteles per kompiuterio talpyklą",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Kompiuterio SSD/HDD išsaugo plyteles 60 dienų greitam užkrovimui",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = tilesToggle,
                            onCheckedChange = {
                                tilesToggle = it
                                SelfHostedServerConfig.saveServerUrl(context, urlInput, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AsphaltBlack,
                                checkedTrackColor = AcidLime
                            )
                        )
                    }

                    healthStatus?.let { status ->
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (status.isOnline) SectorSafeGreen else AmberFlash,
                                    RoundedCornerShape(12.dp)
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (status.isOnline) Icons.Filled.CheckCircle else Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = if (status.isOnline) SectorSafeGreen else AmberFlash,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = status.messageLt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (status.isOnline) SectorSafeGreen else AmberFlash,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            enabled = !isTesting,
                            onClick = {
                                isTesting = true
                                SelfHostedServerConfig.saveServerUrl(context, urlInput, tilesToggle)
                                urlInput = SelfHostedServerConfig.customServerUrl.value
                                scope.launch {
                                    SelfHostedServerConfig.testConnection(urlInput)
                                    isTesting = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AcidLime,
                                contentColor = OnAcidLime
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_save_test_server_button")
                        ) {
                            Text(
                                text = if (isTesting) "Tikrinama..." else "Patikrinti ir išsaugoti",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        if (savedUrl.isNotBlank() || urlInput.isNotBlank()) {
                            OutlinedButton(
                                enabled = !isTesting,
                                onClick = {
                                    urlInput = ""
                                    SelfHostedServerConfig.saveServerUrl(context, "", tilesToggle)
                                    Toast.makeText(
                                        context,
                                        "Nustatyti viešieji OSM / OSRM serveriai",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("admin_reset_server_button")
                            ) {
                                Text("Atstatyti", color = RadarCrimson, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChromeOutline, RoundedCornerShape(18.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Paruošti serverio failai tavo kompiuteriui (/server aplankas)",
                        style = MaterialTheme.typography.titleSmall,
                        color = NitroCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Projekte jau sukurtas /server aplankas su visais failais: docker-compose.yml, nginx.conf ir PALEISTI_SERVERI_WINDOWS.bat. Tiesiog paleisk PALEISTI_SERVERI_WINDOWS.bat savo kompiuteryje (su įjungtu Docker Desktop) ir įklijuok parodytą adresą viršuje!",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    ServerFileCopyRow(
                        fileName = "server/PALEISTI_SERVERI_WINDOWS.bat",
                        description = "Vieno paspaudimo Windows paleidimo failas + Cloudflare Tunnel",
                        contentToCopy = WINDOWS_START_BAT_CONTENT
                    )
                    ServerFileCopyRow(
                        fileName = "server/docker-compose.yml",
                        description = "Lietuvos OSRM maršrutai + Overpass greičio limitai + Nginx šliuzas",
                        contentToCopy = DOCKER_COMPOSE_CONTENT
                    )
                    ServerFileCopyRow(
                        fileName = "server/nginx.conf",
                        description = "Vieningo prievado (8080) ir 10 GB žemėlapio plytelių talpyklos konfigūracija",
                        contentToCopy = NGINX_CONF_CONTENT
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerFileCopyRow(
    fileName: String,
    description: String,
    contentToCopy: String
) {
    val context = LocalContext.current
    Surface(
        color = CarbonElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ChromeOutline, RoundedCornerShape(12.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = AcidLime
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText(fileName, contentToCopy))
                    Toast.makeText(context, "Nukopijuota: $fileName", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Kopijuoti failą",
                    tint = NitroCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Kopijuoti", color = NitroCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private val WINDOWS_START_BAT_CONTENT = """
@echo off
chcp 65001 >nul
title TRASA - Nuosavas Lietuvos Zemelapiu ir Greicio Limitu Serveris
docker compose up -d
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /c:"IPv4"') do (
    for /f "tokens=* delims= " %%b in ("%%a") do (
        echo Namu Wi-Fi / LAN adresas: http://%%b:8080
    )
)
set /p TUNNEL="Ar paleisti nemokama Cloudflare HTTPS tuneli mobiliesiems duomenims? (T/N): "
if /i "%TUNNEL%"=="T" (
    docker run --rm cloudflare/cloudflared:latest tunnel --url http://host.docker.internal:8080
) else (
    pause
)
""".trimIndent()

private val DOCKER_COMPOSE_CONTENT = """
version: "3.9"
services:
  trasa-osrm:
    image: ghcr.io/project-osrm/osrm-backend:latest
    container_name: trasa-osrm
    restart: unless-stopped
    volumes:
      - ./data/osrm:/data
    entrypoint: /bin/sh -c
    command:
      - |
        set -e
        if [ ! -f /data/lithuania-latest.osm.pbf ]; then
          wget -O /data/lithuania-latest.osm.pbf https://download.geofabrik.de/europe/lithuania-latest.osm.pbf
        fi
        if [ ! -f /data/lithuania-latest.osrm.hsgr ] && [ ! -f /data/lithuania-latest.osrm.mldgr ]; then
          osrm-extract -p /opt/car.lua /data/lithuania-latest.osm.pbf
          osrm-partition /data/lithuania-latest.osrm
          osrm-customize /data/lithuania-latest.osrm
        fi
        exec osrm-routed --algorithm mld --max-matching-size 1000 /data/lithuania-latest.osrm

  trasa-overpass:
    image: wiktorn/overpass-api:latest
    container_name: trasa-overpass
    restart: unless-stopped
    environment:
      - OVERPASS_META=no
      - OVERPASS_MODE=init
      - OVERPASS_PLANET_URL=https://download.geofabrik.de/europe/lithuania-latest.osm.pbf
      - OVERPASS_RULES_LOAD=1
      - OVERPASS_FASTBOOT=true
      - OVERPASS_ALLOW_DUPLICATE_QUERIES=yes
      - OVERPASS_RATE_LIMIT=0
    volumes:
      - ./data/overpass:/db

  trasa-gateway:
    image: nginx:alpine
    container_name: trasa-gateway
    restart: unless-stopped
    ports:
      - "8080:8080"
    volumes:
      - ./nginx.conf:/etc/nginx/nginx.conf:ro
      - ./data/cache:/var/cache/nginx
    depends_on:
      - trasa-osrm
      - trasa-overpass
""".trimIndent()

private val NGINX_CONF_CONTENT = """
worker_processes auto;
events { worker_connections 2048; }
http {
    resolver 8.8.8.8 1.1.1.1 valid=300s;
    proxy_cache_path /var/cache/nginx/tiles levels=1:2 keys_zone=tiles_cache:64m max_size=10g inactive=60d use_temp_path=off;
    proxy_cache_path /var/cache/nginx/nominatim levels=1:2 keys_zone=nominatim_cache:16m max_size=512m inactive=14d use_temp_path=off;
    server {
        listen 8080;
        location = /health {
            default_type application/json;
            return 200 '{"status":"ok","service":"TRASA Self-Hosted Server","country":"LT","limits":"unlimited"}';
        }
        location /route/v1/ { proxy_pass http://trasa-osrm:5000/route/v1/; }
        location /nearest/v1/ { proxy_pass http://trasa-osrm:5000/nearest/v1/; }
        location = /api/interpreter {
            proxy_pass http://trasa-overpass:80/api/interpreter;
            proxy_intercept_errors on;
            error_page 502 503 504 = @overpass_fallback;
        }
        location @overpass_fallback {
            proxy_ssl_server_name on;
            proxy_pass https://overpass-api.de/api/interpreter;
        }
        location ~ ^/tiles/([0-9]+)/([0-9]+)/([0-9]+)\.png$ {
            proxy_cache tiles_cache;
            proxy_cache_valid 200 60d;
            proxy_ssl_server_name on;
            proxy_set_header Host tile.openstreetmap.org;
            proxy_pass https://tile.openstreetmap.org/$1/$2/$3.png;
        }
        location /nominatim/ {
            proxy_cache nominatim_cache;
            proxy_cache_valid 200 14d;
            proxy_ssl_server_name on;
            proxy_set_header Host nominatim.openstreetmap.org;
            rewrite ^/nominatim/(.*)$ /$1 break;
            proxy_pass https://nominatim.openstreetmap.org;
        }
    }
}
""".trimIndent()
