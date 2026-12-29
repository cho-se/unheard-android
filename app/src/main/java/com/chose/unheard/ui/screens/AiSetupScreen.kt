package com.chose.unheard.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.ArrowUpRightVector
import com.chose.unheard.ui.components.CheckmarkVector
import com.chose.unheard.ui.components.OpenRouterPkceWebViewDialog
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.launch

/**
 * Screen 5 — IA (coherently designed in all 3 styles matching the 9 visual concepts).
 * - Clearly explains that in v1 AI is used ONLY to translate song lyrics on the fly (100% optional, keys encrypted locally).
 * - Google Gemini card: API Key input + Google AI Studio link + Rust live key validation.
 * - OpenRouter card: API Key input + OAuth PKCE flow + OpenRouter link + Rust live key validation.
 */
@Composable
fun AiSetupScreen(
    viewModel: UnheardViewModel,
    geminiConfigured: Boolean,
    openRouterConfigured: Boolean,
    onBack: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var geminiKey by remember { mutableStateOf(viewModel.getSavedGeminiKey()) }
    var showGeminiPlain by remember { mutableStateOf(false) }
    var isTestingGemini by remember { mutableStateOf(false) }
    var geminiStatus by remember { mutableStateOf<Boolean?>(if (geminiConfigured) true else null) }

    var openRouterKey by remember { mutableStateOf(viewModel.getSavedOpenRouterKey()) }
    var showOpenRouterPlain by remember { mutableStateOf(false) }
    var isTestingOpenRouter by remember { mutableStateOf(false) }
    var openRouterStatus by remember { mutableStateOf<Boolean?>(if (openRouterConfigured) true else null) }

    var pkceAuthUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.pkceResultEvents.collect { result ->
            result.onSuccess { newKey ->
                openRouterKey = newKey
                openRouterStatus = true
                pkceAuthUrl = null
            }.onFailure {
                openRouterStatus = false
                pkceAuthUrl = null
            }
        }
    }

    if (pkceAuthUrl != null) {
        OpenRouterPkceWebViewDialog(
            authUrl = pkceAuthUrl.orEmpty(),
            onDismiss = { pkceAuthUrl = null },
            onCodeIntercepted = { code ->
                pkceAuthUrl = null
                viewModel.handleOpenRouterPkceCode(code)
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

            Spacer(Modifier.height(20.dp))

            Text(
                text = tokens.formatHeading(strings.aiTitle),
                style = MaterialTheme.typography.displayMedium,
                color = tokens.textPrimary,
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = strings.aiSubtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.textSecondary,
            )

            Spacer(Modifier.height(12.dp))

            ThemedSectionBadge(text = strings.aiPrivacyBadge)

            Spacer(Modifier.height(22.dp))

            // Card 1: Google Gemini
            ThemedCard(
                contentPadding = PaddingValues(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = tokens.formatHeading(strings.aiGeminiTitle),
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                    )
                    ExternalLinkInline(
                        label = strings.aiGeminiGetLink,
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                )
                            }
                        }
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.aiGeminiDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )

                Spacer(Modifier.height(12.dp))

                ThemedTextField(
                    value = geminiKey,
                    onValueChange = {
                        geminiKey = it
                        geminiStatus = null
                    },
                    placeholder = strings.aiGeminiPlaceholder,
                    useMonospace = true,
                    visualTransformation = if (showGeminiPlain) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingContent = {
                        Text(
                            text = if (showGeminiPlain) "•••" else "ABC",
                            color = tokens.textMuted,
                            fontFamily = tokens.monoFont,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showGeminiPlain = !showGeminiPlain }
                        )
                    }
                )

                if (geminiStatus != null) {
                    Spacer(Modifier.height(8.dp))
                    KeyValidationStatusRow(
                        isValid = geminiStatus == true,
                        validText = strings.aiKeyValid,
                        invalidText = strings.aiKeyInvalid
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ThemedActionPillButton(
                        text = if (isTestingGemini) strings.aiTestingKey else strings.aiTestKeyBtn,
                        enabled = !isTestingGemini && geminiKey.isNotBlank(),
                        showArrowUpRight = false,
                        onClick = {
                            scope.launch {
                                isTestingGemini = true
                                val res = viewModel.validateAndSaveGeminiKey(geminiKey)
                                isTestingGemini = false
                                geminiStatus = res.getOrDefault(false)
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Card 2: OpenRouter
            ThemedCard(
                contentPadding = PaddingValues(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = tokens.formatHeading(strings.aiOpenRouterTitle),
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                    )
                    ExternalLinkInline(
                        label = strings.aiOpenRouterGetLink,
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://openrouter.ai/keys"))
                                )
                            }
                        }
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = strings.aiOpenRouterDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )

                Spacer(Modifier.height(12.dp))

                ThemedTextField(
                    value = openRouterKey,
                    onValueChange = {
                        openRouterKey = it
                        openRouterStatus = null
                    },
                    placeholder = strings.aiOpenRouterPlaceholder,
                    useMonospace = true,
                    visualTransformation = if (showOpenRouterPlain) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingContent = {
                        Text(
                            text = if (showOpenRouterPlain) "•••" else "ABC",
                            color = tokens.textMuted,
                            fontFamily = tokens.monoFont,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showOpenRouterPlain = !showOpenRouterPlain }
                        )
                    }
                )

                if (openRouterStatus != null) {
                    Spacer(Modifier.height(8.dp))
                    KeyValidationStatusRow(
                        isValid = openRouterStatus == true,
                        validText = strings.aiKeyValid,
                        invalidText = strings.aiKeyInvalid
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val oauthShape = RoundedCornerShape(tokens.buttonRadius)
                    Box(
                        modifier = Modifier
                            .clip(oauthShape)
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                    color = tokens.borderStrong
                                ),
                                oauthShape
                            )
                            .clickable {
                                val session = viewModel.startOpenRouterPkceSession()
                                pkceAuthUrl = session.authUrl
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tokens.formatHeading(strings.aiOpenRouterOauthBtn),
                                color = tokens.textPrimary,
                                fontFamily = tokens.headingFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.width(6.dp))
                            ArrowUpRightVector(color = tokens.textPrimary, size = 12.dp)
                        }
                    }

                    ThemedActionPillButton(
                        text = if (isTestingOpenRouter) strings.aiTestingKey else strings.aiTestKeyBtn,
                        enabled = !isTestingOpenRouter && openRouterKey.isNotBlank(),
                        showArrowUpRight = false,
                        onClick = {
                            scope.launch {
                                isTestingOpenRouter = true
                                val res = viewModel.validateAndSaveOpenRouterKey(openRouterKey)
                                isTestingOpenRouter = false
                                openRouterStatus = res.getOrDefault(false)
                            }
                        }
                    )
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
                text = strings.btnFinishSetup,
                onClick = onFinish
            )
            ThemedSecondaryButton(
                text = strings.btnSkipForNow,
                onClick = onFinish
            )
        }
    }
}

@Composable
private fun ExternalLinkInline(
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = tokens.textSecondary,
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
        )
        Spacer(Modifier.width(4.dp))
        ArrowUpRightVector(color = tokens.textSecondary, size = 11.dp)
    }
}

@Composable
private fun KeyValidationStatusRow(
    isValid: Boolean,
    validText: String,
    invalidText: String,
) {
    val tokens = LocalUnheardTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (isValid) {
            CheckmarkVector(color = Color.White, size = 14.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = if (isValid) validText else invalidText,
            color = if (isValid) Color.White else Color(0xFFFF8A80),
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}
