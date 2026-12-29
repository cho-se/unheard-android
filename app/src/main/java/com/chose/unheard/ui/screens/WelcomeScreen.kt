package com.chose.unheard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.HERO_CAROUSEL_WORDS
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.AlbertSansFamily
import com.chose.unheard.ui.theme.sansFamilyForLanguage
import com.chose.unheard.ui.theme.sansFamilyForText
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlinx.coroutines.delay

/**
 * Screen 1 — Inicio (based faithfully on Inicio.jpeg, strictly Simple style).
 * Uses a zero-recomposition GPU graphicsLayer dual-slot vertical carousel for 60fps fluidity on Moto G04s.
 */
@Composable
fun WelcomeScreen(
    activeLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onStartClick: () -> Unit,
    onSkipClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val baseFont = sansFamilyForLanguage(activeLanguage)
    val density = LocalDensity.current
    val slotHeightPx = with(density) { 38.dp.toPx() }

    val cycleList = remember { HERO_CAROUSEL_WORDS.dropLast(1) } // ["Todos", "Everyone", "Semua", "Каждого"]
    var currentIdx by remember { mutableIntStateOf(0) }
    var incomingIdx by remember { mutableIntStateOf(1) }
    val dropProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2050L)
            val next = (currentIdx + 1) % cycleList.size
            incomingIdx = next
            dropProgress.snapTo(0f)
            dropProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing)
            )
            currentIdx = next
            dropProgress.snapTo(0f)
        }
    }

    val startInteraction = remember { MutableInteractionSource() }
    val skipInteraction = remember { MutableInteractionSource() }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black) // Pure static #000000, zero shader
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Top-right discreet language switcher
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            DiscreetLanguageSelector(
                activeLanguage = activeLanguage,
                onSelectLanguage = onSelectLanguage
            )
        }

        // Center Hero matching Inicio.jpeg
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unheard",
                    color = Color.White,
                    fontFamily = AlbertSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 42.sp,
                    letterSpacing = (-1.0).sp,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = strings.sloganPrefix,
                    color = Color.White,
                    fontFamily = baseFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 27.sp,
                    lineHeight = 33.sp,
                )

                // Pure GPU graphicsLayer top-to-bottom falling word carousel (0 layout invalidations)
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clipToBounds()
                ) {
                    val activeWord = cycleList[currentIdx]
                    val nextWord = cycleList[incomingIdx]

                    Text(
                        text = activeWord,
                        color = Color.White,
                        fontFamily = sansFamilyForText(activeWord, activeLanguage),
                        fontWeight = FontWeight.Normal,
                        fontSize = 27.sp,
                        lineHeight = 33.sp,
                        modifier = Modifier.graphicsLayer {
                            val p = dropProgress.value
                            translationY = p * slotHeightPx
                            alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                        }
                    )

                    Text(
                        text = nextWord,
                        color = Color.White,
                        fontFamily = sansFamilyForText(nextWord, activeLanguage),
                        fontWeight = FontWeight.Normal,
                        fontSize = 27.sp,
                        lineHeight = 33.sp,
                        modifier = Modifier.graphicsLayer {
                            val p = dropProgress.value
                            translationY = (p - 1f) * slotHeightPx
                            alpha = (p * 1.15f).coerceIn(0f, 1f)
                        }
                    )
                }
            }

            Image(
                painter = painterResource(id = R.drawable.ic_unheard_guitar),
                contentDescription = "Unheard",
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(164.dp)
            )
        }

        // Bottom CTAs strictly in Simple style (Inicio.jpeg)
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .themedInteractivePress(AppThemeStyle.SIMPLE, startInteraction)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White)
                    .clickable(
                        interactionSource = startInteraction,
                        indication = null,
                        onClick = onStartClick
                    )
                    .padding(horizontal = 24.dp)
            ) {
                Text(
                    text = strings.btnStart,
                    color = Color.Black,
                    fontFamily = baseFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .themedInteractivePress(AppThemeStyle.SIMPLE, skipInteraction)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black)
                    .border(BorderStroke(1.25.dp, Color.White), RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = skipInteraction,
                        indication = null,
                        onClick = onSkipClick
                    )
                    .padding(horizontal = 24.dp)
            ) {
                Text(
                    text = strings.btnSkipSetup,
                    color = Color.White,
                    fontFamily = baseFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun DiscreetLanguageSelector(
    activeLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .border(BorderStroke(1.dp, Color(0xFF262629)), RoundedCornerShape(999.dp))
            .background(Color(0xFF0A0A0C))
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        AppLanguage.entries.forEach { lang ->
            val isSelected = lang == activeLanguage
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isSelected) Color.White else Color.Transparent)
                    .clickable { onSelectLanguage(lang) }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = lang.badge,
                    color = if (isSelected) Color.Black else Color(0xFF8E8E95),
                    fontFamily = AlbertSansFamily,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}
