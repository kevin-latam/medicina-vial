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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.formatEpochMsAsDdMmYyyy
import lat.medicina.shared.domain.model.formatRemainingCountdown
import lat.medicina.shared.domain.service.currentEpochMillis
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant
import lat.medicina.shared.presentation.ui.theme.StampRed

private const val MAX_LIST_WIDTH_DP = 760
private const val CARD_CORNER_DP = 16
private const val PILL_CORNER_PERCENT = 50
private const val BUTTON_HEIGHT_DP = 48

@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun CertificateListScreen(
    certificates: List<CertificateEntitlement>,
    onSelectCertificate: (CertificateEntitlement) -> Unit,
    onDeleteCertificate: (String) -> Unit,
    onNewCertificate: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier,
    isDeletingData: Boolean = false,
) {
    var pendingDeletion by remember { mutableStateOf<CertificateEntitlement?>(null) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 24.dp),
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
                        onDelete = { pendingDeletion = cert },
                        isDeletingData = isDeletingData,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            CertificateListButtons(onBackHome = onBackHome, onNewCertificate = onNewCertificate)
        }
    }
    pendingDeletion?.let { certificate ->
        DeleteCertificateDialog(
            certificate = certificate,
            onDismiss = { pendingDeletion = null },
            onConfirm = {
                pendingDeletion = null
                onDeleteCertificate(certificate.certId)
            },
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListButtons(onBackHome: () -> Unit, onNewCertificate: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onBackHome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroCream, contentColor = HeroInk),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Inicio", fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = onNewCertificate,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            Text("+ Nuevo", fontWeight = FontWeight.Bold)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DeleteCertificateDialog(
    certificate: CertificateEntitlement,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroCream,
        titleContentColor = HeroInk,
        textContentColor = HeroInk,
        title = { Text("¿Eliminar este certificado?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (certificate.holderFullName.isNotBlank()) Text(certificate.holderFullName)
                if (certificate.holderCedula.isNotBlank()) Text("C.I. ${certificate.holderCedula}")
                Text("Grado ${certificate.certificateGrade} · ${certificate.certId}")
                Text(
                    "Se invalidará este certificado y se eliminará su evaluación médica asociada. " +
                        "Esta acción no se puede deshacer.",
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StampRed, contentColor = HeroCream),
            ) {
                Text("Sí, eliminar certificado", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, border = BorderStroke(1.dp, HeroInk)) {
                Text("Cancelar", color = HeroInk)
            }
        },
    )
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListItemCard(
    certificate: CertificateEntitlement,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    isDeletingData: Boolean,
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
            CertificateListItemHeader(certificate, isClaimed, onDelete, isDeletingData)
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
                color = HeroInk,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListItemHeader(
    certificate: CertificateEntitlement,
    isClaimed: Boolean,
    onDelete: () -> Unit,
    isDeletingData: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CertificateListItemBadges(
            grade = certificate.certificateGrade,
            isClaimed = isClaimed,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDelete,
            enabled = !isDeletingData,
            modifier = Modifier.semantics {
                contentDescription = "Eliminar certificado ${certificate.holderFullName} ${certificate.certId}"
            },
        ) {
            DeleteIcon(tint = if (isDeletingData) InkMuted else StampRed)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CertificateListItemBadges(grade: Int, isClaimed: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = PaperVariant,
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text(
                text = "GRADO $grade",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
            )
        }
        Surface(
            shape = RoundedCornerShape(PILL_CORNER_PERCENT),
            color = HeroDeepBlue,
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
