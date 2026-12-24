package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.medicina.shared.domain.model.AstigmatismAnswer
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.NOT_VISIBLE
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.currentLine
import lat.medicina.shared.presentation.currentPlate
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroIceBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.appTextFieldColors

@Suppress("FunctionNaming")
@Composable
internal fun ColorVisionStepContent(uiState: CertificateUiState, onEvent: (TriageFormEvent) -> Unit) {
    val plate = uiState.currentPlate
    val reading = uiState.colorVisionReadings[plate.id]
    val choose = { value: String -> onEvent(TriageFormEvent.ColorVisionReadingChanged(plate.id, value)) }
    Text("${plate.instructionEs} Usa la pantalla sin filtros de color.", color = HeroInk)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        IshiharaPlateCanvas(plate, Modifier.widthIn(max = 206.dp))
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            plate.choices.forEach { number ->
                VisionChoice(number, reading == number, Modifier.weight(1f)) { choose(number) }
            }
        }
        VisionChoice("No distingo el número", reading == NOT_VISIBLE) { choose(NOT_VISIBLE) }
    }
    Text("Prueba orientativa, no diagnóstica.", style = MaterialTheme.typography.bodySmall)
}

@Suppress("FunctionNaming")
@Composable
private fun VisionChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        color = if (selected) HeroDeepBlue else HeroIceBlue,
        contentColor = if (selected) HeroCream else HeroInk,
        shape = shape,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun AcuityStepContent(uiState: CertificateUiState, onEvent: (TriageFormEvent) -> Unit) {
    val line = uiState.currentLine
    val reading = uiState.acuityReadings[line.id].orEmpty()
    val unreadable = reading == NOT_VISIBLE
    val choose = { value: String -> onEvent(TriageFormEvent.AcuityReadingChanged(line.id, value)) }
    Text(
        "Lee de izquierda a derecha. Mantén la pantalla a 40–50 cm y usa tus lentes habituales.",
        color = HeroInk,
    )
    DisableSelection {
        Text(
            line.answer,
            modifier = Modifier.fillMaxWidth(),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = line.letterHeightSp.sp,
            lineHeight = 76.sp,
            letterSpacing = 8.sp,
            textAlign = TextAlign.Center,
            color = HeroInk,
        )
    }
    OutlinedTextField(
        value = if (unreadable) "" else reading,
        onValueChange = { value ->
            choose(value.filter { it in 'a'..'z' || it in 'A'..'Z' }.uppercase().take(line.answer.length))
        },
        label = { Text("Escribe las ${line.answer.length} letras") },
        supportingText = { Text("Si no las distingues, no adivines.") },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
        ),
        singleLine = true,
        colors = appTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    VisionChoice("No puedo leer esta línea", unreadable) { choose(NOT_VISIBLE) }
}

@Suppress("FunctionNaming")
@Composable
internal fun AstigmatismStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Text(
        "Mira el centro con cada ojo por separado. Responde por el que ve menos nítido.",
        color = InkMuted,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        AstigmatismPatternCanvas(modifier = Modifier.widthIn(max = 160.dp))
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AstigmatismAnswer.entries.forEach { answer ->
            VisionChoice(answer.labelEs, uiState.astigmatismAnswer == answer) {
                onEvent(TriageFormEvent.AstigmatismAnswerSelected(answer))
            }
        }
    }
}
