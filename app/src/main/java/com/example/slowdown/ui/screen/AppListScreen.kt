package com.sharonZ.slowdown.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.ui.components.*
import com.sharonZ.slowdown.ui.theme.SlowDownDesign as DS
import com.sharonZ.slowdown.util.*
import com.sharonZ.slowdown.viewmodel.AppListViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppListScreen(viewModel: AppListViewModel, onNavigateToAppDetail: (String) -> Unit) {
    val installed by viewModel.installedApps.collectAsStateWithLifecycle()
    val monitored by viewModel.monitoredApps.collectAsStateWithLifecycle()
    val loading by viewModel.isLoading.collectAsStateWithLifecycle()
    val usage by viewModel.usageMap.collectAsStateWithLifecycle()
    val saveError by viewModel.saveError.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val tracked = remember(monitored) { monitored.associateBy { it.packageName } }
    val (selected, available) = remember(installed, tracked, query) {
        val byPackage = installed.associateBy { it.packageName }
        // 已卸载的应用仍允许从监控列表移除。
        tracked.values.map { byPackage[it.packageName] ?: AppInfo(it.packageName, it.appName, null) }
            .filter { it.matches(query) }.sortedBy { it.appName.lowercase() } to
            installed.filter { it.packageName !in tracked && it.matches(query) }
    }
    BackHandler(query.isNotEmpty()) {
        query = ""
        focus.clearFocus()
    }
    var previousQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (previousQuery != query) list.scrollToItem(0)
        previousQuery = query
    }
    val snackbar = remember { SnackbarHostState() }
    val errorText = stringResource(R.string.save_error)
    LaunchedEffect(saveError) {
        if (saveError) {
            snackbar.showSnackbar(errorText)
            viewModel.dismissError()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column {
            if (!WindowInsets.isImeVisible) PageTitle(stringResource(R.string.nav_apps))
            SearchSection(query, { query = it }, Modifier.padding(horizontal = DS.gutter, vertical = 4.dp))
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                when {
                    loading -> item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() } }
                    selected.isEmpty() && available.isEmpty() -> item {
                        if (query.isNotBlank()) EmptyState(stringResource(R.string.no_apps_found),
                            stringResource(R.string.clear_search)) { query = "" }
                        else EmptyState(stringResource(R.string.no_available_apps),
                            stringResource(R.string.retry), onClick = viewModel::loadInstalledApps)
                    }
                    else -> {
                        if (selected.isNotEmpty()) {
                            item { SectionTitle(stringResource(R.string.protected_apps_count, selected.size)) }
                            items(selected, key = { it.packageName }) { app ->
                                val config = tracked.getValue(app.packageName)
                                Panel(Modifier.padding(bottom = 8.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Row(Modifier.weight(1f).clickable(role = Role.Button) {
                                            focus.clearFocus()
                                            onNavigateToAppDetail(app.packageName)
                                        }.padding(start = 14.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            AppIcon(app.appName, app)
                                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                                Text(app.appName, style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(modeSummary(config, usage[app.packageName] ?: 0),
                                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        VerticalDivider(Modifier.height(24.dp))
                                        IconButton({ removing = app.packageName }, Modifier.size(DS.touchTarget)) {
                                            Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.remove_app, app.appName),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        if (available.isNotEmpty()) {
                            item {
                                SectionTitle(stringResource(R.string.available_apps_count, available.size),
                                    if (monitored.isEmpty()) stringResource(R.string.tap_to_monitor) else null)
                            }
                            items(available, key = { it.packageName }) { app ->
                                val add = stringResource(R.string.add)
                                Row(
                                    Modifier.fillMaxWidth().clickable(onClickLabel = add, role = Role.Button) {
                                        viewModel.toggleApp(app, false)
                                    }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIcon(app.appName, app, 36.dp)
                                    Text(app.appName, Modifier.weight(1f).padding(horizontal = 14.dp),
                                        style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Icon(Icons.Rounded.AddCircleOutline, null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    removing?.let { pkg -> tracked[pkg] }?.let { app ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.remove_protection)) },
            text = { Text(stringResource(R.string.remove_protection_confirm, app.appName)) },
            confirmButton = {
                TextButton({
                    viewModel.toggleApp(AppInfo(app.packageName, app.appName, null), true)
                    removing = null
                }) { Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun modeSummary(app: MonitoredApp, used: Int): String {
    val mode = when {
        !app.isEnabled -> R.string.tracking_only
        app.limitMode == "strict" && app.dailyLimitMinutes == null -> R.string.completely_blocked_simple
        app.limitMode == "strict" -> R.string.strict_mode
        else -> R.string.gentle_mode
    }
    val context = LocalContext.current
    val limit = app.dailyLimitMinutes?.let { " / " + formatDuration(context, it) }.orEmpty()
    return stringResource(mode) + " · " + formatDuration(context, used) + limit
}
