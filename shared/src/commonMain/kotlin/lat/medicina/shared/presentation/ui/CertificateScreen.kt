package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.computeCountdownParts
import lat.medicina.shared.domain.model.formatEpochMsAsDdMmYyyy
import lat.medicina.shared.domain.service.currentEpochMillis
import lat.medicina.shared.domain.service.getBrowserOrigin
import lat.medicina.shared.presentation.HomeExamEvent
import lat.medicina.shared.presentation.HomeExamUiState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant

private const val MAX_CERT_WIDTH_DP = 560
private const val CARD_CORNER_DP = 16
private const val BORDER_DP = 2
private const val CONTENT_PADDING_DP = 8
private const val VERTICAL_OUTER_PADDING_DP = 24
private const val SECTION_GAP_DP = 14
private const val PICKUP_LETTER_SPACING_SP = 4
private const val PILL_CORNER_PERCENT = 50
private const val COUNTDOWN_TICK_MS = 1_000L
private const val TWO_DIGIT_PAD = 2

data class CertificateScreenActions(
    val onCopyPickupCode: (String) -> Unit,
    val onHomeExamEvent: (HomeExamEvent) -> Unit = {},
    val onRefresh: () -> Unit,
    val onBackHome: () -> Unit,
)

@Suppress("FunctionNaming")
@Composable
fun CertificateScreen(
    certificate: CertificateEntitlement,
    isOfflineCache: Boolean,
    actions: CertificateScreenActions,
    modifier: Modifier = Modifier,
    homeExamState: HomeExamUiState = HomeExamUiState(),
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CONTENT_PADDING_DP.dp, vertical = VERTICAL_OUTER_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MAX_CERT_WIDTH_DP.dp)
                .fillMaxWidth(),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(CARD_CORNER_DP.dp),
                colors = CardDefaults.cardColors(containerColor = HeroCream),
                border = BorderStroke(BORDER_DP.dp, HeroInk),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            ) {
                SelectionContainer {
                    CertificateCardContent(
                        certificate = certificate,
                        isOfflineCache = isOfflineCache,
                        homeExamState = homeExamState,
                        actions = actions,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            CertificateFooterButtons(
                onBackHome = actions.onBackHome,
                onRefresh = actions.onRefresh,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateCardContent(
    certificate: CertificateEntitlement,
    isOfflineCache: Boolean,
    homeExamState: HomeExamUiState,
    actions: CertificateScreenActions,
) {
    val isPhysicalClaimed = certificate.status == CertificateStatus.PHYSICAL_CLAIMED
    Column(
        modifier = Modifier.padding(CONTENT_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CertificateHeader(isPhysicalClaimed = isPhysicalClaimed, isOfflineCache = isOfflineCache)
        if (!isPhysicalClaimed && certificate.entitlementExpiresAtEpochMs != null) {
            TempValidityCountdownBadge(expiresAtEpochMs = certificate.entitlementExpiresAtEpochMs)
        }
        CertificateHolderSummary(certificate = certificate)
        HorizontalDivider(color = HeroInk.copy(alpha = 0.25f))
        certificate.passToken?.let { token ->
            val origin = getBrowserOrigin().takeIf { it.startsWith("http") } ?: "https://medicina.lat"
            QrCodeCanvas(payload = "$origin/#verify?t=$token")
            Text(
                text = "Pase digital firmado · Escanea el QR para verificar validez en calle",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                textAlign = TextAlign.Center,
            )
        }
        if (!isPhysicalClaimed) {
            if (!certificate.pickupCode.isNullOrBlank()) {
                PickupCodeSection(
                    pickupCode = certificate.pickupCode,
                    officeAddress = certificate.officeAddress,
                    pickupInstructions = certificate.pickupInstructions,
                    onCopyPickupCode = actions.onCopyPickupCode,
                )
            }
            HomeExamSection(
                state = homeExamState,
                onEvent = actions.onHomeExamEvent,
            )
        } else {
            Text(
                text = "Tu certificado físico asignado ya fue retirado en oficina.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateHolderSummary(certificate: CertificateEntitlement) {
    val validUntil = certificate.entitlementExpiresAtEpochMs?.let(::formatEpochMsAsDdMmYyyy)
    if (certificate.holderFullName.isBlank() && certificate.holderCedula.isBlank() && validUntil == null) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (certificate.holderFullName.isNotBlank()) {
                Text(
                    text = certificate.holderFullName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = HeroInk,
                    textAlign = TextAlign.Center,
                )
            }
            if (certificate.holderCedula.isNotBlank()) {
                Text(
                    text = "C.I. ${certificate.holderCedula}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = HeroInk,
                )
            }
            if (validUntil != null) {
                Text(
                    text = "Válido hasta: $validUntil (30 días temporal)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = InkMuted,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TempValidityCountdownBadge(expiresAtEpochMs: Long) {
    var nowMs by remember { mutableLongStateOf(currentEpochMillis()) }
    LaunchedEffect(expiresAtEpochMs) {
        while (true) {
            nowMs = currentEpochMillis()
            delay(COUNTDOWN_TICK_MS)
        }
    }
    val parts = computeCountdownParts(expiresAtEpochMs = expiresAtEpochMs, nowEpochMs = nowMs)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = HeroInk,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "VALIDEZ TEMPORAL RESTANTE (30 DÍAS)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = HeroCream,
            )
            if (parts.isExpired) {
                Text(
                    text = "VENCIDO",
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = HeroCream,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CountdownUnitBox(parts.days.toString().padStart(TWO_DIGIT_PAD, '0'), "DÍAS", Modifier.weight(1f))
                    CountdownUnitBox(parts.hours.toString().padStart(TWO_DIGIT_PAD, '0'), "HRS", Modifier.weight(1f))
                    CountdownUnitBox(parts.minutes.toString().padStart(TWO_DIGIT_PAD, '0'), "MIN", Modifier.weight(1f))
                    CountdownUnitBox(parts.seconds.toString().padStart(TWO_DIGIT_PAD, '0'), "SEG", Modifier.weight(1f))
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CountdownUnitBox(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = HeroInk,
        border = BorderStroke(1.dp, HeroCream.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroCream,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = HeroCream.copy(alpha = 0.8f),
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateFooterButtons(
    onBackHome: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onBackHome,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroCream,
                contentColor = HeroInk,
            ),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Inicio", fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = onRefresh,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroInk,
                contentColor = HeroCream,
            ),
        ) {
            Text("Actualizar", fontWeight = FontWeight.Bold)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateHeader(
    isPhysicalClaimed: Boolean,
    isOfflineCache: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "CERTIFICADO MÉDICO VIAL",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Surface(
            shape = RoundedCornerShape(PILL_CORNER_PERCENT),
            color = HeroDeepBlue,
        ) {
            Text(
                text = if (isPhysicalClaimed) "FÍSICO RETIRADO" else "TEMPORAL VIGENTE",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = HeroCream,
            )
        }
        if (isOfflineCache) {
            Box(
                modifier = Modifier
                    .background(HeroInk.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Modo sin conexión · copia verificada en caché local",
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroInk,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PickupCodeSection(
    pickupCode: String,
    officeAddress: String,
    pickupInstructions: String,
    onCopyPickupCode: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "CÓDIGO DE RETIRO EN OFICINA",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = InkMuted,
            )
            Text(
                text = pickupCode,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = PICKUP_LETTER_SPACING_SP.sp,
                color = HeroInk,
            )
            OutlinedButton(
                onClick = { onCopyPickupCode(pickupCode) },
                border = BorderStroke(1.dp, HeroDeepBlue),
            ) {
                Text("Copiar código", color = HeroDeepBlue, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = officeAddress,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            Text(
                text = pickupInstructions,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}
