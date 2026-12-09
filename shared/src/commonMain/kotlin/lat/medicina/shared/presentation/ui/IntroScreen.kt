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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.StampRed
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.hero
import lat.medicina.shared.resources.hero_mobile
import lat.medicina.shared.resources.bo_flag
import lat.medicina.shared.resources.cl_flag
import lat.medicina.shared.resources.co_flag
import lat.medicina.shared.resources.cr_flag
import lat.medicina.shared.resources.do_flag
import lat.medicina.shared.resources.ec_flag
import lat.medicina.shared.resources.gt_flag
import lat.medicina.shared.resources.hn_flag
import lat.medicina.shared.resources.mx_flag
import lat.medicina.shared.resources.ni_flag
import lat.medicina.shared.resources.pa_flag
import lat.medicina.shared.resources.pe_flag
import lat.medicina.shared.resources.py_flag
import lat.medicina.shared.resources.sv_flag
import lat.medicina.shared.resources.ve_flag
import lat.medicina.shared.resources.ar_flag
import lat.medicina.shared.resources.us_flag
import lat.medicina.shared.resources.es_flag
import org.jetbrains.compose.resources.painterResource

// hero_mobile.png is authored 1080x608 (16:9); ratio must fit uncropped.
private const val MOBILE_HERO_ASPECT = 608f / 1080f

@Composable
fun IntroScreen(
    onStartQuiz: () -> Unit,
    modifier: Modifier = Modifier,
    savedInvoice: DebtInvoice? = null,
    onOpenSavedInvoice: ((DebtInvoice) -> Unit)? = null,
    onDisputeInvoice: (() -> Unit)? = null,
    onDismissSavedInvoice: (() -> Unit)? = null,
    showSavedInvoiceCard: Boolean = savedInvoice != null,
    isPrimaryActionLoading: Boolean = false,
) {
    val shimmerTransition = rememberInfiniteTransition(label = "hero_cta_shimmer")
    val shimmerPosition by shimmerTransition.animateFloat(
        initialValue = -500f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hero_cta_shimmer_position"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(BabyBlue)
            .verticalScroll(rememberScrollState())
    ) {
        val isMobileBanner = maxWidth < 600.dp
        val availableWidth = maxWidth - if (isMobileBanner) 8.dp else 48.dp
        val viewportBannerWidth = if (!isMobileBanner) {
            (maxHeight - 32.dp) * 1792f / 592f
        } else {
            availableWidth
        }
        val bannerWidth = if (isMobileBanner) {
            availableWidth
        } else {
            minOf(availableWidth, 1680.dp, viewportBannerWidth)
        }
        // Mobile hero is authored 16:9 (1080x608) and must fit uncropped;
        // desktop keeps the wide 3:1 banner.
        val bannerHeight = if (isMobileBanner) {
            bannerWidth * MOBILE_HERO_ASPECT
        } else {
            bannerWidth * 592f / 1792f
        }

        val ctaWidth = if (isMobileBanner) 116.dp else bannerWidth.coerceIn(180.dp, 220.dp)
        val ctaHeight = if (isMobileBanner) 32.dp else 48.dp
        val ctaStartPadding = if (isMobileBanner) 8.dp else 24.dp
        val ctaEndPadding = if (isMobileBanner) 8.dp else 20.dp
        val ctaBottomPadding = if (isMobileBanner) 8.dp else 20.dp

        val topBannerPadding = if (maxWidth >= 600.dp) 24.dp else 16.dp
        val onPrimaryAction: () -> Unit = action@{
            if (isPrimaryActionLoading) return@action
            if (savedInvoice != null) {
                onOpenSavedInvoice?.invoke(savedInvoice)
            } else {
                onStartQuiz()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topBannerPadding)
            ) {
                val bannerInteraction = remember { MutableInteractionSource() }
                val isBannerHovered by bannerInteraction.collectIsHoveredAsState()
                val isBannerPressed by bannerInteraction.collectIsPressedAsState()

                val bannerScale by animateFloatAsState(
                    targetValue = if (isBannerPressed) 0.995f else if (isBannerHovered) 1.018f else 1f,
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                    label = "banner_scale"
                )
                val bannerElevation by animateDpAsState(
                    targetValue = if (isBannerHovered) 16.dp else 4.dp,
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                    label = "banner_elevation"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(bannerWidth)
                        .height(bannerHeight)
                        .shadow(
                            elevation = bannerElevation,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .graphicsLayer {
                            scaleX = bannerScale
                            scaleY = bannerScale
                        }
                        .clickable(
                            interactionSource = bannerInteraction,
                            indication = null,
                            onClick = onPrimaryAction
                        )
                ) {
                    Image(
                        painter = painterResource(
                            if (isMobileBanner) Res.drawable.hero_mobile else Res.drawable.hero
                        ),
                        contentDescription = "Ilustración principal de MEDICINA.LAT",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                                start = ctaStartPadding,
                                end = ctaEndPadding,
                                bottom = ctaBottomPadding
                            )
                            .width(ctaWidth)
                            .height(ctaHeight)
                            .clip(RoundedCornerShape(if (isMobileBanner) 4.dp else 6.dp))
                            .background(HeroInk.copy(alpha = 0.28f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onPrimaryAction
                            )
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val shimmerBrush = Brush.linearGradient(
                            colors = listOf(
                                HeroCream.copy(alpha = 0.62f),
                                HeroCream,
                                HeroCream.copy(alpha = 0.62f)
                            ),
                            start = Offset(shimmerPosition - 180f, 0f),
                            end = Offset(shimmerPosition + 180f, 0f)
                        )

                        Text(
                            text = "60 segundos",
                            style = TextStyle(
                                brush = shimmerBrush,
                                fontSize = if (isMobileBanner) {
                                    MaterialTheme.typography.labelMedium.fontSize
                                } else {
                                    MaterialTheme.typography.labelLarge.fontSize
                                },
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = if (isMobileBanner) 0.4.sp else 0.8.sp,
                                textAlign = TextAlign.Center
                            )
                        )
                    }
                }
            }

            if (showSavedInvoiceCard && savedInvoice != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxSize()
                        .padding(
                            top = topBannerPadding + bannerHeight - if (isMobileBanner) 16.dp else 44.dp,
                            start = if (isMobileBanner) 4.dp else 16.dp,
                            end = if (isMobileBanner) 4.dp else 16.dp
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onDismissSavedInvoice?.invoke() }
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Card(
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = HeroCream),
                        border = BorderStroke(2.dp, HeroInk)
                    ) {
                        Column(
                            modifier = Modifier.padding(if (isMobileBanner) 10.dp else 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("MEDICINA.LAT • NOTIFICACIÓN FISCAL", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = HeroInk, textAlign = TextAlign.Center)
                            Text(
                                text = "¡Felicidades! Usted ya nos debe!",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = HeroInk,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "La deuda externa no se paga sola. Su cuota en menos de 60 segundos y descubra cuánto le toca aportar para sacar al país adelante.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                textAlign = TextAlign.Center
                            )
                            Text("N.º ${savedInvoice.invoiceNumber}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = InkMuted, textAlign = TextAlign.Center)
                            HorizontalDivider(color = HeroInk.copy(alpha = 0.35f))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text("TOTAL A PAGAR", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = HeroInk, textAlign = TextAlign.Left)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${formatUsd(savedInvoice.totalPayableUsd)} USD", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = StampRed, textAlign = TextAlign.Right, softWrap = false)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val invoiceCountry = savedInvoice.country
                                val flagPainter = when (invoiceCountry.code) {
                                    "VE" -> painterResource(Res.drawable.ve_flag)
                                    "AR" -> painterResource(Res.drawable.ar_flag)
                                    "US" -> painterResource(Res.drawable.us_flag)
                                    "ES" -> painterResource(Res.drawable.es_flag)
                                    "BO" -> painterResource(Res.drawable.bo_flag)
                                    "CL" -> painterResource(Res.drawable.cl_flag)
                                    "CO" -> painterResource(Res.drawable.co_flag)
                                    "CR" -> painterResource(Res.drawable.cr_flag)
                                    "DO" -> painterResource(Res.drawable.do_flag)
                                    "EC" -> painterResource(Res.drawable.ec_flag)
                                    "GT" -> painterResource(Res.drawable.gt_flag)
                                    "HN" -> painterResource(Res.drawable.hn_flag)
                                    "MX" -> painterResource(Res.drawable.mx_flag)
                                    "NI" -> painterResource(Res.drawable.ni_flag)
                                    "PA" -> painterResource(Res.drawable.pa_flag)
                                    "PE" -> painterResource(Res.drawable.pe_flag)
                                    "PY" -> painterResource(Res.drawable.py_flag)
                                    "SV" -> painterResource(Res.drawable.sv_flag)
                                    else -> painterResource(Res.drawable.ve_flag)
                                }
                                Image(
                                    painter = flagPainter,
                                    contentDescription = "${invoiceCountry.nameEs} flag",
                                    modifier = Modifier.width(36.dp).height(24.dp).clip(RoundedCornerShape(3.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Referencia base según la deuda pública del país seleccionado",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = InkMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                androidx.compose.material3.OutlinedButton(onClick = { onDisputeInvoice?.invoke() }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp), colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = HeroInk), border = BorderStroke(1.dp, HeroInk)) { Text("Disputar", fontWeight = FontWeight.Bold) }
                                androidx.compose.material3.Button(onClick = { onOpenSavedInvoice?.invoke(savedInvoice) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream)) { Text("Pagar", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }
        }
    }
}

