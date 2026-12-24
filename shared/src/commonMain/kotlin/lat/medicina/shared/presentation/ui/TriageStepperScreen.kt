@file:Suppress("TooManyFunctions")

package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.TriageStep
import lat.medicina.shared.presentation.itemCount
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.visionIndex

/**
 * Shell of the triage questionnaire.
 *
 * The questionnaire is a sequence of focused screens: identity, medical data, grade, colour-vision
 * exam and payment. Only the content area scrolls; the step indicator and the navigation buttons
 * stay pinned so the holder always sees where they are and can always move on or back.
 *
 * The step counter, the progress bar, the form card and the footer buttons are all laid out by
 * [TriageFormGrid], which is the single place that decides the width and the horizontal padding of
 * the questionnaire. Keeping that decision in one composable is what guarantees the buttons line up
 * with the card instead of being a few dp wider or narrower.
 */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun TriageStepperScreen(
    uiState: CertificateUiState,
    step: TriageStep,
    canProceed: Boolean,
    onEvent: (TriageFormEvent) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BabyBlue),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(key(uiState.step) { rememberScrollState() })
                .padding(vertical = TriageFormMetrics.SECTION_SPACING_DP.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SelectionContainer {
                TriageFormGrid { widthModifier ->
                    Column(modifier = widthModifier) {
                        StepIndicator(step, uiState.visionIndex)
                        Spacer(modifier = Modifier.height(TriageFormMetrics.SECTION_SPACING_DP.dp))
                        TriageStepCard(step = step, uiState = uiState, onEvent = onEvent)
                    }
                }
            }
        }
        TriageStepFooter(
            step = step,
            canProceed = canProceed,
            onNext = onNext,
            onBack = onBack,
        )
    }
}

/**
 * Applies the questionnaire's one horizontal measure to [content].
 *
 * [content] receives the modifier that pins it to the shared column — max width, centred, with the
 * viewport's horizontal padding already applied — so callers must place it on the outermost layout
 * they emit. Everything the questionnaire shows goes through here, which is why the card and the
 * footer buttons cannot end up on different grids.
 */
@Suppress("FunctionNaming")
@Composable
internal fun TriageFormGrid(
    content: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val horizontalPadding = if (maxWidth < TriageFormMetrics.MOBILE_BREAKPOINT_DP.dp) {
            TriageFormMetrics.COMPACT_HORIZONTAL_PADDING_DP.dp
        } else {
            TriageFormMetrics.WIDE_HORIZONTAL_PADDING_DP.dp
        }
        // The padding is applied to the full-width wrapper and the capped column is centred
        // inside it, so the card, the indicator and the buttons share one centre line and the
        // whole form sits in the middle of the screen rather than against its left edge.
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = TriageFormMetrics.MAX_FORM_WIDTH_DP.dp)
                    .fillMaxWidth(),
            ) {
                content(Modifier.fillMaxWidth())
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StepIndicator(step: TriageStep, item: Int) {
    val stepNumber = step.ordinal + 1
    val totalSteps = TriageStep.entries.size
    Column(modifier = Modifier.fillMaxWidth()) {
        val detail = when (step) {
            TriageStep.COLOR_EXAM -> "LÁMINA"
            TriageStep.ACUITY_EXAM -> "LÍNEA"
            else -> null
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StepLabel("PASO $stepNumber DE $totalSteps")
            if (detail != null) StepLabel("$detail ${item + 1} DE ${step.itemCount}")
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { (step.ordinal + (item + 1f) / step.itemCount) / totalSteps },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = HeroInk,
            trackColor = HeroCream.copy(alpha = 0.45f),
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StepLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        color = HeroInk,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun TriageStepCard(
    step: TriageStep,
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TriageFormMetrics.CARD_CORNER_DP.dp),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(TriageFormMetrics.CARD_BORDER_DP.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(TriageFormMetrics.CARD_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = step.titleEs,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = HeroInk,
            )
            when (step) {
                TriageStep.IDENTITY -> IdentityStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.MEDICAL_DATA -> MedicalDataStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.GRADE -> GradeStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.VISION_SETUP -> VisionSetup()
                TriageStep.COLOR_EXAM -> ColorVisionStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.ACUITY_EXAM -> AcuityStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.ASTIGMATISM_EXAM -> AstigmatismStepContent(uiState = uiState, onEvent = onEvent)
                TriageStep.PAYMENT -> PaymentStepContent(uiState = uiState, onEvent = onEvent)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageStepFooter(
    step: TriageStep,
    canProceed: Boolean,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    // The blue bar spans the full width so the controls read as a footer, while the buttons inside
    // are laid out by the same TriageFormGrid as the card above them.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BabyBlue)
            .padding(vertical = TriageFormMetrics.SECTION_SPACING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TriageFormGrid { widthModifier ->
            Row(
                modifier = widthModifier,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBack,
                    shape = RoundedCornerShape(TriageFormMetrics.CARD_CORNER_DP.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
                    border = BorderStroke(1.dp, HeroInk),
                    modifier = Modifier.weight(1f).height(TriageFormMetrics.BUTTON_HEIGHT_DP.dp),
                ) {
                    Text("Atrás", fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onNext,
                    enabled = canProceed,
                    shape = RoundedCornerShape(TriageFormMetrics.CARD_CORNER_DP.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HeroInk,
                        contentColor = HeroCream,
                        disabledContainerColor = HeroInk.copy(alpha = 0.38f),
                        disabledContentColor = HeroCream.copy(alpha = 0.6f),
                    ),
                    modifier = Modifier.weight(1f).height(TriageFormMetrics.BUTTON_HEIGHT_DP.dp),
                ) {
                    Text(
                        text = when (step) {
                            TriageStep.VISION_SETUP -> "Empezar"
                            TriageStep.PAYMENT -> "Pagar"
                            else -> "Siguiente"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
