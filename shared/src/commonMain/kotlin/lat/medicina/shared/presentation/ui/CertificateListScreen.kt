package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.formatEpochMsAsDdMmYyyy
import lat.medicina.shared.domain.model.formatRemainingCountdown
import lat.medicina.shared.domain.service.currentEpochMillis
import lat.medicina.shared.presentation.ui.theme.DiscountGreen
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant
import lat.medicina.shared.presentation.ui.theme.StampRed

private const val MAX_LIST_WIDTH_DP = 480
private const val CARD_CORNER_DP = 16
private const val PILL_CORNER_PERCENT = 50
private const val BUTTON_HEIGHT_DP = 48

@Suppress("FunctionNaming")
@Composable
fun CertificateListScreen(
    certificates: List<CertificateEntitlement>,
    onSelectCertificate: (CertificateEntitlement) -> Unit,
    onNewCertificate: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = MAX_LIST_WIDTH_DP.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "CERTIFICADOS MÉDICOS",
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroCream,
            )
            if (certificates.isEmpty()) {
                EmptyCertificatesCard(onNewCertificate = onNewCertificate)
            } else {
                certificates.forEach { cert ->
                    CertificateListItemCard(
                        certificate = cert,
                        onClick = { onSelectCertificate(cert) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBackHome,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
                    border = BorderStroke(1.dp, HeroInk),
                ) {
                    Text("Inicio", color = HeroInk, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onNewCertificate,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
                ) {
                    Text("+ Nuevo certificado", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListItemCard(
    certificate: CertificateEntitlement,
    onClick: () -> Unit,
) {
    val isClaimed = certificate.status == CertificateStatus.PHYSICAL_CLAIMED
    val expiresMs = certificate.entitlementExpiresAtEpochMs
    val expiryText = expiresMs?.let { ms ->
        val dateStr = formatEpochMsAsDdMmYyyy(ms)
        val remaining = formatRemainingCountdown(ms, currentEpochMillis())
        "Vence: $dateStr · $remaining"
    } ?: "Vigencia pendiente"

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(2.dp, HeroInk),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CertificateListItemBadges(grade = certificate.certificateGrade, isClaimed = isClaimed)
            if (certificate.holderFullName.isNotBlank()) {
                Text(
                    text = certificate.holderFullName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = HeroInk,
                )
            }
            if (certificate.holderCedula.isNotBlank()) {
                Text(
                    text = "C.I. ${certificate.holderCedula}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = InkMuted,
                )
            }
            Text(
                text = expiryText,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (isClaimed) InkMuted else StampRed,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListItemBadges(grade: Int, isClaimed: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = PaperVariant,
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text(
                text = "${grade}° GRADO",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
            )
        }
        Surface(
            shape = RoundedCornerShape(PILL_CORNER_PERCENT),
            color = if (isClaimed) HeroDeepBlue else DiscountGreen,
        ) {
            Text(
                text = if (isClaimed) "FÍSICO RETIRADO" else "TEMPORAL VIGENTE",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = HeroCream,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun EmptyCertificatesCard(onNewCertificate: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(2.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Aún no tienes certificados emitidos",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Solicita tu Certificado Médico Vial Temporal en menos de 60 segundos.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onNewCertificate,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
            ) {
                Text("Solicitar certificado", fontWeight = FontWeight.Bold)
            }
        }
    }
}
