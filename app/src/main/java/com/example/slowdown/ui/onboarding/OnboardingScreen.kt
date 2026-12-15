package com.sharonZ.slowdown.ui.onboarding

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.ui.theme.SlowDownDesign as DS
import com.sharonZ.slowdown.viewmodel.OnboardingViewModel
import com.sharonZ.slowdown.viewmodel.PermissionItem
import com.sharonZ.slowdown.viewmodel.PermissionPriority

/**
 * Onboarding Flow for SlowDown
 *
 * A 4-step guided setup experience:
 * 1. Welcome - Value proposition
 * 2. Permissions - Required system access
 * 3. App Selection - Choose apps to monitor
 * 4. Complete - Success and next steps
 */

// ========================================
// Main Onboarding Screen Container
// ========================================
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onComplete: () -> Unit
) {
    val currentStep by viewModel.currentStep.collectAsState()
    val permissionItems by viewModel.permissionItems.collectAsState()
    val availableApps by viewModel.availableApps.collectAsState()
    val selectedApps by viewModel.selectedApps.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.widthIn(max = DS.contentWidth).fillMaxSize()
        ) {
            // Progress Indicator
            OnboardingProgress(
                currentStep = currentStep,
                totalSteps = 4,
                modifier = Modifier.padding(
                    horizontal = DS.Spacing.screenHorizontal,
                    vertical = DS.Spacing.md
                )
            )

            // Step Content
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    if (targetState > initialState) {
                        slideInHorizontally { it } + fadeIn() togetherWith
                                slideOutHorizontally { -it } + fadeOut()
                    } else {
                        slideInHorizontally { -it } + fadeIn() togetherWith
                                slideOutHorizontally { it } + fadeOut()
                    }
                },
                modifier = Modifier.weight(1f),
                label = "onboarding_step"
            ) { step ->
                when (step) {
                    0 -> WelcomeStep(
                        onNext = { viewModel.nextStep() }
                    )
                    1 -> PermissionsStep(
                        permissionItems = permissionItems,
                        onRequestPermission = { viewModel.requestPermission(it) },
                        onRefresh = { viewModel.refreshPermissions() },
                        onNext = { viewModel.nextStep() },
                        onBack = { viewModel.previousStep() }
                    )
                    2 -> AppSelectionStep(
                        availableApps = availableApps,
                        selectedApps = selectedApps,
                        isLoading = isLoading,
                        onToggleApp = { viewModel.toggleAppSelection(it) },
                        onNext = {
                            viewModel.saveSelectedApps {
                                viewModel.nextStep()
                            }
                        },
                        onSkip = {
                            viewModel.clearSelectedApps()
                            viewModel.nextStep()
                        },
                        onBack = { viewModel.previousStep() }
                    )
                    3 -> CompleteStep(
                        selectedAppCount = selectedApps.size,
                        onComplete = {
                            viewModel.completeOnboarding(onComplete)
                        }
                    )
                }
            }
        }
    }
}

// ========================================
// Progress Indicator
// ========================================
@Composable
private fun OnboardingProgress(
    currentStep: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DS.Spacing.xs)
    ) {
        repeat(totalSteps) { index ->
            val isActive = index <= currentStep
            val progress = if (index < currentStep) 1f
                          else if (index == currentStep) 0.5f
                          else 0f

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isActive) 1f else 0f)
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                )
            }
        }
    }
}

// ========================================
// Step 1: Welcome
// ========================================
@Composable
private fun WelcomeStep(
    onNext: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "welcome_breathing")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(DS.Duration.breathingFull, easing = DS.Easing.breathing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(DS.Spacing.screenHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(DS.Spacing.md))

        // Hero Visual - Breathing Circle
        Box(
            modifier = Modifier
                .size(200.dp)
                .scale(scale),
            contentAlignment = Alignment.Center
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val containerColor = MaterialTheme.colorScheme.primaryContainer

            Canvas(modifier = Modifier.fillMaxSize()) {
                // Outer glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.2f),
                            Color.Transparent
                        ),
                        radius = size.minDimension / 1.5f
                    )
                )
                // Main circle
                drawCircle(
                    color = containerColor,
                    radius = size.minDimension / 3f
                )
                // Inner highlight
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.3f),
                            Color.Transparent
                        ),
                        radius = size.minDimension / 5f
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xxl))

        // Title
        Text(
            text = stringResource(R.string.onboarding_welcome_title),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(DS.Spacing.md))

        // Subtitle
        Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = DS.Spacing.lg)
        )

        Spacer(modifier = Modifier.height(DS.Spacing.xxl))

        // Value Props
        Column(
            verticalArrangement = Arrangement.spacedBy(DS.Spacing.md)
        ) {
            ValuePropItem(
                icon = Icons.Outlined.Timer,
                text = stringResource(R.string.onboarding_value_1)
            )
            ValuePropItem(
                icon = Icons.Outlined.Psychology,
                text = stringResource(R.string.onboarding_value_2)
            )
            ValuePropItem(
                icon = Icons.Outlined.TrendingUp,
                text = stringResource(R.string.onboarding_value_3)
            )
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xxl))

        // CTA Button
        Button(
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = DS.Size.buttonHeightLg),
            shape = DS.Shapes.buttonShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = stringResource(R.string.onboarding_get_started),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xxl))
    }
}

@Composable
private fun ValuePropItem(
    icon: ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DS.Spacing.md)
    ) {
        Box(
            modifier = Modifier
                .size(DS.Size.avatarSm)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(DS.Size.iconSm)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// ========================================
// Step 2: Permissions
// ========================================
@Composable
private fun PermissionsStep(
    permissionItems: List<PermissionItem>,
    onRequestPermission: (PermissionItem) -> Unit,
    onRefresh: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit
) {
    val allGranted = permissionItems.all { it.isGranted }
    val missingCritical = permissionItems.any {
        it.priority == PermissionPriority.CRITICAL && !it.isGranted
    }

    // Keep the header, permissions and actions in one scroll area on short screens.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DS.Spacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(DS.Spacing.sm)
    ) {
        item {
            Text(
                text = stringResource(R.string.onboarding_permissions_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(DS.Spacing.xs))
            Text(
                text = stringResource(R.string.onboarding_permissions_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(permissionItems, key = { it.id }) { item ->
            PermissionCard(item = item, onClick = {
                if (!item.isGranted) onRequestPermission(item)
            })
        }
        item {
            TextButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(DS.Size.iconSm))
                Spacer(Modifier.width(DS.Spacing.xs))
                Text(stringResource(R.string.onboarding_refresh_permissions))
            }
        }
        if (missingCritical) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = RoundedCornerShape(DS.Radius.md)
                ) {
                    Row(
                        Modifier.padding(DS.Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Info, null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(DS.Size.iconSm)
                        )
                        Spacer(Modifier.width(DS.Spacing.xs))
                        Text(
                            stringResource(R.string.onboarding_permissions_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DS.Spacing.md)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.weight(1f).heightIn(min = DS.Size.buttonHeight),
                    shape = DS.Shapes.buttonShape
                ) { Text(stringResource(R.string.back)) }
                Button(
                    onClick = onNext,
                    modifier = Modifier.weight(2f).heightIn(min = DS.Size.buttonHeight),
                    shape = DS.Shapes.buttonShape
                ) {
                    Text(stringResource(R.string.onboarding_continue), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (!allGranted) {
            item {
                TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.onboarding_skip_for_now),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(
    item: PermissionItem,
    onClick: () -> Unit
) {
    val backgroundColor = if (item.isGranted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    val borderColor = if (item.isGranted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !item.isGranted, onClick = onClick),
        shape = DS.Shapes.cardShape,
        colors = CardDefaults.cardColors(containerColor = backgroundColor),
        border = androidx.compose.foundation.BorderStroke(DS.Border.thin, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(DS.Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon
            Box(
                modifier = Modifier
                    .size(DS.Size.avatarMd)
                    .clip(CircleShape)
                    .background(
                        if (item.isGranted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isGranted) Icons.Default.Check else item.icon,
                    contentDescription = null,
                    tint = if (item.isGranted) MaterialTheme.colorScheme.onPrimary
                          else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DS.Size.iconMd)
                )
            }

            Spacer(modifier = Modifier.width(DS.Spacing.md))

            // Text - 使用资源 ID
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(item.titleResId),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(item.descriptionResId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Action
            if (!item.isGranted) {
                FilledTonalButton(
                    onClick = onClick,
                    shape = DS.Shapes.chipShape,
                    contentPadding = PaddingValues(horizontal = DS.Spacing.md, vertical = DS.Spacing.xs)
                ) {
                    Text(
                        text = stringResource(R.string.go_enable),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

// ========================================
// Step 3: App Selection
// ========================================
@Composable
private fun AppSelectionStep(
    availableApps: List<AppInfo>,
    selectedApps: Set<String>,
    isLoading: Boolean,
    onToggleApp: (String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit
) {
    val suggestedPackages = setOf(
        "com.zhiliaoapp.musically", "com.ss.android.ugc.aweme", "com.instagram.android",
        "com.twitter.android", "com.facebook.katana", "com.google.android.youtube"
    )
    val suggestedApps = availableApps.filter { it.packageName in suggestedPackages }
    val otherApps = availableApps.filter { it.packageName !in suggestedPackages }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DS.Spacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(DS.Spacing.sm)
    ) {
        item {
            Text(
                stringResource(R.string.onboarding_apps_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(DS.Spacing.xs))
            Text(
                stringResource(R.string.onboarding_apps_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (selectedApps.isNotEmpty()) {
                Spacer(Modifier.height(DS.Spacing.sm))
                Text(
                    stringResource(R.string.onboarding_apps_selected, selectedApps.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (isLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(DS.Spacing.xl), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (availableApps.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.no_available_apps),
                    modifier = Modifier.padding(vertical = DS.Spacing.md),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            if (suggestedApps.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.onboarding_suggested_apps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            items(suggestedApps, key = { it.packageName }) { app ->
                AppSelectionItem(app, app.packageName in selectedApps) { onToggleApp(app.packageName) }
            }
            if (otherApps.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.onboarding_other_apps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(otherApps, key = { it.packageName }) { app ->
                AppSelectionItem(app, app.packageName in selectedApps) { onToggleApp(app.packageName) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DS.Spacing.md)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.weight(1f).heightIn(min = DS.Size.buttonHeight),
                    shape = DS.Shapes.buttonShape
                ) { Text(stringResource(R.string.back)) }
                Button(
                    onClick = onNext,
                    modifier = Modifier.weight(2f).heightIn(min = DS.Size.buttonHeight),
                    shape = DS.Shapes.buttonShape,
                    enabled = selectedApps.isNotEmpty()
                ) {
                    Text(stringResource(R.string.onboarding_continue), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.onboarding_skip_for_now),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AppSelectionItem(
    app: AppInfo,
    isSelected: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DS.Radius.md))
            .toggleable(value = isSelected, role = Role.Checkbox, onValueChange = { onToggle() })
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else Color.Transparent
            )
            .padding(DS.Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // App initial
        Box(
            modifier = Modifier
                .size(DS.Size.avatarMd)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.appName.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Spacer(modifier = Modifier.width(DS.Spacing.md))

        Text(
            text = app.appName,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Checkbox(
            checked = isSelected,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

// ========================================
// Step 4: Complete
// ========================================
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CompleteStep(
    selectedAppCount: Int,
    onComplete: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "complete_celebration")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = DS.Easing.emphasized),
            repeatMode = RepeatMode.Reverse
        ),
        label = "complete_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(DS.Spacing.screenHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(DS.Spacing.md))

        // Success Icon
        Box(
            modifier = Modifier
                .size(100.dp)
                .scale(scale),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(DS.Spacing.lg))

        // Title
        Text(
            text = stringResource(R.string.onboarding_complete_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(DS.Spacing.sm))

        // Subtitle
        Text(
            text = stringResource(R.string.onboarding_complete_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(DS.Spacing.lg))

        // Summary Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = DS.Shapes.cardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier.padding(DS.Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DS.Spacing.xxl)
                ) {
                    SummaryItem(
                        value = selectedAppCount.toString(),
                        label = stringResource(R.string.onboarding_apps_monitored)
                    )
                    SummaryItem(
                        value = stringResource(R.string.onboarding_gentle_mode_short),
                        label = stringResource(R.string.onboarding_default_mode)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xl))

        // Next Steps Section
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(DS.Spacing.sm)
        ) {
            Text(
                text = stringResource(R.string.onboarding_next_steps),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )

            // Tip 1: Enable protection
            NextStepItem(
                icon = Icons.Outlined.Shield,
                title = stringResource(R.string.onboarding_tip_enable_protection),
                description = stringResource(R.string.onboarding_tip_enable_protection_desc),
                accentColor = MaterialTheme.colorScheme.primary
            )

            // Tip 2: Customize apps
            NextStepItem(
                icon = Icons.Outlined.Settings,
                title = stringResource(R.string.onboarding_tip_customize_apps),
                description = stringResource(R.string.onboarding_tip_customize_apps_desc),
                accentColor = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xl))

        // CTA Button
        Button(
            onClick = onComplete,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = DS.Size.buttonHeightLg),
            shape = DS.Shapes.buttonShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = stringResource(R.string.onboarding_start_journey),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(DS.Spacing.xl))
    }
}

@Composable
private fun NextStepItem(
    icon: ImageVector,
    title: String,
    description: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DS.Radius.md))
            .background(MaterialTheme.colorScheme.surface)
            .padding(DS.Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(DS.Size.avatarSm)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(DS.Size.iconSm)
            )
        }
        Spacer(modifier = Modifier.width(DS.Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryItem(
    value: String,
    label: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ========================================
// Data Classes
// ========================================
data class AppInfo(
    val packageName: String,
    val appName: String
)
