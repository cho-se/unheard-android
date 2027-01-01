package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.AnimatedCheckBadge
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedChip
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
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
 * Step 4. Connects an Unheard account (live UNH-XXXX-XXXX verification or quick registration) and a
 * YouTube Music session. Both are optional: "Prefiero no hacerlo" continues without signing in.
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

    OnboardingScaffold(
        step = 4,
        title = strings.loginTitle,
        subtitle = null,
        onBack = onBack,
        actions = {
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
    ) {
        ThemedCard(selected = unheardUsername.isNotBlank()) {
            AccountHeader(
                title = strings.loginUnheardCardTitle,
                status = if (unheardUsername.isNotBlank()) {
                    String.format(strings.loginUnheardConnectedAs, unheardUsername)
                } else {
                    null
                }
            )

            Spacer(Modifier.height(16.dp))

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
                    if (isVerifyingCode) {
                        CircularProgressIndicator(
                            color = tokens.primaryFill,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )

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
                            color = tokens.textPrimary,
                            fontFamily = tokens.monoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = if (copiedToken) strings.loginUnheardCopied else strings.loginUnheardCopyToken,
                            color = tokens.onPrimaryFill,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.buttonRadius))
                                .background(tokens.primaryFill)
                                .clickable {
                                    clipboard.setText(AnnotatedString(mintedBackupToken.orEmpty()))
                                    copiedToken = true
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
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
                    .padding(vertical = 12.dp)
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
                            ThemedChip(
                                text = "$symbol $presetKey",
                                selected = selectedPreset == presetKey,
                                onClick = { selectedPreset = presetKey }
                            )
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

        Spacer(Modifier.height(12.dp))

        ThemedCard(selected = ytmConnected) {
            AccountHeader(
                title = strings.loginGoogleCardTitle,
                status = if (ytmConnected) strings.loginGoogleConnectedBadge else null
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = strings.loginGoogleCardDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = strings.loginGooglePrivacyNote,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textMuted,
            )

            Spacer(Modifier.height(16.dp))

            // Stays available once connected, to sign in again with another account.
            ThemedActionPillButton(
                text = strings.loginGoogleActionBtn,
                onClick = { showYtmWebView = true },
                showArrowUpRight = true,
            )
        }
    }
}

/** Card title plus the live state of its account: the badge draws its check the moment it connects. */
@Composable
private fun AccountHeader(title: String, status: String?) {
    val tokens = LocalUnheardTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = tokens.textPrimary)
            AnimatedVisibility(
                visible = status != null,
                enter = expandVertically(UnheardMotion.expand(tokens.style, IntSize.VisibilityThreshold)) +
                    fadeIn(UnheardMotion.fade()),
                exit = shrinkVertically(UnheardMotion.expand(tokens.style, IntSize.VisibilityThreshold)) +
                    fadeOut(UnheardMotion.fade(140))
            ) {
                Text(
                    text = status.orEmpty(),
                    color = tokens.primaryFill,
                    fontFamily = tokens.monoFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        AnimatedCheckBadge(checked = status != null, size = 34.dp)
    }
}
