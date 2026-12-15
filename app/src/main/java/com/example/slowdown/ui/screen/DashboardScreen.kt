package com.sharonZ.slowdown.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.ui.components.*
import com.sharonZ.slowdown.ui.theme.SlowDownDesign as DS
import com.sharonZ.slowdown.util.formatDuration
import com.sharonZ.slowdown.viewmodel.DashboardViewModel

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onNavigateToAppList: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val count by viewModel.todayCount.collectAsStateWithLifecycle()
    val rate by viewModel.todaySuccessRate.collectAsStateWithLifecycle()
    val topApps by viewModel.topApps.collectAsStateWithLifecycle()
    val serviceEnabled by viewModel.serviceEnabled.collectAsStateWithLifecycle()
    val permissions by viewModel.permissionState.collectAsStateWithLifecycle()
    val moments by viewModel.allTodayMoments.collectAsStateWithLifecycle()
    val average by viewModel.averageDecisionTime.collectAsStateWithLifecycle()
    val periods by viewModel.periodDistribution.collectAsStateWithLifecycle()
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    val ready = permissions.allRequiredPermissionsGranted
    val active = serviceEnabled && ready
    var expanded by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPermissions()
        onPauseOrDispose {}
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().toggleable(active, role = Role.Switch) {
                    if (it && !ready) onNavigateToSettings() else viewModel.setServiceEnabled(it)
                }.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (active) R.string.protection_active else R.string.protection_paused),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(if (active) R.string.guard_on_hint else R.string.guard_off_hint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(active, onCheckedChange = null)
            }
        }
        item {
            val loaded = usage
            val minutes = loaded?.minutes
            val total = if (minutes != null && permissions.usageStatsEnabled)
                formatDuration(LocalContext.current, minutes) else "–"
            val appCount = loaded?.appCount ?: 0
            val cue = when {
                !permissions.usageStatsEnabled -> stringResource(R.string.setup_required)
                appCount == 0 -> stringResource(R.string.add_apps)
                minutes == null -> stringResource(R.string.no_usage_today)
                else -> pluralStringResource(R.plurals.tracked_count, appCount, appCount)
            }
            val actionLabel = stringResource(if (appCount == 0) R.string.add_apps else R.string.today_usage)
            val breath = rememberMindfulBreath()

            Box(
                Modifier.fillMaxWidth().clickable(
                    onClickLabel = actionLabel,
                    role = Role.Button,
                    onClick = onNavigateToAppList
                ),
                contentAlignment = Alignment.Center
            ) {
                BreathingOrb(
                    size = 320.dp,
                    breathScale = breath.scale,
                    accent = MaterialTheme.colorScheme.primary
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(0.76f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(R.string.today_usage),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            total,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                cue,
                                modifier = Modifier.weight(1f, fill = false),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        if (!ready) {
            item {
                Surface(
                    onClick = onNavigateToSettings,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = DS.gutter, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer, shape = DS.button
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tune, null)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(stringResource(R.string.setup_required), style = MaterialTheme.typography.titleSmall)
                            Text(permissions.missingRequiredPermissions.map { stringResource(it) }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                }
            }
        }
        item {
            if (ready) Spacer(Modifier.height(12.dp))
            Panel {
                val metrics = listOf(
                    stringResource(R.string.intercepts) to count.toString(),
                    stringResource(R.string.success_rate) to if (rate.total > 0)
                        "${rate.successful * 100 / rate.total}%" else "–",
                    stringResource(R.string.decision_time) to (average?.let {
                        String.format(java.util.Locale.ROOT, "%.1f", it) + stringResource(R.string.seconds_short)
                    } ?: "–")
                )
                MetricGroup(metrics)
            }
        }
        item { SectionTitle(stringResource(R.string.moments_title)) }
        if (moments.isEmpty()) {
            item {
                Panel {
                    EmptyState(stringResource(if (usage?.appCount == 0) R.string.no_monitored else R.string.no_moments),
                        stringResource(if (usage?.appCount == 0) R.string.add_apps else R.string.view_all_apps),
                        onClick = onNavigateToAppList)
                }
            }
        } else {
            items(if (expanded) moments else moments.take(3), key = { it.id }) { moment ->
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Box(Modifier.padding(top = 6.dp).size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    Text(moment.timeString, Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(pluralStringResource(moment.messageResId, moment.actualWaitTime, moment.appName, moment.actualWaitTime),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (moments.size > 3) {
                item {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (expanded) R.string.collapse_moments else R.string.view_all_moments))
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                }
            }
        }
        if (periods.any { it.count > 0 }) {
            item {
                SectionTitle(stringResource(R.string.period_distribution_title))
                Panel {
                    val max = periods.maxOf { it.count }
                    periods.forEach { CountBar(stringResource(it.period.labelResId), it.count, max) }
                }
            }
        }
        if (topApps.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.most_intercepted))
                Panel {
                    val max = topApps.maxOf { it.count }
                    topApps.forEach { CountBar(it.appName, it.count, max) }
                    TextButton(onNavigateToAppList, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.view_all_apps))
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetricGroup(metrics: List<Pair<String, String>>) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
        val stacked = maxWidth.value / LocalDensity.current.fontScale < metrics.size * 90
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                metrics.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                metrics.forEachIndexed { index, (label, value) ->
                    if (index > 0) VerticalDivider(Modifier.height(32.dp))
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(value, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CountBar(label: String, count: Int, maximum: Int) {
    Column(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(pluralStringResource(R.plurals.period_count, count, count), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { count.toFloat() / maximum.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
    }
}
