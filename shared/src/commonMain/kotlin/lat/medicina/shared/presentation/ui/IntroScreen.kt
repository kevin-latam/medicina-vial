package lat.medicina.shared.presentation.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.medicina.shared.domain.service.openExternalUrl
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.hero
import lat.medicina.shared.resources.hero_mobile
import org.jetbrains.compose.resources.painterResource

// hero_mobile.png is authored 1080x608 (16:9); ratio must fit uncropped.
private const val MOBILE_HERO_ASPECT = 608f / 1080f
private const val DESKTOP_HERO_ASPECT = 592f / 1792f
private const val DESKTOP_HERO_INV_ASPECT = 1792f / 592f
private const val MOBILE_BREAKPOINT_DP = 600
private const val MAX_BANNER_WIDTH_DP = 1680
private const val SHIMMER_DURATION_MS = 4500
private const val SHIMMER_START = -500f
private const val SHIMMER_END = 1200f
private const val SHIMMER_BAND_HALF = 180f
private const val SCALE_ANIM_MS = 400
private const val PRESSED_SCALE = 0.995f
private const val HOVERED_SCALE = 1.018f
private const val CTA_BG_ALPHA = 0.28f
private const val SHIMMER_EDGE_ALPHA = 0.62f

@Suppress("FunctionNaming")
@Composable
fun IntroScreen(
    onOpenCertificateFlow: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimaryActionLoading: Boolean = false,
) {
    val shimmerTransition = rememberInfiniteTransition(label = "hero_cta_shimmer")
    val shimmerPosition by shimmerTransition.animateFloat(
        initialValue = SHIMMER_START,
        targetValue = SHIMMER_END,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hero_cta_shimmer_position",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(BabyBlue)
            .verticalScroll(rememberScrollState()),
    ) {
        val isMobileBanner = maxWidth < MOBILE_BREAKPOINT_DP.dp
        val availableWidth = maxWidth - if (isMobileBanner) 8.dp else 48.dp
        val bannerWidth = if (isMobileBanner) {
            availableWidth
        } else {
            minOf(availableWidth, MAX_BANNER_WIDTH_DP.dp, (maxHeight - 32.dp) * DESKTOP_HERO_INV_ASPECT)
        }
        val bannerHeight = bannerWidth * if (isMobileBanner) MOBILE_HERO_ASPECT else DESKTOP_HERO_ASPECT
        val onPrimaryAction: () -> Unit = {
            if (!isPrimaryActionLoading) onOpenCertificateFlow()
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (isMobileBanner) 16.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HeroBannerCard(
                isMobileBanner = isMobileBanner,
                bannerWidth = bannerWidth,
                bannerHeight = bannerHeight,
                ctaLabel = "60 segundos",
                shimmerPosition = shimmerPosition,
                onClick = onPrimaryAction,
            )
            GitHubRepoButton(
                onClick = { openExternalUrl(MEDICINA_VIAL_REPO_URL) },
                modifier = Modifier.padding(vertical = 20.dp),
            )
        }
    }
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun HeroBannerCard(
    isMobileBanner: Boolean,
    bannerWidth: androidx.compose.ui.unit.Dp,
    bannerHeight: androidx.compose.ui.unit.Dp,
    ctaLabel: String,
    shimmerPosition: Float,
    onClick: () -> Unit,
) {
    val bannerInteraction = remember { MutableInteractionSource() }
    val isBannerHovered by bannerInteraction.collectIsHoveredAsState()
    val isBannerPressed by bannerInteraction.collectIsPressedAsState()

    val bannerScale by animateFloatAsState(
        targetValue = when {
            isBannerPressed -> PRESSED_SCALE
            isBannerHovered -> HOVERED_SCALE
            else -> 1f
        },
        animationSpec = tween(durationMillis = SCALE_ANIM_MS, easing = FastOutSlowInEasing),
        label = "banner_scale",
    )
    val bannerElevation by animateDpAsState(
        targetValue = if (isBannerHovered) 16.dp else 4.dp,
        animationSpec = tween(durationMillis = SCALE_ANIM_MS, easing = FastOutSlowInEasing),
        label = "banner_elevation",
    )
    val ctaWidth = if (isMobileBanner) 126.dp else bannerWidth.coerceIn(180.dp, 220.dp)
    val ctaHeight = if (isMobileBanner) 34.dp else 48.dp

    Box(
        modifier = Modifier
            .width(bannerWidth)
            .height(bannerHeight)
            .shadow(elevation = bannerElevation, shape = RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .graphicsLayer {
                scaleX = bannerScale
                scaleY = bannerScale
            }
            .clickable(
                interactionSource = bannerInteraction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(if (isMobileBanner) Res.drawable.hero_mobile else Res.drawable.hero),
            contentDescription = "Ilustración principal de MEDICINA.LAT",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        HeroCtaBadge(
            label = ctaLabel,
            isMobileBanner = isMobileBanner,
            shimmerPosition = shimmerPosition,
            onClick = onClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    start = if (isMobileBanner) 8.dp else 24.dp,
                    end = if (isMobileBanner) 8.dp else 20.dp,
                    bottom = if (isMobileBanner) 8.dp else 20.dp,
                )
                .width(ctaWidth)
                .height(ctaHeight),
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun HeroCtaBadge(
    label: String,
    isMobileBanner: Boolean,
    shimmerPosition: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            HeroCream.copy(alpha = SHIMMER_EDGE_ALPHA),
            HeroCream,
            HeroCream.copy(alpha = SHIMMER_EDGE_ALPHA),
        ),
        start = Offset(shimmerPosition - SHIMMER_BAND_HALF, 0f),
        end = Offset(shimmerPosition + SHIMMER_BAND_HALF, 0f),
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(if (isMobileBanner) 4.dp else 6.dp))
            .background(HeroInk.copy(alpha = CTA_BG_ALPHA))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = TextStyle(
                brush = shimmerBrush,
                fontSize = if (isMobileBanner) {
                    MaterialTheme.typography.labelMedium.fontSize
                } else {
                    MaterialTheme.typography.labelLarge.fontSize
                },
                fontWeight = FontWeight.SemiBold,
                letterSpacing = if (isMobileBanner) 0.4.sp else 0.8.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
