package com.example.taipeibus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.attribution_app_license_desc
import taipeibus.composeapp.generated.resources.attribution_dialog_close
import taipeibus.composeapp.generated.resources.attribution_dialog_title
import taipeibus.composeapp.generated.resources.attribution_disclaimer_body
import taipeibus.composeapp.generated.resources.attribution_metro_desc
import taipeibus.composeapp.generated.resources.attribution_metro_title
import taipeibus.composeapp.generated.resources.attribution_new_taipei_bus_desc
import taipeibus.composeapp.generated.resources.attribution_new_taipei_bus_title
import taipeibus.composeapp.generated.resources.attribution_openfreemap_desc
import taipeibus.composeapp.generated.resources.attribution_osm_desc
import taipeibus.composeapp.generated.resources.attribution_section_map_data
import taipeibus.composeapp.generated.resources.attribution_section_oss
import taipeibus.composeapp.generated.resources.attribution_section_transit_data
import taipeibus.composeapp.generated.resources.attribution_style_desc
import taipeibus.composeapp.generated.resources.attribution_taipei_bus_desc
import taipeibus.composeapp.generated.resources.attribution_taipei_bus_title
import taipeibus.composeapp.generated.resources.attribution_version_format
import taipeibus.composeapp.generated.resources.attribution_youbike_desc
import taipeibus.composeapp.generated.resources.attribution_youbike_title
import taipeibus.composeapp.generated.resources.map_attribution_badge

/**
 * Compact, legally required map attribution badge rendered over the MapLibre canvas.
 * Tapping opens [AttributionAndLicensesDialog] with full OpenStreetMap ODbL 1.0,
 * Taipei City Open Data (OGD v1.0), trademark, and third-party software notices.
 */
@Composable
fun MapAttributionBadge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = stringResource(Res.string.map_attribution_badge),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun AttributionAndLicensesDialog(
    appVersionName: String,
    onDismiss: () -> Unit,
) {
    WebFullscreenOverlayGuard(active = true)

    val uriHandler = LocalUriHandler.current
    val openUrl: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(Res.string.attribution_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        Res.string.attribution_version_format,
                        appVersionName,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // Non-affiliation & as-is disclaimer
                Text(
                    text = stringResource(Res.string.attribution_disclaimer_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider()

                // Map & Geographic Data
                AttributionSectionTitle(stringResource(Res.string.attribution_section_map_data))

                AttributionEntry(
                    title = "OpenStreetMap (ODbL 1.0)",
                    description = stringResource(Res.string.attribution_osm_desc),
                    linkLabel = "openstreetmap.org/copyright",
                    onLinkClick = { openUrl("https://www.openstreetmap.org/copyright") },
                )

                AttributionEntry(
                    title = "OpenFreeMap & OpenMapTiles",
                    description = stringResource(Res.string.attribution_openfreemap_desc),
                    linkLabel = "openfreemap.org",
                    onLinkClick = { openUrl("https://openfreemap.org/") },
                )

                AttributionEntry(
                    title = "OSM Liberty & Maki Icons",
                    description = stringResource(Res.string.attribution_style_desc),
                    linkLabel = "github.com/maputnik/osm-liberty",
                    onLinkClick = { openUrl("https://github.com/maputnik/osm-liberty") },
                )

                HorizontalDivider()

                // Transit Data & Trademarks
                AttributionSectionTitle(stringResource(Res.string.attribution_section_transit_data))

                AttributionEntry(
                    title = stringResource(Res.string.attribution_taipei_bus_title),
                    description = stringResource(Res.string.attribution_taipei_bus_desc),
                    linkLabel = "data.gov.tw/license",
                    onLinkClick = { openUrl("https://data.gov.tw/license") },
                )

                AttributionEntry(
                    title = stringResource(Res.string.attribution_new_taipei_bus_title),
                    description = stringResource(Res.string.attribution_new_taipei_bus_desc),
                    linkLabel = "data.gov.tw/license",
                    onLinkClick = { openUrl("https://data.gov.tw/license") },
                )

                AttributionEntry(
                    title = stringResource(Res.string.attribution_youbike_title),
                    description = stringResource(Res.string.attribution_youbike_desc),
                )

                AttributionEntry(
                    title = stringResource(Res.string.attribution_metro_title),
                    description = stringResource(Res.string.attribution_metro_desc),
                )

                HorizontalDivider()

                // Open-Source Software Licenses
                AttributionSectionTitle(stringResource(Res.string.attribution_section_oss))

                AttributionEntry(
                    title = "TaipeiBus (Apache License 2.0)",
                    description = stringResource(Res.string.attribution_app_license_desc),
                    linkLabel = "github.com/CoinVeil4065852/TaipeiBus",
                    onLinkClick = { openUrl("https://github.com/CoinVeil4065852/TaipeiBus") },
                )

                AttributionEntry(
                    title = "MapLibre Native Android SDK (BSD-2-Clause)",
                    description = "Copyright © 2020–2026 MapLibre contributors. Copyright © 2014–2020 Mapbox. Provided \"AS IS\" without warranty under the BSD 2-Clause License.",
                    linkLabel = "github.com/maplibre/maplibre-native",
                    onLinkClick = { openUrl("https://github.com/maplibre/maplibre-native") },
                )

                AttributionEntry(
                    title = "MapLibre GL JS (BSD-3-Clause)",
                    description = "Copyright © 2020–2026 MapLibre contributors. Copyright © 2014–2020 Mapbox. Interactive WebGL vector map engine used by the web client.",
                    linkLabel = "github.com/maplibre/maplibre-gl-js",
                    onLinkClick = { openUrl("https://github.com/maplibre/maplibre-gl-js") },
                )

                AttributionEntry(
                    title = "Compose Multiplatform, AndroidX & Material Icons",
                    description = "Apache License 2.0 — JetBrains s.r.o. & Google LLC / Android Open Source Project.",
                )

                AttributionEntry(
                    title = "OkHttp & Square Wire",
                    description = "Apache License 2.0 — Block, Inc. / Square, Inc.",
                )

                AttributionEntry(
                    title = "Kotlin, Kotlinx Coroutines, Gson & Ktor",
                    description = "Apache License 2.0 — JetBrains s.r.o. & Google LLC. Backend logging via Logback (EPL 1.0 / LGPL 2.1).",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.attribution_dialog_close))
            }
        },
    )
}

@Composable
private fun AttributionSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun AttributionEntry(
    title: String,
    description: String,
    linkLabel: String? = null,
    onLinkClick: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!linkLabel.isNullOrBlank() && onLinkClick != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = linkLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    textDecoration = TextDecoration.Underline,
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(role = Role.Button, onClick = onLinkClick),
            )
        }
    }
}
