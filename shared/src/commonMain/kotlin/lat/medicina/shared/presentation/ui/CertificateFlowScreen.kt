package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.presentation.CertificateStep
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.HomeExamEvent
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.canProceedFrom
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk

private const val MAX_CARD_WIDTH_DP = 460
private const val CARD_PADDING_DP = 24

data class CertificateFlowActions(
    val onTriageEvent: (TriageFormEvent) -> Unit,
    val onTriageNext: () -> Unit = {},
    val onTriageBack: () -> Unit = {},
    val onHomeExamEvent: (HomeExamEvent) -> Unit = {},
    val onSelectCertificate: (CertificateEntitlement) -> Unit = {},
    val onDeleteCertificate: (String) -> Unit = {},
    val onNewCertificate: () -> Unit = {},
    val onSubmitTriage: () -> Unit = {},
    val onCancelPayment: () -> Unit,
    val onCopyPickupCode: (String) -> Unit,
    val onRefresh: () -> Unit,
    val onRetry: () -> Unit,
    val onBackHome: () -> Unit,
)

private data class StatusCardContent(
    val title: String,
    val message: String,
    val accentColor: Color,
    val primaryLabel: String,
    val onPrimary: () -> Unit,
    val onSecondary: () -> Unit,
)

@Suppress("FunctionNaming")
@Composable
fun CertificateFlowScreen(
    uiState: CertificateUiState,
    actions: CertificateFlowActions,
    modifier: Modifier = Modifier,
) {
    val certActions = CertificateScreenActions(
        onCopyPickupCode = actions.onCopyPickupCode,
        onHomeExamEvent = actions.onHomeExamEvent,
        onRefresh = actions.onRefresh,
        onBackHome = actions.onBackHome,
    )
    when (val step = uiState.step) {
        is CertificateStep.Loading -> CalculatingScreen(
            statusMessageEs = "Verificando tu certificado temporal…",
            modifier = modifier,
        )
        is CertificateStep.Triage -> TriageStepperScreen(
            uiState = uiState,
            step = step.step,
            canProceed = uiState.canProceedFrom(step.step),
            onEvent = actions.onTriageEvent,
            onNext = actions.onTriageNext,
            onBack = actions.onTriageBack,
            modifier = modifier,
        )
        is CertificateStep.CertificateList -> CertificateListScreen(
            certificates = step.certificates,
            onSelectCertificate = actions.onSelectCertificate,
            onDeleteCertificate = actions.onDeleteCertificate,
            isDeletingData = uiState.isDeletingData,
            onNewCertificate = actions.onNewCertificate,
            onBackHome = actions.onBackHome,
            modifier = modifier,
        )
        is CertificateStep.ProcessingPayment -> PaymentPendingContent(
            message = step.message,
            onCancelPayment = actions.onCancelPayment,
            modifier = modifier,
        )
        is CertificateStep.ActiveTemporary -> CertificateScreen(
            certificate = step.certificate,
            isOfflineCache = step.isOfflineCache,
            actions = certActions,
            modifier = modifier,
            homeExamState = uiState.homeExam,
        )
        is CertificateStep.PhysicalClaimed -> CertificateScreen(
            certificate = step.certificate,
            isOfflineCache = step.isOfflineCache,
            actions = certActions,
            modifier = modifier,
        )
        is CertificateStep.Rejected,
        is CertificateStep.Error,
        -> StatusMessageCard(content = statusContentFor(step, actions), modifier = modifier)
    }
}

private fun statusContentFor(
    step: CertificateStep,
    actions: CertificateFlowActions,
): StatusCardContent = when (step) {
    is CertificateStep.Rejected -> StatusCardContent(
        title = "Triaje no aprobado",
        message = step.messageEs,
        accentColor = HeroInk,
        primaryLabel = "Corregir datos",
        onPrimary = actions.onRetry,
        onSecondary = actions.onBackHome,
    )
    is CertificateStep.Error -> StatusCardContent(
        title = "No pudimos continuar",
        message = step.message,
        accentColor = HeroInk,
        primaryLabel = if (step.canRetry) "Reintentar" else "Volver al inicio",
        onPrimary = if (step.canRetry) actions.onRetry else actions.onBackHome,
        onSecondary = actions.onBackHome,
    )
    else -> error("Unexpected step for status card: $step")
}

@Suppress("FunctionNaming")
@Composable
private fun PaymentPendingContent(
    message: String,
    onCancelPayment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CalculatingScreen(
            statusMessageEs = message,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onCancelPayment,
            modifier = Modifier.padding(bottom = CARD_PADDING_DP.dp),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Cancelar y liberar reserva", color = HeroInk)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StatusMessageCard(
    content: StatusCardContent,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(CARD_PADDING_DP.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = MAX_CARD_WIDTH_DP.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = HeroCream),
            border = BorderStroke(2.dp, HeroInk),
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = content.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = content.accentColor,
                )
                Text(
                    text = content.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HeroInk,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = content.onPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HeroInk,
                        contentColor = HeroCream,
                    ),
                ) {
                    Text(content.primaryLabel, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = content.onSecondary,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, HeroInk),
                ) {
                    Text("Inicio", color = HeroInk)
                }
            }
        }
    }
}
