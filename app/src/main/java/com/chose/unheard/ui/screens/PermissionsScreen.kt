package com.chose.unheard.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.components.ArrowUpRightVector
import com.chose.unheard.ui.components.CheckmarkVector
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.brutalistHardShadow
import com.chose.unheard.ui.theme.LocalUnheardTokens

private fun checkBatteryUnrestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun checkNotificationsGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}

@SuppressLint("BatteryLife")
private fun launchBatteryOptimizationDialog(context: Context) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { context.startActivity(direct) }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }
}

/**
 * Screen 3 — Permisos de Android (based faithfully on Permisos/{Material, Simple, Neo-brutalista}.jpeg).
 * Requests ONLY real streaming permissions (NO local audio storage):
 * - Unrestricted background playback (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
 * - Media notifications (POST_NOTIFICATIONS on Android 13+)
 */
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current

    var batteryGranted by remember { mutableStateOf(checkBatteryUnrestricted(context)) }
    var notificationsGranted by remember { mutableStateOf(checkNotificationsGranted(context)) }
    var askedNotifOnce by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted || checkNotificationsGranted(context)
        if (!notificationsGranted && askedNotifOnce) {
            openAppNotificationSettings(context)
        }
        askedNotifOnce = true
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryGranted = checkBatteryUnrestricted(context)
                notificationsGranted = checkNotificationsGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background) // Strictly clean solid background (no shader)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        Column {
            ThemedBackButton(onClick = onBack)

            Spacer(Modifier.height(20.dp))

            Text(
                text = tokens.formatHeading(strings.permsTitle),
                style = MaterialTheme.typography.displayMedium,
                color = tokens.textPrimary,
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = "${strings.permsSubtitleLine1}\n${strings.permsSubtitleLine2}",
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.textSecondary,
            )

            Spacer(Modifier.height(26.dp))

            ThemedCard(
                selected = tokens.style == AppThemeStyle.SIMPLE,
                contentPadding = PaddingValues(20.dp)
            ) {
                ThemedSectionBadge(text = strings.permsSectionEssential)

                Spacer(Modifier.height(16.dp))

                PermissionActionRow(
                    title = strings.permBatteryTitle,
                    subtitle = strings.permBatteryDesc,
                    isGranted = batteryGranted,
                    iconType = PermissionGlyphType.MUSIC_NOTE,
                    onClick = {
                        if (!batteryGranted) {
                            launchBatteryOptimizationDialog(context)
                        }
                    }
                )

                Spacer(Modifier.height(18.dp))

                HorizontalDivider(
                    thickness = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                    color = if (tokens.style == AppThemeStyle.BRUTALISTA) Color.White else tokens.borderSubtle
                )

                Spacer(Modifier.height(18.dp))

                ThemedSectionBadge(text = strings.permsSectionOptional)

                Spacer(Modifier.height(16.dp))

                PermissionActionRow(
                    title = strings.permNotificationsTitle,
                    subtitle = strings.permNotificationsDesc,
                    isGranted = notificationsGranted,
                    iconType = PermissionGlyphType.BELL,
                    onClick = {
                        if (!notificationsGranted) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotifOnce) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openAppNotificationSettings(context)
                            }
                        }
                    }
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 8.dp)
        ) {
            ThemedPrimaryButton(
                text = strings.btnContinue,
                onClick = onContinue
            )
            ThemedSecondaryButton(
                text = strings.btnConfigureLater,
                onClick = onContinue
            )
        }
    }
}

private enum class PermissionGlyphType {
    MUSIC_NOTE,
    BELL,
}

@Composable
private fun PermissionActionRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    iconType: PermissionGlyphType,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val showLeadingIcon = tokens.style != AppThemeStyle.SIMPLE

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        if (showLeadingIcon) {
            when (iconType) {
                PermissionGlyphType.MUSIC_NOTE -> MusicNoteVector(color = tokens.textSecondary)
                PermissionGlyphType.BELL -> BellVector(color = tokens.textSecondary)
            }
            Spacer(Modifier.width(14.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = tokens.formatHeading(title),
                style = MaterialTheme.typography.titleLarge,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
        }

        if (isBrutal) {
            Box(
                modifier = Modifier
                    .padding(end = 3.dp, bottom = 3.dp)
                    .brutalistHardShadow(enabled = true, shadowColor = Color.White, offset = 3.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .background(if (isGranted) Color.White else Color.Black)
                        .border(BorderStroke(1.8.dp, Color.White))
                ) {
                    if (isGranted) {
                        CheckmarkVector(color = Color.Black, size = 15.dp)
                    } else {
                        ArrowUpRightVector(color = Color.White, size = 15.dp)
                    }
                }
            }
        } else {
            if (isGranted) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                ) {
                    CheckmarkVector(color = Color.Black, size = 14.dp)
                }
            } else {
                ArrowUpRightVector(color = tokens.textSecondary, size = 16.dp)
            }
        }
    }
}

@Composable
private fun MusicNoteVector(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        // Stem
        drawLine(color, Offset(w * 0.56f, h * 0.72f), Offset(w * 0.56f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        // Flag
        drawLine(color, Offset(w * 0.56f, h * 0.18f), Offset(w * 0.80f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
        // Note head
        drawCircle(color, radius = w * 0.16f, center = Offset(w * 0.40f, h * 0.74f), style = Stroke(width = stroke))
    }
}

@Composable
private fun BellVector(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val bellPath = Path().apply {
            moveTo(w * 0.22f, h * 0.72f)
            lineTo(w * 0.78f, h * 0.72f)
            lineTo(w * 0.70f, h * 0.42f)
            cubicTo(w * 0.70f, h * 0.24f, w * 0.30f, h * 0.24f, w * 0.30f, h * 0.42f)
            close()
        }
        drawPath(bellPath, color = color, style = Stroke(width = stroke))
        drawLine(color, Offset(w * 0.43f, h * 0.84f), Offset(w * 0.57f, h * 0.84f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
