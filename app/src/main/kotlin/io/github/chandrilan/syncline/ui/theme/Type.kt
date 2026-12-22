package io.github.chandrilan.syncline.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.chandrilan.syncline.R

@OptIn(ExperimentalTextApi::class)
private val GoogleSansFlex = FontFamily(
    listOf(400, 600, 700, 800).map { weight ->
        Font(R.font.google_sans_flex, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    },
)

private fun style(size: Int, line: Int, weight: Int = 400, spacing: Float = 0f, heading: Boolean = false) = TextStyle(
    fontFamily = GoogleSansFlex, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em,
    lineBreak = if (heading) LineBreak.Heading else LineBreak.Paragraph,
)

val SynclineTypography = Typography(
    // The answer on the start page.
    displaySmall = style(44, 44, 800, -.03f, heading = true),
    // The title of a page.
    headlineLarge = style(36, 38, 800, -.03f, heading = true),
    // Big numbers.
    headlineMedium = style(32, 36, 800, -.03f),
    // The name of a folder on its layer.
    titleLarge = style(22, 26, 700, -.01f),
    titleMedium = style(18, 24, 700),
    titleSmall = style(16, 22, 700),
    bodyLarge = style(17, 24),
    bodyMedium = style(16, 23),
    bodySmall = style(15, 21),
    labelLarge = style(17, 22, 700),
    labelMedium = style(15, 20, 600),
    labelSmall = style(13, 16, 600),
)
