package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.PaymentMethod
import lat.medicina.shared.domain.model.formatVes
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.StampRed
import lat.medicina.shared.presentation.ui.theme.appTextFieldColors

private const val READINESS_GAP_DP = 8
private const val FIELD_GAP_DP = 14

/**
 * Final step: payment.
 *
 * The holder pays with Pago Móvil and types the reference of the transfer. The reference is what
 * ties the transfer to the certificate, so it is required before the request is submitted; the
 * total is the certificate fee, and the optional home-exam delivery is priced separately later in
 * the flow, which is why it is not part of this total.
 */
@Suppress("FunctionNaming")
@Composable
internal fun PaymentStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FIELD_GAP_DP.dp)) {
        PaymentFeeCard(baseAmountVes = uiState.pricing.baseAmountVes)
        PaymentReferenceField(uiState = uiState, onEvent = onEvent)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PaymentFeeCard(baseAmountVes: Double) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = HeroCream,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(READINESS_GAP_DP.dp),
        ) {
            Text(
                text = "Total del certificado",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = InkMuted,
            )
            Text(
                text = formatVes(baseAmountVes),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
            )
            Text(
                text = "El examen a domicilio se paga aparte, después de obtener tu certificado.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PaymentReferenceField(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    OutlinedTextField(
        value = uiState.paymentReference,
        onValueChange = { onEvent(TriageFormEvent.PaymentReferenceChanged(it)) },
        label = { Text("Referencia de tu ${uiState.paymentMethod.labelEs}", color = HeroInk) },
        placeholder = { Text("0000-0000-0000", color = InkMuted) },
        isError = uiState.paymentReferenceError != null,
        supportingText = paymentSupportingText(uiState),
        singleLine = true,
        colors = appTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun paymentSupportingText(uiState: CertificateUiState): (@Composable () -> Unit)? =
    uiState.paymentReferenceError?.let { message -> { Text(message, color = StampRed) } }
        ?: { Text(transferInstructions(uiState.paymentMethod), color = InkMuted) }

private fun transferInstructions(method: PaymentMethod): String = when (method) {
    PaymentMethod.PAGO_MOVIL -> "Transfiere por Pago Móvil y coloca aquí la referencia."
    PaymentMethod.ZELLE -> "Transfiere por Zelle y coloca aquí la referencia del envío."
}
