package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.launch

private enum class MainTab {
    HOME,
    SEARCH,
    LIBRARY,
    SETTINGS,
}

@Composable
fun MainShellScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
    ) {
        // Post-onboarding shell respects the user's shader preference on Home
        AnimatedVisibility(
            visible = prefs.shaderEnabled && activeTab == MainTab.HOME,
            enter = fadeIn(tween(450)),
            exit = fadeOut(tween(320)),
            modifier = Modifier.fillMaxSize()
        ) {
            AmbientShaderBackground(
                style = prefs.themeStyle,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (activeTab) {
                    MainTab.HOME -> HomeReadyTab(
                        prefs = prefs,
                        coreVersion = viewModel.coreVersion
                    )
                    MainTab.SEARCH -> PlaceholderShellTab(
                        title = strings.shellSearchPlaceholderTitle,
                        subtitle = strings.shellSearchPlaceholderDesc,
                    )
                    MainTab.LIBRARY -> PlaceholderShellTab(
                        title = strings.shellLibraryPlaceholderTitle,
                        subtitle = strings.shellLibraryPlaceholderDesc,
                    )
                    MainTab.SETTINGS -> SettingsTab(
                        viewModel = viewModel,
                        prefs = prefs,
                        onRestartOnboarding = onRestartOnboarding
                    )
                }
            }

            ThemedBottomNavBar(
                activeTab = activeTab,
                onSelectTab = { activeTab = it }
            )
        }
    }
}

@Composable
private fun HomeReadyTab(
    prefs: UserPreferencesState,
    coreVersion: String,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val iconRes = if (tokens.style == AppThemeStyle.EXPRESIVO) {
        R.drawable.ic_unheard_material
    } else {
        R.drawable.ic_unheard_guitar
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = "Unheard",
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(116.dp)
        )

        Spacer(Modifier.height(22.dp))

        Text(
            text = tokens.formatHeading(strings.shellReadyTitle),
            style = MaterialTheme.typography.headlineMedium,
            color = tokens.textPrimary,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = strings.shellReadySubtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.textSecondary,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ThemedSectionBadge(text = "unheard-core v$coreVersion")
            if (prefs.unheardUsername.isNotBlank()) {
                ThemedSectionBadge(text = "@${prefs.unheardUsername}")
            }
            if (prefs.ytmConnected) {
                ThemedSectionBadge(text = "YT Music")
            }
        }
    }
}

@Composable
private fun PlaceholderShellTab(
    title: String,
    subtitle: String,
) {
    val tokens = LocalUnheardTokens.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
    ) {
        Text(
            text = tokens.formatHeading(title),
            style = MaterialTheme.typography.headlineMedium,
            color = tokens.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SettingsTab(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var showYtmWebView by remember { mutableStateOf(false) }
    var unheardCodeField by remember { mutableStateOf("") }
    var geminiField by remember { mutableStateOf("") }
    var openRouterField by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    if (showYtmWebView) {
        YtmLoginWebViewDialog(
            onDismiss = { showYtmWebView = false },
            onCookiesCaptured = { cookies ->
                viewModel.saveYoutubeMusicCookies(cookies)
                showYtmWebView = false
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Text(
            text = tokens.formatHeading(strings.settingsHeader),
            style = MaterialTheme.typography.displayMedium,
            color = tokens.textPrimary,
        )

        Spacer(Modifier.height(22.dp))

        // 1. Appearance & Language
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsAppearanceSection)

            Spacer(Modifier.height(16.dp))

            Text(
                text = strings.settingsLanguageLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                AppLanguage.entries.forEach { lang ->
                    val active = prefs.language == lang
                    val shape = RoundedCornerShape(tokens.buttonRadius)
                    Box(
                        modifier = Modifier
                            .clip(shape)
                            .background(if (active) Color.White else Color.Transparent, shape)
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                    color = if (active) Color.White else tokens.borderSubtle
                                ),
                                shape
                            )
                            .clickable { viewModel.setLanguage(lang) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "${lang.badge} · ${lang.nativeName}",
                            color = if (active) Color.Black else tokens.textSecondary,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = strings.settingsThemeLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val themes = listOf(
                    AppThemeStyle.EXPRESIVO to strings.themeExpressiveName,
                    AppThemeStyle.SIMPLE to strings.themeSimpleName,
                    AppThemeStyle.BRUTALISTA to strings.themeBrutalistName,
                )
                themes.forEach { (style, label) ->
                    val active = prefs.themeStyle == style
                    val shape = RoundedCornerShape(tokens.buttonRadius)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (active) Color.White else Color.Transparent, shape)
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                    color = if (active) Color.White else tokens.borderSubtle
                                ),
                                shape
                            )
                            .clickable { viewModel.setThemeStyle(style) }
                            .padding(vertical = 10.dp, horizontal = 6.dp)
                    ) {
                        Text(
                            text = tokens.formatHeading(label),
                            color = if (active) Color.Black else tokens.textSecondary,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading(strings.shaderToggleTitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = strings.shaderToggleDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                Switch(
                    checked = prefs.shaderEnabled,
                    onCheckedChange = { viewModel.setShaderEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = Color.White,
                        uncheckedThumbColor = Color(0xFF9E9EA6),
                        uncheckedTrackColor = Color(0xFF232327),
                    )
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 2. Connected Accounts
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsAccountsSection)

            Spacer(Modifier.height(14.dp))

            Text(
                text = tokens.formatHeading("Unheard"),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            if (prefs.unheardUsername.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(strings.loginUnheardConnectedAs, prefs.unheardUsername),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    ThemedActionPillButton(
                        text = strings.settingsDisconnectBtn,
                        showArrowUpRight = false,
                        onClick = { viewModel.disconnectUnheardAccount() }
                    )
                }
            } else {
                Text(
                    text = strings.settingsUnheardNotConnected,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemedTextField(
                        value = unheardCodeField,
                        onValueChange = { unheardCodeField = formatUnheardTokenInput(it) },
                        placeholder = strings.loginUnheardCodePlaceholder,
                        modifier = Modifier.weight(1f)
                    )
                    ThemedActionPillButton(
                        text = strings.settingsConnectBtn,
                        showArrowUpRight = false,
                        enabled = unheardCodeField.length == 13,
                        onClick = {
                            scope.launch {
                                val res = viewModel.verifyAndSaveUnheardCode(unheardCodeField)
                                feedbackMessage = if (res.isSuccess) {
                                    unheardCodeField = ""
                                    null
                                } else {
                                    strings.loginUnheardInvalidCode
                                }
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading("YouTube Music"),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (prefs.ytmConnected) strings.settingsYtmConnected else strings.settingsYtmNotConnected,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                ThemedActionPillButton(
                    text = if (prefs.ytmConnected) strings.settingsDisconnectBtn else strings.settingsConnectBtn,
                    showArrowUpRight = !prefs.ytmConnected,
                    onClick = {
                        if (prefs.ytmConnected) {
                            viewModel.disconnectYoutubeMusic()
                        } else {
                            showYtmWebView = true
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 3. AI Keys
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsAiSection)

            Spacer(Modifier.height(14.dp))

            // Gemini
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = tokens.formatHeading(strings.aiGeminiTitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (prefs.geminiConfigured) strings.settingsKeySaved else strings.settingsKeyNotSet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                if (prefs.geminiConfigured) {
                    ThemedActionPillButton(
                        text = strings.settingsClearKeyBtn,
                        showArrowUpRight = false,
                        onClick = { viewModel.clearGeminiKey() }
                    )
                }
            }

            if (!prefs.geminiConfigured) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemedTextField(
                        value = geminiField,
                        onValueChange = { geminiField = it },
                        placeholder = strings.aiGeminiPlaceholder,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f)
                    )
                    ThemedActionPillButton(
                        text = strings.aiTestKeyBtn,
                        showArrowUpRight = false,
                        enabled = geminiField.isNotBlank(),
                        onClick = {
                            scope.launch {
                                val ok = viewModel.validateAndSaveGeminiKey(geminiField).getOrDefault(false)
                                feedbackMessage = if (ok) {
                                    geminiField = ""
                                    strings.aiKeyValid
                                } else {
                                    strings.aiKeyInvalid
                                }
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(14.dp))

            // OpenRouter
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = tokens.formatHeading(strings.aiOpenRouterTitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (prefs.openRouterConfigured) strings.settingsKeySaved else strings.settingsKeyNotSet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                if (prefs.openRouterConfigured) {
                    ThemedActionPillButton(
                        text = strings.settingsClearKeyBtn,
                        showArrowUpRight = false,
                        onClick = { viewModel.clearOpenRouterKey() }
                    )
                }
            }

            if (!prefs.openRouterConfigured) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemedTextField(
                        value = openRouterField,
                        onValueChange = { openRouterField = it },
                        placeholder = strings.aiOpenRouterPlaceholder,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f)
                    )
                    ThemedActionPillButton(
                        text = strings.aiTestKeyBtn,
                        showArrowUpRight = false,
                        enabled = openRouterField.isNotBlank(),
                        onClick = {
                            scope.launch {
                                val ok = viewModel.validateAndSaveOpenRouterKey(openRouterField).getOrDefault(false)
                                feedbackMessage = if (ok) {
                                    openRouterField = ""
                                    strings.aiKeyValid
                                } else {
                                    strings.aiKeyInvalid
                                }
                            }
                        }
                    )
                }
            }

            if (feedbackMessage != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 4. Restart Onboarding Flow
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsOnboardingSection)
            Spacer(Modifier.height(10.dp))
            Text(
                text = strings.settingsRestartOnboardingDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            ThemedSecondaryButton(
                text = strings.settingsRestartOnboardingBtn,
                onClick = onRestartOnboarding
            )
        }

        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun ThemedBottomNavBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA

    val items = listOf(
        MainTab.HOME to strings.navHome,
        MainTab.SEARCH to strings.navSearch,
        MainTab.LIBRARY to strings.navLibrary,
        MainTab.SETTINGS to strings.navSettings,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (tokens.style == AppThemeStyle.EXPRESIVO) Color(0xFF161619) else Color.Black
            )
            .navigationBarsPadding()
    ) {
        HorizontalDivider(
            thickness = if (isBrutal) 2.2.dp else 1.dp,
            color = if (isBrutal) Color.White else tokens.borderSubtle
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            items.forEach { (tab, label) ->
                val selected = tab == activeTab
                val pillShape = RoundedCornerShape(
                    if (isBrutal) 0.dp else 999.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(
                            when {
                                selected && isBrutal -> Color.White
                                selected && tokens.style == AppThemeStyle.EXPRESIVO -> Color(0xFF2B2B31)
                                else -> Color.Transparent
                            },
                            pillShape
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    NavTabGlyph(
                        tab = tab,
                        color = when {
                            selected && isBrutal -> Color.Black
                            selected -> Color.White
                            else -> tokens.textMuted
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tokens.formatHeading(label),
                        color = when {
                            selected && isBrutal -> Color.Black
                            selected -> Color.White
                            else -> tokens.textMuted
                        },
                        fontFamily = tokens.headingFont,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavTabGlyph(tab: MainTab, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        when (tab) {
            MainTab.HOME -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.46f)
                    lineTo(w * 0.88f, h * 0.86f)
                    lineTo(w * 0.12f, h * 0.86f)
                    lineTo(w * 0.12f, h * 0.46f)
                    close()
                }
                drawPath(p, color, style = Stroke(width = stroke))
            }
            MainTab.SEARCH -> {
                drawCircle(color, radius = w * 0.30f, center = Offset(w * 0.44f, h * 0.44f), style = Stroke(width = stroke))
                drawLine(color, Offset(w * 0.66f, h * 0.66f), Offset(w * 0.88f, h * 0.88f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            MainTab.LIBRARY -> {
                drawLine(color, Offset(w * 0.22f, h * 0.18f), Offset(w * 0.22f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.48f, h * 0.18f), Offset(w * 0.48f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.68f, h * 0.22f), Offset(w * 0.84f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            MainTab.SETTINGS -> {
                drawCircle(color, radius = w * 0.24f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = stroke))
                drawLine(color, Offset(w * 0.5f, h * 0.10f), Offset(w * 0.5f, h * 0.22f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.5f, h * 0.78f), Offset(w * 0.5f, h * 0.90f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.10f, h * 0.5f), Offset(w * 0.22f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.5f), Offset(w * 0.90f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}
