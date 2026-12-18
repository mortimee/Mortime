package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppsRepository
import com.example.data.NetworkMode
import com.example.ui.AppNetworkItem
import com.example.ui.theme.LocalNetSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppIconThumbnail(
    packageName: String,
    appName: String,
    appsRepository: InstalledAppsRepository,
    modifier: Modifier = Modifier,
) {
    val iconBitmap by produceState<ImageBitmap?>(initialValue = null, packageName) {
        value = withContext(Dispatchers.IO) {
            appsRepository.getAppIconBitmap(packageName)
        }
    }

    Box(
        modifier = modifier
            .size(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = iconBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "$appName icon",
                modifier = Modifier.size(46.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Default.Apps,
                contentDescription = "$appName icon",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
fun AppNetworkCard(
    item: AppNetworkItem,
    appsRepository: InstalledAppsRepository,
    onSelectMode: (NetworkMode) -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalNetSwitchColors.current
    val modeAccent = when (item.mode) {
        NetworkMode.AUTO -> MaterialTheme.colorScheme.onSurfaceVariant
        NetworkMode.WIFI_ONLY -> semantic.wifiAccent
        NetworkMode.MOBILE_ONLY -> semantic.mobileAccent
        NetworkMode.BLOCKED -> semantic.blockedAccent
    }
    val borderColor by animateColorAsState(
        targetValue = when (item.mode) {
            NetworkMode.AUTO -> MaterialTheme.colorScheme.outlineVariant
            NetworkMode.WIFI_ONLY -> semantic.wifiAccent.copy(alpha = 0.55f)
            NetworkMode.MOBILE_ONLY -> semantic.mobileAccent.copy(alpha = 0.55f)
            NetworkMode.BLOCKED -> semantic.blockedAccent.copy(alpha = 0.55f)
        },
        label = "cardBorder",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_card_${item.info.packageName}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenDetails)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconThumbnail(
                    packageName = item.info.packageName,
                    appName = item.info.appName,
                    appsRepository = appsRepository,
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.info.appName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.info.isSamsungApp || item.info.isDeviceService || item.info.isSystemApp) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (item.info.isSamsungApp) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else if (item.info.isDeviceService) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Text(
                                    text = when {
                                        item.info.isSamsungApp -> "One UI"
                                        item.info.isDeviceService -> "Service"
                                        else -> "System"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        item.info.isSamsungApp -> MaterialTheme.colorScheme.onPrimaryContainer
                                        item.info.isDeviceService -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(modeAccent),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.effectiveStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.mode == NetworkMode.AUTO) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                modeAccent
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatBytesCompact(item.info.totalBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = item.info.category.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Instant 4-way network selector without opening Settings
            NetworkModeSegmentedBar(
                selectedMode = item.mode,
                packageName = item.info.packageName,
                onSelectMode = onSelectMode,
            )
        }
    }
}

@Composable
fun NetworkModeSegmentedBar(
    selectedMode: NetworkMode,
    packageName: String,
    onSelectMode: (NetworkMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalNetSwitchColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModePillButton(
            label = "Auto",
            icon = Icons.Default.AutoAwesome,
            selected = selectedMode == NetworkMode.AUTO,
            accentColor = semantic.autoAccent,
            containerColor = semantic.autoContainer,
            testTag = "mode_auto_$packageName",
            onClick = { onSelectMode(NetworkMode.AUTO) },
            modifier = Modifier.weight(1f),
        )
        ModePillButton(
            label = "Wi-Fi",
            icon = Icons.Default.Wifi,
            selected = selectedMode == NetworkMode.WIFI_ONLY,
            accentColor = semantic.wifiAccent,
            containerColor = semantic.wifiContainer,
            testTag = "mode_wifi_$packageName",
            onClick = { onSelectMode(NetworkMode.WIFI_ONLY) },
            modifier = Modifier.weight(1f),
        )
        ModePillButton(
            label = "Mobile",
            icon = Icons.Default.SignalCellularAlt,
            selected = selectedMode == NetworkMode.MOBILE_ONLY,
            accentColor = semantic.mobileAccent,
            containerColor = semantic.mobileContainer,
            testTag = "mode_mobile_$packageName",
            onClick = { onSelectMode(NetworkMode.MOBILE_ONLY) },
            modifier = Modifier.weight(1f),
        )
        ModePillButton(
            label = "Off",
            icon = Icons.Default.Block,
            selected = selectedMode == NetworkMode.BLOCKED,
            accentColor = semantic.blockedAccent,
            containerColor = semantic.blockedContainer,
            testTag = "mode_blocked_$packageName",
            onClick = { onSelectMode(NetworkMode.BLOCKED) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModePillButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) containerColor else Color.Transparent,
        label = "pillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillFg",
    )

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .then(
                if (selected) {
                    Modifier.border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(9.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}
