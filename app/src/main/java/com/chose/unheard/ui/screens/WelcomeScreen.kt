package com.chose.unheard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.HERO_CAROUSEL_WORDS
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.components.SlidingSegmentedControl
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.verticalEdgeFade
import com.chose.unheard.ui.theme.AlbertSansFamily
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.sansFamilyForLanguage
import com.chose.unheard.ui.theme.sansFamilyForText
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.tokensForStyle
import kotlinx.coroutines.delay

private const val INTRO_MS = 1100

/** Step 1, always in Simple on pure black with no shader, whatever theme is stored. */
@Composable
fun WelcomeScreen(
    activeLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onStartClick: () -> Unit,
    onSkipClick: () -> Unit,
) {
    CompositionLocalProvider(
        LocalUnheardTokens provides remember(activeLanguage) {
            tokensForStyle(AppThemeStyle.SIMPLE, activeLanguage)
        }
    ) {
        WelcomeContent(activeLanguage, onSelectLanguage, onStartClick, onSkipClick)
    }
}

@Composable
private fun WelcomeContent(
    activeLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onStartClick: () -> Unit,
    onSkipClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val baseFont = sansFamilyForLanguage(activeLanguage)

    // One linear timeline; every element takes its own eased window out of it.
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(INTRO_MS, easing = LinearEasing)) }
    fun Modifier.entrance(from: Float, riseDp: Int = 22): Modifier = graphicsLayer {
        val t = UnheardMotion.Editorial.transform(segment(intro.value, from, (from + 0.5f).coerceAtMost(1f)))
        alpha = t
        translationY = (1f - t) * riseDp.dp.toPx()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        SlidingSegmentedControl(
            labels = AppLanguage.entries.map { it.badge },
            selectedIndex = activeLanguage.ordinal,
            onSelect = { onSelectLanguage(AppLanguage.entries[it]) },
            height = 40.dp,
            fontSize = 12,
            modifier = Modifier
                .padding(top = 12.dp)
                .align(Alignment.End)
                .width(216.dp)
                .entrance(from = 0.40f, riseDp = 0)
        )

        Spacer(Modifier.weight(1f))

        Image(
            painter = painterResource(id = R.drawable.ic_unheard_guitar),
            contentDescription = null,
            modifier = Modifier
                .size(176.dp)
                .graphicsLayer {
                    val t = UnheardMotion.Editorial.transform(segment(intro.value, 0f, 0.75f))
                    alpha = segment(intro.value, 0f, 0.25f)
                    rotationZ = -38f * (1f - t)
                    val s = 0.82f + 0.18f * t
                    scaleX = s
                    scaleY = s
                }
        )

        Spacer(Modifier.height(28.dp))

        Text(
            text = "Unheard",
            color = Color.White,
            fontFamily = AlbertSansFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 64.sp,
            lineHeight = 66.sp,
            letterSpacing = (-2.6).sp,
            maxLines = 1,
            modifier = Modifier.entrance(from = 0.16f)
        )

        Spacer(Modifier.height(14.dp))

        Column(modifier = Modifier.entrance(from = 0.28f)) {
            Text(
                text = strings.sloganPrefix,
                color = LocalUnheardTokens.current.textSecondary,
                fontFamily = baseFont,
                fontWeight = FontWeight.Normal,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.6).sp,
            )
            SloganCarousel(activeLanguage)
        }

        Spacer(Modifier.weight(1f))

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .entrance(from = 0.5f)
                .padding(bottom = 16.dp)
        ) {
            ThemedPrimaryButton(text = strings.btnStart, onClick = onStartClick)
            ThemedSecondaryButton(text = strings.btnSkipSetup, onClick = onSkipClick)
        }
    }
}

/** Last word of the slogan: each language falls in from above while the previous one leaves below. */
@Composable
private fun SloganCarousel(activeLanguage: AppLanguage) {
    val words = remember { HERO_CAROUSEL_WORDS.distinct() }
    var index by remember { mutableIntStateOf(0) }
    val fall = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_900L)
            fall.animateTo(1f, tween(620, easing = UnheardMotion.Editorial))
            index = (index + 1) % words.size
            fall.snapTo(0f)
        }
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .verticalEdgeFade(top = 12.dp, bottom = 12.dp)
    ) {
        CarouselWord(words[index], activeLanguage) { fall.value }
        CarouselWord(words[(index + 1) % words.size], activeLanguage) { fall.value - 1f }
    }
}

@Composable
private fun CarouselWord(word: String, activeLanguage: AppLanguage, position: () -> Float) {
    Text(
        text = word,
        color = Color.White,
        fontFamily = sansFamilyForText(word, activeLanguage),
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
        maxLines = 1,
        modifier = Modifier.graphicsLayer { translationY = position() * 56.dp.toPx() }
    )
}
