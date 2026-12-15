package com.sharonZ.slowdown.ui.screen

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.ui.components.*
import com.sharonZ.slowdown.ui.theme.SlowDownDesign as DS
import com.sharonZ.slowdown.util.AppInfo
import com.sharonZ.slowdown.util.formatDuration
import com.sharonZ.slowdown.util.matches
import com.sharonZ.slowdown.viewmodel.AppDetailViewModel
import com.sharonZ.slowdown.viewmodel.sevenDayAverage

private enum class Mode(val title: Int, val description: Int) {
    TRACK(R.string.tracking_only_title, R.string.tracking_only_desc),
    GENTLE(R.string.gentle_reminder_title, R.string.gentle_reminder_desc),
    LIMIT(R.string.strict_limit_title, R.string.strict_limit_desc),
    BLOCK(R.string.completely_blocked_title, R.string.completely_blocked_desc)
}

private val MonitoredApp.mode: Mode get() = when {
    !isEnabled -> Mode.TRACK
    limitMode != "strict" -> Mode.GENTLE
    dailyLimitMinutes == null -> Mode.BLOCK
    else -> Mode.LIMIT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(viewModel: AppDetailViewModel, onNavigateBack: () -> Unit) {
    val monitored by viewModel.monitoredApp.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    val info by viewModel.appInfo.collectAsStateWithLifecycle()
    val usage by viewModel.todayUsage.collectAsStateWithLifecycle()
    val recent by viewModel.recentUsage.collectAsStateWithLifecycle()
    val installed by viewModel.installedApps.collectAsStateWithLifecycle()
    val global by viewModel.globalCooldownMinutes.collectAsStateWithLifecycle()
    val app = monitored
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.app_settings)) },
            navigationIcon = {
                IconButton(onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                }
            },
            windowInsets = WindowInsets(0.dp),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )
        if (app == null) {
            if (!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
            else EmptyState(stringResource(R.string.app_removed), stringResource(R.string.back), onClick = onNavigateBack)
            return@Column
        }
        if (failed) Text(stringResource(R.string.save_error), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Panel {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app.appName, info, 48.dp)
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(app.appName, style = MaterialTheme.typography.titleLarge)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ListDivider()
                    val ctx = LocalContext.current
                    MetricGroup(listOf(
                        stringResource(R.string.today_usage) to formatDuration(ctx, usage),
                        stringResource(R.string.weekly_average) to formatDuration(ctx, sevenDayAverage(recent))
                    ))
                }
            }
            item {
                SectionTitle(stringResource(R.string.restriction_mode))
                ModePicker(app) { mode, time ->
                    viewModel.updateRestrictionMode(mode != Mode.TRACK,
                        if (mode == Mode.LIMIT || mode == Mode.BLOCK) "strict" else "soft", time)
                }
            }
            if (app.isEnabled) {
                item {
                    SectionTitle(stringResource(R.string.other_settings))
                    Panel {
                        if (app.mode != Mode.BLOCK) {
                            Row(
                                Modifier.fillMaxWidth().toggleable(app.isVideoApp, role = Role.Switch,
                                    onValueChange = viewModel::updateVideoAppMode).padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DetailLabel(stringResource(R.string.video_mode),
                                    stringResource(if (app.isVideoApp) R.string.video_mode_enabled else R.string.video_mode_desc))
                                Switch(app.isVideoApp, onCheckedChange = null)
                            }
                            ListDivider()
                            CooldownSection(app.cooldownMinutes, global, viewModel::updateCooldownMinutes)
                            ListDivider()
                        }
                        RedirectSection(app, installed, viewModel::updateRedirectApp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.DetailLabel(title: String, description: String) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ModePicker(app: MonitoredApp, onChange: (Mode, Int?) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Mode?>(null) }
    Panel {
        Column(Modifier.selectableGroup()) {
            Mode.entries.forEach { mode ->
                val selected = app.mode == mode
                val accent = when (mode) {
                    Mode.BLOCK -> MaterialTheme.colorScheme.error
                    Mode.LIMIT -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
                val limit = app.dailyLimitMinutes
                Column(Modifier.background(if (selected) accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface)) {
                    Row(
                        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                            when (mode) {
                                Mode.TRACK, Mode.BLOCK -> onChange(mode, null)
                                Mode.GENTLE -> onChange(mode, limit)
                                Mode.LIMIT -> if (limit == null) editing = mode else onChange(mode, limit)
                            }
                        }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = accent))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(mode.title), style = MaterialTheme.typography.titleMedium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            val hint = when {
                                selected && mode == Mode.LIMIT && limit != null ->
                                    pluralStringResource(R.plurals.strict_limit_with_limit, limit, limit)
                                selected && mode == Mode.GENTLE && limit != null ->
                                    pluralStringResource(R.plurals.gentle_reminder_with_limit, limit, limit)
                                selected && mode == Mode.GENTLE -> stringResource(R.string.gentle_reminder_every_open)
                                else -> stringResource(mode.description)
                            }
                            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (selected && (mode == Mode.GENTLE || mode == Mode.LIMIT)) {
                        OutlinedButton(
                            { editing = mode }, Modifier.padding(start = 54.dp, end = 16.dp, bottom = 12.dp)
                                .heightIn(min = DS.touchTarget), shape = DS.field
                        ) {
                            Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (limit == null) stringResource(R.string.set_daily_limit)
                                else stringResource(R.string.edit_limit, formatDuration(LocalContext.current, limit)))
                        }
                    }
                }
                if (mode != Mode.BLOCK) ListDivider(54.dp)
            }
        }
    }
    editing?.let { mode ->
        TimeLimitPickerDialog(app.dailyLimitMinutes, mode == Mode.GENTLE, { editing = null }) {
            onChange(mode, it)
            editing = null
        }
    }
}

@Composable
internal fun TimeLimitPickerDialog(
    currentValue: Int?, allowNoLimit: Boolean, onDismiss: () -> Unit, onConfirm: (Int?) -> Unit
) {
    val presets = listOf(15, 30, 60, 120)
    var selected by rememberSaveable { mutableStateOf(currentValue ?: if (allowNoLimit) null else 30) }
    var custom by rememberSaveable { mutableStateOf(currentValue != null && currentValue !in presets) }
    var input by rememberSaveable { mutableStateOf((currentValue ?: 30).toString()) }
    val result = if (custom) input.toIntOrNull() else selected
    val valid = if (result == null) allowNoLimit && !custom else result in 1..1440
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_daily_limit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                if (allowNoLimit) {
                    RadioOption(stringResource(R.string.no_limit_remind_every_open), !custom && selected == null) {
                        selected = null
                        custom = false
                    }
                }
                presets.forEach { minutes ->
                    RadioOption(pluralStringResource(R.plurals.minutes_format, minutes, minutes),
                        !custom && selected == minutes) {
                        selected = minutes
                        custom = false
                    }
                }
                RadioOption(stringResource(R.string.custom), custom) { custom = true }
                if (custom) {
                    OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.enter_minutes)) }, isError = !valid,
                        supportingText = { Text(stringResource(R.string.input_range_error)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton({ if (valid) onConfirm(result) }, enabled = valid) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun RadioOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect)
        .heightIn(min = DS.touchTarget).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
private fun CooldownSection(current: Int?, global: Int, onChange: (Int?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        DetailLabel(stringResource(R.string.cooldown_time),
            if (current == null) stringResource(R.string.use_global_cooldown, global)
            else pluralStringResource(R.plurals.minutes_format, current, current))
        Icon(Icons.Rounded.ChevronRight, null)
    }
    if (open) {
        AlertDialog(onDismissRequest = { open = false }, title = { Text(stringResource(R.string.cooldown_time)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    RadioOption(stringResource(R.string.use_global_cooldown, global), current == null) {
                        onChange(null)
                        open = false
                    }
                    for (minutes in 1..30) {
                        RadioOption(pluralStringResource(R.plurals.minutes_format, minutes, minutes), minutes == current) {
                            onChange(minutes)
                            open = false
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun RedirectSection(app: MonitoredApp, installed: List<AppInfo>, onChange: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val target = installed.find { it.packageName == app.redirectPackage }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        DetailLabel(stringResource(R.string.redirect_app),
            target?.appName ?: app.redirectPackage ?: stringResource(R.string.no_redirect))
        Icon(Icons.Rounded.ChevronRight, null)
    }
    if (open) {
        var query by rememberSaveable { mutableStateOf("") }
        val filtered = remember(installed, query) {
            installed.filter { it.packageName != app.packageName && it.matches(query) }
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.select_redirect_app)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).selectableGroup()) {
                    item { SearchSection(query, { query = it }) }
                    item {
                        RadioOption(stringResource(R.string.no_redirect), app.redirectPackage == null) {
                            onChange(null)
                            open = false
                        }
                    }
                    items(filtered, key = { it.packageName }) { option ->
                        RadioOption(option.appName, option.packageName == app.redirectPackage) {
                            onChange(option.packageName)
                            open = false
                        }
                    }
                    if (filtered.isEmpty()) item { EmptyState(stringResource(R.string.no_apps_found)) }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
