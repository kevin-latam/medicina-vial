package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.formatEpochMsAsDdMmYyyy
import lat.medicina.shared.domain.model.formatRemainingCountdown
import lat.medicina.shared.domain.service.currentEpochMillis
import lat.medicina.shared.presentation.VerifyCertificateUiState
import lat.medicina.shared.presentation.ui.theme.DiscountGreen
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant
import lat.medicina.shared.presentation.ui.theme.StampRed

private const val MAX_VERIFY_WIDTH_DP = 460
private const val CARD_CORNER_DP = 16
private const val BORDER_DP = 2
private const val PADDING_DP = 16
private const val VERTICAL_PADDING_DP = 24
private const val PILL_CORNER_PERCENT = 50

@Suppress("FunctionNaming")
@Composable
fun VerifyCertificateScreen(
    uiState: VerifyCertificateUiState,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        is VerifyCertificateUiState.Loading -> CalculatingScreen(
            statusMessageEs = "Verificando autenticidad del certificado…",
            modifier = modifier,
        )
        is VerifyCertificateUiState.Error -> VerifyCardContainer(modifier = modifier) {
            Text(
                text = "VERIFICACIÓN DE CERTIFICADO",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
            )
            Surface(shape = RoundedCornerShape(PILL_CORNER_PERCENT), color = StampRed) {
                Text(
                    text = "ERROR DE CONEXIÓN",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = HeroCream,
                )
            }
            Text(
                text = uiState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            VerifyActionButton(label = "Reintentar", onClick = onRetry)
            VerifyActionButton(label = "Ir al inicio", onClick = onGoHome)
        }
        is VerifyCertificateUiState.Verified -> VerifyResultContent(
            result = uiState.result,
            onGoHome = onGoHome,
            modifier = modifier,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VerifyResultContent(
    result: CertificateVerificationResult,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VerifyCardContainer(modifier = modifier) {
        Text(
            text = "VERIFICACIÓN OFICIAL · MEDICINA.LAT",
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Surface(
            shape = RoundedCornerShape(PILL_CORNER_PERCENT),
            color = if (result.valid) DiscountGreen else StampRed,
        ) {
            Text(
                text = if (result.valid) "CERTIFICADO VÁLIDO" else "NO VÁLIDO / VENCIDO",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = HeroCream,
            )
        }
        HorizontalDivider(color = HeroInk.copy(alpha = 0.25f))
        VerifyDetailsBox(result = result)
        VerifyActionButton(label = "Ir al inicio", onClick = onGoHome)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VerifyDetailsBox(result: CertificateVerificationResult) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = statusLabelEs(result.status),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            VerifyHolderMetadata(result = result)
            result.certRef?.let { ref ->
                Text(
                    text = "REF #$ref",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = InkMuted,
                )
            }
            result.officeAddress?.takeIf { result.valid && it.isNotBlank() }?.let { addr ->
                Text(addr, style = MaterialTheme.typography.bodySmall, color = InkMuted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VerifyHolderMetadata(result: CertificateVerificationResult) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        result.holderFullName?.takeIf { it.isNotBlank() }?.let { fullName ->
            Text(
                text = fullName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
        }
        result.holderCedula?.takeIf { it.isNotBlank() }?.let { cedula ->
            Text(
                text = "C.I. $cedula",
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = HeroInk,
            )
        }
        result.entitlementExpiresAtEpochMs?.let { expMs ->
            Text(
                text = "Válido hasta: ${formatEpochMsAsDdMmYyyy(expMs)} (30 días temporal)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = HeroInk,
            )
            if (result.valid) {
                Text(
                    text = "Restante: ${formatRemainingCountdown(expMs, currentEpochMillis())}",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = StampRed,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VerifyCardContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PADDING_DP.dp, vertical = VERTICAL_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(
            modifier = Modifier.widthIn(max = MAX_VERIFY_WIDTH_DP.dp).fillMaxWidth(),
            shape = RoundedCornerShape(CARD_CORNER_DP.dp),
            colors = CardDefaults.cardColors(containerColor = HeroCream),
            border = BorderStroke(BORDER_DP.dp, HeroInk),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        ) {
            SelectionContainer {
                Column(
                    modifier = Modifier.padding(PADDING_DP.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    content()
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun VerifyActionButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

private fun statusLabelEs(status: String): String = when (status) {
    "ACTIVE_TEMP" -> "Certificado Temporal Vigente · Apto para circulación"
    "PHYSICAL_CLAIMED" -> "Certificado Válido · Físico retirado en oficina"
    "EXPIRED" -> "Certificado vencido"
    "VOID" -> "Certificado anulado"
    else -> "No se encontró un certificado activo para este código QR"
}
