package com.example.taipeibus.ui.youbike

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.theme.YouBikeElectricOrangeDark
import com.example.taipeibus.ui.theme.YouBikeElectricOrangeLight
import com.example.taipeibus.ui.theme.YouBikeNoSpaceIndigoDark
import com.example.taipeibus.ui.theme.YouBikeNoSpaceIndigoLight
import com.example.taipeibus.ui.theme.YouBikeSpaceTealDark
import com.example.taipeibus.ui.theme.YouBikeSpaceTealLight
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.cityNameTw
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.youbike_brand_badge
import taipeibus.composeapp.generated.resources.youbike_location_subtitle
import taipeibus.composeapp.generated.resources.youbike_metric_electric
import taipeibus.composeapp.generated.resources.youbike_metric_empty_spaces
import taipeibus.composeapp.generated.resources.youbike_metric_ordinary
import taipeibus.composeapp.generated.resources.youbike_station_footer_meta

@Composable
fun SelectedYouBikeStationCard(
    station: YouBikeStation,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tier = station.colorTier
    val isDark = isAppInDarkTheme()
    val tierBadgeColor = Color(tier.badgeArgb)
    val tierTextColor = Color(tier.contentTextArgb(isDark))

    BaseMapBottomDrawer(
        onDismiss = onDismiss,
        modifier = modifier,
        leadingBadge = {
            Surface(
                color = tierBadgeColor,
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.PedalBike,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(Res.string.youbike_brand_badge),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        },
        titleContent = {
            Text(
                text = station.nameTw,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    Res.string.youbike_location_subtitle,
                    station.cityNameTw(),
                    station.districtTw,
                    station.addressTw,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                YouBikeMetricBox(
                    title = stringResource(Res.string.youbike_metric_ordinary),
                    value = station.ordinaryBikes.toString(),
                    accentColor = tierTextColor,
                    icon = AppIcons.PedalBike,
                    modifier = Modifier.weight(1f),
                )
                YouBikeMetricBox(
                    title = stringResource(Res.string.youbike_metric_electric),
                    value = station.electricBikes.toString(),
                    accentColor = if (isDark) YouBikeElectricOrangeDark else YouBikeElectricOrangeLight,
                    icon = AppIcons.ElectricBolt,
                    modifier = Modifier.weight(1f),
                )
                YouBikeMetricBox(
                    title = stringResource(Res.string.youbike_metric_empty_spaces),
                    value = station.emptySpaces.toString(),
                    accentColor = if (station.emptySpaces > 0) {
                        if (isDark) YouBikeSpaceTealDark else YouBikeSpaceTealLight
                    } else {
                        if (isDark) YouBikeNoSpaceIndigoDark else YouBikeNoSpaceIndigoLight
                    },
                    icon = null,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tierTextColor.copy(alpha = if (isDark) 0.22f else 0.15f),
                    border = BorderStroke(1.dp, tierTextColor.copy(alpha = 0.65f)),
                ) {
                    Text(
                        text = stringResource(tier.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = tierTextColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Text(
                    text = stringResource(
                        Res.string.youbike_station_footer_meta,
                        station.totalSpaces,
                        station.updatedAt.substringAfter(' '),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun YouBikeMetricBox(
    title: String,
    value: String,
    accentColor: Color,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = if (isDark) 0.20f else 0.11f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isDark) 0.55f else 0.35f)),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = value,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
