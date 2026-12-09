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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted

private const val MAX_FORM_WIDTH_DP = 560
private const val CARD_CORNER_DP = 16
private const val CARD_BORDER_DP = 2
private const val CARD_PADDING_DP = 24
private const val SECTION_SPACING_DP = 16
private const val BUTTON_HEIGHT_DP = 48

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
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = CARD_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = MAX_FORM_WIDTH_DP.dp),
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
            text = "Triaje · Certificado Médico Vial Temporal",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
        )
        Text(
            text = "Completa tus datos básicos para reservar tu certificado físico asignado " +
                "y emitir tu pase temporal digital de circulación.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
        )
        OutlinedTextField(
            value = dateOfBirthInput,
            onValueChange = actions.onDobChange,
            label = { Text("Fecha de nacimiento (AAAA-MM-DD)") },
            placeholder = { Text("1992-05-18") },
            isError = dateOfBirthError != null,
            supportingText = dateOfBirthError?.let { msg -> { Text(msg) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SexSelectorRow(selectedSex = selectedSex, onSexSelect = actions.onSexSelect)
        Spacer(modifier = Modifier.height(4.dp))
        TriageFormButtons(onBack = actions.onBack, onNext = actions.onNext)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageFormButtons(
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier
                .weight(1f)
                .height(BUTTON_HEIGHT_DP.dp),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Volver", color = HeroInk)
        }
        Button(
            onClick = onNext,
            modifier = Modifier
                .weight(1f)
                .height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroDeepBlue,
                contentColor = Color.White,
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
        color = if (selected) HeroInk else Color.White,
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
