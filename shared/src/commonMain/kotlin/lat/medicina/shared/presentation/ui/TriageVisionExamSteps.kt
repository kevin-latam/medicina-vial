package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.medicina.shared.domain.model.AcuityLine
import lat.medicina.shared.domain.model.AstigmatismAnswer
import lat.medicina.shared.domain.model.AstigmatismPattern
import lat.medicina.shared.domain.model.DEFAULT_ACUITY_LINES
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.appTextFieldColors

private const val STEP_GAP_DP = 14
private const val CHART_PADDING_DP = 12
private const val CHART_BOTTOM_PADDING_DP = 6
private const val LETTER_SPACING = 6
private const val ROW_SIDE_CLEARANCE_DP = 32

/**
 * Step 5: distance-acuity screening.
 *
 * The holder reads the letters off the chart, largest line first, and reports the smallest line they
 * can resolve. A blank answer is a legitimate observation — it means the holder could not read that
 * line — so the field is never forced and the score simply counts the lines that matched.
 */
@Suppress("FunctionNaming")
@Composable
internal fun AcuityStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(STEP_GAP_DP.dp)) {
        Text(
            text = "Coloca la pantalla a unos 40–50 cm (largo del brazo). Con tus lentes si los " +
                "usas para manejar, escribe las 4 letras de cada línea que veas con claridad. " +
                "Si una línea se ve borrosa, déjala en blanco.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
        )
        AcuityChartCard(lines = DEFAULT_ACUITY_LINES)
        DEFAULT_ACUITY_LINES.forEachIndexed { index, line ->
            AcuityAnswerField(
                lineIndex = index,
                line = line,
                reading = uiState.acuityReadings[line.id].orEmpty(),
                onReadingChange = { value ->
                    onEvent(
                        TriageFormEvent.AcuityReadingChanged(
                            lineId = line.id,
                            reading = value
                                .filter(Char::isLetter)
                                .uppercase()
                                .take(line.answer.length),
                        ),
                    )
                },
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AcuityChartCard(lines: List<AcuityLine>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = HeroCream,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = CHART_PADDING_DP.dp,
                    end = CHART_PADDING_DP.dp,
                    top = CHART_PADDING_DP.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            lines.forEachIndexed { index, line ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = CHART_BOTTOM_PADDING_DP.dp),
                ) {
                    Text(
                        text = "L${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = InkMuted,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    Text(
                        text = line.answer.toSpacedLetters(),
                        fontSize = line.letterHeightSp.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = LETTER_SPACING.sp,
                        color = HeroInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = ROW_SIDE_CLEARANCE_DP.dp),
                    )
                }
            }
        }
    }
}

/**
 * Spaces the letters apart so each one can be judged on its own.
 *
 * Crowding is what makes an acuity chart hard near the threshold — letters that touch are easier to
 * confuse than the same letters standing alone — so the chart is spaced rather than printed solid.
 */
private fun String.toSpacedLetters(): String = trim().map(Char::uppercaseChar).joinToString(" ")

@Suppress("FunctionNaming")
@Composable
private fun AcuityAnswerField(
    lineIndex: Int,
    line: AcuityLine,
    reading: String,
    onReadingChange: (String) -> Unit,
) {
    val lineNumber = lineIndex + 1
    val sizeDescriptor = line.sizeLabelEs.ifBlank { "Línea $lineNumber" }
    OutlinedTextField(
        value = reading,
        onValueChange = onReadingChange,
        label = { Text("Línea $lineNumber · $sizeDescriptor", color = HeroInk) },
        placeholder = {
            Text("Escribe las ${line.answer.length} letras de la línea $lineNumber", color = InkMuted)
        },
        singleLine = true,
        colors = appTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Step 6: astigmatism screening.
 *
 * The holder compares the spokes to each other rather than measuring anything: with regular
 * astigmatism some spokes look darker or doubled, and which ones depends on the axis. The report is
 * therefore recorded as an observation, and the answers are ordered from normal to clearly
 * distorted so the held answer reads as a verdict at a glance.
 */
@Suppress("FunctionNaming")
@Composable
internal fun AstigmatismStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(STEP_GAP_DP.dp)) {
        Text(
            text = "Cubre un ojo y mira el centro del patrón. Con el otro ojo, indica si las líneas " +
                "se ven todas igual de nítidas o si algunas se ven más oscuras, borrosas o dobles.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = HeroCream,
            border = BorderStroke(1.5.dp, HeroInk),
        ) {
            AstigmatismPatternCanvas(modifier = Modifier.padding(CHART_PADDING_DP.dp))
        }
        Text(
            text = AstigmatismPattern.RADIAL.labelEs,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        LabeledChipRow(
            title = "¿Cómo ves el patrón?",
            options = AstigmatismAnswer.entries.map { it to it.labelEs },
            isSelected = { it == uiState.astigmatismAnswer },
            onSelect = { onEvent(TriageFormEvent.AstigmatismAnswerSelected(it)) },
        )
    }
}
