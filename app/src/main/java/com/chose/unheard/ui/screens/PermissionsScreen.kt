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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.components.AnimatedCheckBadge
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.themedSurface
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion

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
 * Step 3. Asks only for what streaming needs, never for local audio storage:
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

    OnboardingScaffold(
        step = 3,
        title = strings.permsTitle,
        subtitle = "${strings.permsSubtitleLine1}\n${strings.permsSubtitleLine2}",
        onBack = onBack,
        actions = {
            ThemedPrimaryButton(text = strings.btnContinue, onClick = onContinue)
            ThemedSecondaryButton(text = strings.btnConfigureLater, onClick = onContinue)
        }
    ) {
        PermissionCard(
            tag = strings.permsSectionEssential,
            title = strings.permBatteryTitle,
            subtitle = strings.permBatteryDesc,
            grantedLabel = strings.permGrantedBadge,
            isGranted = batteryGranted,
            glyph = { MusicNoteVector(color = it) },
            onClick = {
                if (!batteryGranted) {
                    launchBatteryOptimizationDialog(context)
                }
            }
        )

        Spacer(Modifier.height(12.dp))

        PermissionCard(
            tag = strings.permsSectionOptional,
            title = strings.permNotificationsTitle,
            subtitle = strings.permNotificationsDesc,
            grantedLabel = strings.permGrantedBadge,
            isGranted = notificationsGranted,
            glyph = { BellVector(color = it) },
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

/** One permission per card. Granting it lights the card, draws the check and swaps the tag. */
@Composable
private fun PermissionCard(
    tag: String,
    title: String,
    subtitle: String,
    grantedLabel: String,
    isGranted: Boolean,
    glyph: @Composable (Color) -> Unit,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current

    ThemedCard(selected = isGranted, onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .themedSurface(
                        fill = if (isGranted) tokens.primaryFill else tokens.secondaryFill,
                        // Circle while pending, squircle once granted.
                        radius = if (!tokens.isExpressive) 12.dp else if (isGranted) 16.dp else 26.dp
                    )
            ) {
                glyph(if (isGranted) tokens.onPrimaryFill else tokens.textPrimary)
            }
            Spacer(Modifier.width(14.dp))
            AnimatedContent(
                targetState = isGranted,
                transitionSpec = {
                    fadeIn(UnheardMotion.fade()) togetherWith fadeOut(UnheardMotion.fade(120))
                },
                label = "permission_tag",
                modifier = Modifier.weight(1f)
            ) { granted ->
                Text(
                    text = if (granted) grantedLabel else tag,
                    color = if (granted) tokens.primaryFill else tokens.textSecondary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
            AnimatedCheckBadge(checked = isGranted, size = 34.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = tokens.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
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
