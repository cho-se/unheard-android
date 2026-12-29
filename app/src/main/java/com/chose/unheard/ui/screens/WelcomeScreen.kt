package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.i18n.HERO_CAROUSEL_WORDS
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.AlbertSansFamily
import com.chose.unheard.ui.theme.sansFamilyForLanguage
import com.chose.unheard.ui.theme.sansFamilyForText
import kotlinx.coroutines.delay

/**
 * Screen 1 — Inicio (strictly based on Inicio.jpeg, always Simple style).
 * - Static pure black (#000000) background without shader or blur.
 * - Top-right compact discreet language switcher (ES, EN, PT, ID, RU) updating app live.
 * - Center hero: left "Unheard" + fixed first slogan line + smooth top-to-bottom falling carousel
 *   ONLY on the last word ("Todos" -> "Everyone" -> "Semua" -> "Каждого" -> "Todos"...);
 *   right large white star-guitar vector.
 * - Bottom: solid white "Comenzar" pill and white-outlined "Saltar configuración" pill.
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

    // Carousel words ("Todos" -> "Everyone" -> "Semua" -> "Каждого" -> "Todos"...)
    var wordIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2200L)
            wordIndex = (wordIndex + 1) % (HERO_CAROUSEL_WORDS.size - 1)
        }
    }
    val currentCarouselWord = HERO_CAROUSEL_WORDS[wordIndex]

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black) // Strictly pure static #000000, zero shader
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
            Column(
                modifier = Modifier.weight(1f)
            ) {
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
                // Smooth top-to-bottom falling carousel ONLY on the last word
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clipToBounds()
                ) {
                    AnimatedContent(
                        targetState = wordIndex to currentCarouselWord,
                        transitionSpec = {
                            (slideInVertically(
                                animationSpec = tween(durationMillis = 520)
                            ) { fullHeight -> -fullHeight } + fadeIn(tween(380)))
                                .togetherWith(
                                    slideOutVertically(
                                        animationSpec = tween(durationMillis = 520)
                                    ) { fullHeight -> fullHeight } + fadeOut(tween(340))
                                )
                        },
                        label = "hero_word_vertical_carousel"
                    ) { (_, word) ->
                        Text(
                            text = word,
                            color = Color.White,
                            fontFamily = sansFamilyForText(word, activeLanguage),
                            fontWeight = FontWeight.Normal,
                            fontSize = 27.sp,
                            lineHeight = 33.sp,
                        )
                    }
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
            // Solid white pill button "Comenzar"
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White)
                    .clickable(onClick = onStartClick)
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

            // White-bordered black pill button "Saltar configuración"
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black)
                    .border(BorderStroke(1.25.dp, Color.White), RoundedCornerShape(999.dp))
                    .clickable(onClick = onSkipClick)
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
