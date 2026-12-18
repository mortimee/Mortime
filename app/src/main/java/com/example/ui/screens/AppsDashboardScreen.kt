package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.InstalledAppsRepository
import com.example.data.NetworkMode
import com.example.ui.AppFilterTab
import com.example.ui.AppNetworkItem
import com.example.ui.AppSortOrder
import com.example.ui.AppsUiState
import com.example.ui.components.AppDetailBottomSheet
import com.example.ui.components.AppNetworkCard
import com.example.ui.components.HeroCockpitCard

@Composable
fun AppsDashboardScreen(
    uiState: AppsUiState,
    appsRepository: InstalledAppsRepository,
    onToggleShield: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (AppFilterTab) -> Unit,
    onSortOrderSelected: (AppSortOrder) -> Unit,
    onSetAppMode: (AppNetworkItem, NetworkMode) -> Unit,
    onLaunchApp: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedDetailPkg by remember { mutableStateOf<String?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }

    val selectedDetailItem = remember(selectedDetailPkg, uiState.apps) {
        selectedDetailPkg?.let { pkg -> uiState.apps.firstOrNull { it.info.packageName == pkg } }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val useTwoColumns = maxWidth >= 680.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
        ) {
            if (uiState.isLoading && uiState.apps.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Scanning installed apps...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (useTwoColumns) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(span = { GridItemSpan(2) }) {
                        DashboardControlsHeader(
                            uiState = uiState,
                            showSortMenu = showSortMenu,
                            onToggleSortMenu = { showSortMenu = it },
                            onToggleShield = onToggleShield,
                            onSearchQueryChanged = onSearchQueryChanged,
                            onFilterSelected = onFilterSelected,
                            onSortOrderSelected = onSortOrderSelected,
                            onRefreshApps = onRefreshApps,
                            onDismissBanner = onDismissBanner,
                        )
                    }

                    if (uiState.apps.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            EmptyAppsState()
                        }
                    } else {
                        items(
                            items = uiState.apps,
                            key = { it.info.packageName },
                        ) { item ->
                            AppNetworkCard(
                                item = item,
                                appsRepository = appsRepository,
                                onSelectMode = { mode -> onSetAppMode(item, mode) },
                                onOpenDetails = { selectedDetailPkg = item.info.packageName },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "header") {
                        DashboardControlsHeader(
                            uiState = uiState,
                            showSortMenu = showSortMenu,
                            onToggleSortMenu = { showSortMenu = it },
                            onToggleShield = onToggleShield,
                            onSearchQueryChanged = onSearchQueryChanged,
                            onFilterSelected = onFilterSelected,
                            onSortOrderSelected = onSortOrderSelected,
                            onRefreshApps = onRefreshApps,
                            onDismissBanner = onDismissBanner,
                        )
                    }

                    if (uiState.apps.isEmpty()) {
                        item(key = "empty") {
                            EmptyAppsState()
                        }
                    } else {
                        items(
                            items = uiState.apps,
                            key = { it.info.packageName },
                        ) { item ->
                            AppNetworkCard(
                                item = item,
                                appsRepository = appsRepository,
                                onSelectMode = { mode -> onSetAppMode(item, mode) },
                                onOpenDetails = { selectedDetailPkg = item.info.packageName },
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedDetailItem != null) {
        AppDetailBottomSheet(
            item = selectedDetailItem,
            appsRepository = appsRepository,
            onSelectMode = { mode -> onSetAppMode(selectedDetailItem, mode) },
            onLaunchApp = { onLaunchApp(selectedDetailItem.info.packageName) },
            onDismiss = { selectedDetailPkg = null },
        )
    }
}

@Composable
private fun DashboardControlsHeader(
    uiState: AppsUiState,
    showSortMenu: Boolean,
    onToggleSortMenu: (Boolean) -> Unit,
    onToggleShield: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (AppFilterTab) -> Unit,
    onSortOrderSelected: (AppSortOrder) -> Unit,
    onRefreshApps: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HeroCockpitCard(
            uiState = uiState,
            onToggleShield = onToggleShield,
        )

        AnimatedVisibility(visible = uiState.statusBannerMessage != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Rule notice",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = uiState.statusBannerMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissBanner) {
                        Text("OK")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_apps_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search apps",
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChanged("") },
                            modifier = Modifier.testTag("clear_search_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("search_apps_input"),
            )

            Spacer(modifier = Modifier.width(8.dp))

            Box {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    IconButton(
                        onClick = { onToggleSortMenu(true) },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("sort_menu_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort and filter options",
                        )
                    }
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { onToggleSortMenu(false) },
                ) {
                    AppSortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (uiState.sortOrder == order) "• ${order.label}" else order.label,
                                )
                            },
                            onClick = {
                                onSortOrderSelected(order)
                                onToggleSortMenu(false)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Refresh App List") },
                        leadingIcon = {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                        },
                        onClick = {
                            onRefreshApps()
                            onToggleSortMenu(false)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(AppFilterTab.entries) { tab ->
                val countSuffix = when (tab) {
                    AppFilterTab.ALL -> " (${uiState.totalInstalledCount})"
                    AppFilterTab.USER_APPS -> " (${uiState.userAppsCount})"
                    AppFilterTab.SYSTEM_APPS -> " (${uiState.systemAppsCount})"
                    AppFilterTab.DEVICE_SERVICES -> " (${uiState.deviceServicesCount})"
                    AppFilterTab.WIFI_ONLY -> if (uiState.wifiOnlyCount > 0) " (${uiState.wifiOnlyCount})" else ""
                    AppFilterTab.MOBILE_ONLY -> if (uiState.mobileOnlyCount > 0) " (${uiState.mobileOnlyCount})" else ""
                    AppFilterTab.BLOCKED -> if (uiState.blockedCount > 0) " (${uiState.blockedCount})" else ""
                    AppFilterTab.AUTO -> ""
                }
                FilterChip(
                    selected = uiState.selectedFilter == tab,
                    onClick = { onFilterSelected(tab) },
                    label = {
                        Text(
                            text = "${tab.label}$countSuffix",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    modifier = Modifier.testTag("filter_chip_${tab.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun EmptyAppsState() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Default.WifiFind,
                contentDescription = "No apps matched",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.empty_apps_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.empty_apps_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
