package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroIceBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant

private const val MAX_FORM_WIDTH_DP = 520
private const val MOBILE_BREAKPOINT_DP = 600
private const val CARD_CORNER_DP = 16
private const val CARD_BORDER_DP = 2
private const val CARD_PADDING_DP = 24
private const val SECTION_SPACING_DP = 16
private const val BUTTON_HEIGHT_DP = 48
private const val BUTTON_CORNER_DP = 10

data class TriageFormActions(
    val onDobChange: (String) -> Unit,
    val onSexSelect: (BiologicalSex) -> Unit,
    val onNext: () -> Unit,
    val onBack: () -> Unit,
)

@Suppress("FunctionNaming")
@Composable
fun TriageFormScreen(
    dateOfBirthInput: String,
    dateOfBirthError: String?,
    selectedSex: BiologicalSex,
    actions: TriageFormActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isMobile = maxWidth < MOBILE_BREAKPOINT_DP.dp
        val horizontalPad = if (isMobile) 16.dp else 32.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = CARD_PADDING_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(modifier = Modifier.widthIn(max = MAX_FORM_WIDTH_DP.dp).fillMaxWidth()) {
                    Text(
                        text = "TRIAJE · CERTIFICADO TEMPORAL",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = HeroCream,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
                        colors = CardDefaults.cardColors(containerColor = HeroCream),
                        border = BorderStroke(CARD_BORDER_DP.dp, HeroInk),
                    ) {
                        TriageFormCardBody(
                            dateOfBirthInput = dateOfBirthInput,
                            dateOfBirthError = dateOfBirthError,
                            selectedSex = selectedSex,
                            actions = actions,
                        )
                    }
                }
            }
            TriageFormButtons(
                onBack = actions.onBack,
                onNext = actions.onNext,
                modifier = Modifier
                    .widthIn(max = MAX_FORM_WIDTH_DP.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = horizontalPad, vertical = 12.dp),
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageFormCardBody(
    dateOfBirthInput: String,
    dateOfBirthError: String?,
    selectedSex: BiologicalSex,
    actions: TriageFormActions,
) {
    Column(
        modifier = Modifier.padding(CARD_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(SECTION_SPACING_DP.dp),
    ) {
        Text(
            text = "Datos básicos de triaje",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
        )
        Text(
            text = "Completa tus datos para reservar tu certificado físico asignado " +
                "y emitir tu pase temporal digital de circulación.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
        )
        OutlinedTextField(
            value = dateOfBirthInput,
            onValueChange = actions.onDobChange,
            label = { Text("Fecha de nacimiento (AAAA-MM-DD)", color = HeroInk) },
            placeholder = { Text("1992-05-18", color = InkMuted) },
            isError = dateOfBirthError != null,
            supportingText = dateOfBirthError?.let { msg -> { Text(msg) } },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = PaperVariant,
                unfocusedContainerColor = PaperVariant,
                focusedTextColor = HeroInk,
                unfocusedTextColor = HeroInk,
                focusedBorderColor = HeroInk,
                unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
                cursorColor = HeroInk,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        SexSelectorRow(selectedSex = selectedSex, onSexSelect = actions.onSexSelect)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageFormButtons(
    onBack: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onBack,
            shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
            modifier = Modifier
                .weight(1f)
                .height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Atrás", fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = onNext,
            shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
            modifier = Modifier
                .weight(1f)
                .height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroInk,
                contentColor = HeroCream,
            ),
        ) {
            Text("Siguiente", fontWeight = FontWeight.Bold)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun SexSelectorRow(
    selectedSex: BiologicalSex,
    onSexSelect: (BiologicalSex) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Sexo biológico",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SexOptionChip(
                label = "Femenino (F)",
                selected = selectedSex == BiologicalSex.FEMALE,
                onClick = { onSexSelect(BiologicalSex.FEMALE) },
                modifier = Modifier.weight(1f),
            )
            SexOptionChip(
                label = "Masculino (M)",
                selected = selectedSex == BiologicalSex.MALE,
                onClick = { onSexSelect(BiologicalSex.MALE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun SexOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(BUTTON_HEIGHT_DP.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) HeroInk else HeroIceBlue,
        border = BorderStroke(CARD_BORDER_DP.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) HeroCream else HeroInk,
            )
        }
    }
}
