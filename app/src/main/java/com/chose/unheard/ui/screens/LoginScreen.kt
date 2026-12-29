package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.CheckmarkVector
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val AVATAR_PRESETS = listOf(
    "star-guitar" to "★",
    "vinyl" to "◎",
    "cassette" to "▣",
    "headphones" to "∩",
    "waveform" to "≈",
    "note" to "♪",
)

private val COMPLETE_TOKEN_REGEX = Regex("^UNH-[A-Z0-9]{4}-[A-Z0-9]{4}$")

fun formatUnheardTokenInput(raw: String): String {
    val clean = raw.uppercase().filter { it.isLetterOrDigit() }
    if (clean.isEmpty()) return ""
    val body = if (clean.startsWith("UNH")) clean.drop(3) else clean
    val trimmed = body.take(8)
    return when {
        raw.uppercase() == "U" || raw.uppercase() == "UN" || raw.uppercase() == "UNH" -> raw.uppercase()
        trimmed.isEmpty() -> "UNH-"
        trimmed.length <= 4 -> "UNH-$trimmed"
        else -> "UNH-${trimmed.substring(0, 4)}-${trimmed.substring(4)}"
    }
}

/**
 * Screen 4 — Iniciar sesión (based faithfully on Iniciar sesion/{Material, Simple, Neo-brutalista}.jpeg).
 * - Unheard account card: live UNH-XXXX-XXXX verification via Rust unheard-core + quick passwordless registration.
 * - Google / YouTube Music card: "Vamos ↗" button opening integrated WebView -> local encrypted session cookies.
 * - "Continuar" enabled when >= 1 account is connected; "Prefiero no hacerlo" continues without signing in.
 */
@Composable
fun LoginScreen(
    viewModel: UnheardViewModel,
    unheardUsername: String,
    ytmConnected: Boolean,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var codeInput by remember { mutableStateOf(viewModel.getSavedUnheardToken()) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var codeError by remember { mutableStateOf<String?>(null) }

    var showQuickRegister by remember { mutableStateOf(false) }
    var newUsername by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf("star-guitar") }
    var isCreatingAccount by remember { mutableStateOf(false) }
    var registerError by remember { mutableStateOf<String?>(null) }
    var mintedBackupToken by remember { mutableStateOf<String?>(null) }
    var copiedToken by remember { mutableStateOf(false) }

    var showYtmWebView by remember { mutableStateOf(false) }

    // Live validation withheard-core whenever code matches UNH-XXXX-XXXX
    LaunchedEffect(codeInput) {
        val candidate = codeInput.trim().uppercase()
        if (!COMPLETE_TOKEN_REGEX.matches(candidate)) {
            codeError = null
            return@LaunchedEffect
        }
        if (candidate == viewModel.getSavedUnheardToken() && unheardUsername.isNotBlank()) {
            codeError = null
            return@LaunchedEffect
        }
        delay(350L)
        isVerifyingCode = true
        codeError = null
        val res = viewModel.verifyAndSaveUnheardCode(candidate)
        isVerifyingCode = false
        res.onFailure { err ->
            codeError = if (UnheardViewModel.isInvalidOrUnauthorized(err)) {
                strings.loginUnheardInvalidCode
            } else {
                strings.loginUnheardNetworkError
            }
        }
    }

    val isAnyAccountConnected = unheardUsername.isNotBlank() || ytmConnected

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

            Spacer(Modifier.height(22.dp))

            Text(
                text = tokens.formatHeading(strings.loginTitle),
                style = MaterialTheme.typography.displayMedium,
                color = tokens.textPrimary,
            )

            Spacer(Modifier.height(24.dp))

            // Card 1: Unheard Account
            ThemedCard(
                contentPadding = PaddingValues(20.dp)
            ) {
                Text(
                    text = tokens.formatHeading(strings.loginUnheardCardTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.textPrimary,
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = strings.loginUnheardCodeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )

                Spacer(Modifier.height(8.dp))

                ThemedTextField(
                    value = codeInput,
                    onValueChange = { raw ->
                        codeInput = formatUnheardTokenInput(raw)
                    },
                    placeholder = strings.loginUnheardCodePlaceholder,
                    useMonospace = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    trailingContent = {
                        when {
                            isVerifyingCode -> {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            unheardUsername.isNotBlank() -> {
                                CheckmarkVector(color = Color.White, size = 16.dp)
                            }
                        }
                    }
                )

                if (unheardUsername.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CheckmarkVector(color = Color.White, size = 14.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = String.format(strings.loginUnheardConnectedAs, unheardUsername),
                            color = Color.White,
                            fontFamily = tokens.monoFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                }

                if (codeError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = codeError.orEmpty(),
                        color = Color(0xFFFF8A80),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                if (mintedBackupToken != null) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(BorderStroke(1.dp, tokens.borderStrong), RoundedCornerShape(tokens.inputRadius))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = strings.loginUnheardNewTokenNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = mintedBackupToken.orEmpty(),
                                color = Color.White,
                                fontFamily = tokens.monoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                            Text(
                                text = if (copiedToken) strings.loginUnheardCopied else strings.loginUnheardCopyToken,
                                color = Color.Black,
                                fontFamily = tokens.headingFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(tokens.buttonRadius))
                                    .background(Color.White)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(mintedBackupToken.orEmpty()))
                                        copiedToken = true
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = if (showQuickRegister) "− ${strings.loginUnheardCreateTitle}" else "+ ${strings.loginUnheardCreatePrompt}",
                    color = tokens.textSecondary,
                    fontFamily = tokens.bodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { showQuickRegister = !showQuickRegister }
                        .padding(vertical = 4.dp)
                )

                AnimatedVisibility(visible = showQuickRegister) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        ThemedTextField(
                            value = newUsername,
                            onValueChange = { raw ->
                                newUsername = raw.replace("@", "").take(20)
                                registerError = null
                            },
                            placeholder = "@${strings.loginUnheardUsernamePlaceholder}",
                            useMonospace = true,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.loginUnheardUsernameHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textMuted,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            AVATAR_PRESETS.forEach { (presetKey, symbol) ->
                                val isPicked = selectedPreset == presetKey
                                val chipShape = RoundedCornerShape(tokens.buttonRadius)
                                Box(
                                    modifier = Modifier
                                        .clip(chipShape)
                                        .background(if (isPicked) Color.White else Color.Transparent, chipShape)
                                        .border(BorderStroke(1.dp, if (isPicked) Color.White else tokens.borderSubtle), chipShape)
                                        .clickable { selectedPreset = presetKey }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "$symbol $presetKey",
                                        color = if (isPicked) Color.Black else tokens.textSecondary,
                                        fontFamily = tokens.monoFont,
                                        fontSize = 12.sp,
                                        fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }

                        if (registerError != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = registerError.orEmpty(),
                                color = Color(0xFFFF8A80),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        ThemedActionPillButton(
                            text = if (isCreatingAccount) strings.loginUnheardCreating else strings.loginUnheardCreateBtn,
                            enabled = !isCreatingAccount && newUsername.trim().length >= 3,
                            showArrowUpRight = false,
                            onClick = {
                                scope.launch {
                                    isCreatingAccount = true
                                    registerError = null
                                    val result = viewModel.createQuickUnheardAccount(
                                        username = newUsername,
                                        avatarPreset = selectedPreset
                                    )
                                    isCreatingAccount = false
                                    result.onSuccess { reg ->
                                        codeInput = reg.token
                                        mintedBackupToken = reg.token
                                        copiedToken = false
                                        showQuickRegister = false
                                    }.onFailure { err ->
                                        registerError = when {
                                            UnheardViewModel.isConflictError(err) -> strings.loginUnheardTakenError
                                            UnheardViewModel.isInvalidOrUnauthorized(err) -> strings.loginUnheardUsernameHint
                                            else -> strings.loginUnheardNetworkError
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Card 2: Sign in with Google (YouTube Music)
            ThemedCard(
                contentPadding = PaddingValues(20.dp)
            ) {
                Text(
                    text = tokens.formatHeading(strings.loginGoogleCardTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.textPrimary,
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.loginGoogleCardDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.loginGooglePrivacyNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textMuted,
                    fontSize = 12.sp,
                )

                Spacer(Modifier.height(18.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (ytmConnected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.buttonRadius))
                                .border(
                                    BorderStroke(
                                        width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                        color = Color.White
                                    ),
                                    RoundedCornerShape(tokens.buttonRadius)
                                )
                                .clickable { showYtmWebView = true }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            CheckmarkVector(color = Color.White, size = 14.dp)
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = tokens.formatHeading(strings.loginGoogleConnectedBadge),
                                color = Color.White,
                                fontFamily = tokens.headingFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                    } else {
                        ThemedActionPillButton(
                            text = strings.loginGoogleActionBtn,
                            onClick = { showYtmWebView = true },
                            showArrowUpRight = true,
                        )
                    }
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp)
        ) {
            ThemedPrimaryButton(
                text = strings.btnContinue,
                enabled = isAnyAccountConnected,
                onClick = onContinue
            )
            ThemedSecondaryButton(
                text = strings.btnPreferNotTo,
                onClick = onContinue
            )
        }
    }
}
