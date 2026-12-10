@file:Suppress("TooManyFunctions")

package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.formatVes
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroIceBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant

private const val MAX_FORM_WIDTH_DP = 480
private const val MOBILE_BREAKPOINT_DP = 600
private const val CARD_CORNER_DP = 16
private const val CARD_BORDER_DP = 2
private const val CARD_PADDING_DP = 20
private const val SECTION_SPACING_DP = 14
private const val BUTTON_HEIGHT_DP = 48
private const val BUTTON_CORNER_DP = 10
private const val DROPDOWN_MAX_HEIGHT_DP = 260
private const val PREFIX_WIDTH_DP = 76
private const val MIN_BIRTH_YEAR = 1930
private const val MAX_BIRTH_YEAR = 2026
private const val MONTH_PAD = 2

private val MONTHS = listOf(
    "01 - Ene", "02 - Feb", "03 - Mar", "04 - Abr",
    "05 - May", "06 - Jun", "07 - Jul", "08 - Ago",
    "09 - Sep", "10 - Oct", "11 - Nov", "12 - Dic",
).mapIndexed { index, label -> (index + 1) to label }

private val BIRTH_YEARS = (MAX_BIRTH_YEAR downTo MIN_BIRTH_YEAR).toList()

data class TriageFormActions(
    val onEvent: (TriageFormEvent) -> Unit,
    val onNext: () -> Unit,
    val onBack: () -> Unit,
)

@Suppress("FunctionNaming")
@Composable
fun TriageFormScreen(
    uiState: CertificateUiState,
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
                        TriageFormCardBody(uiState = uiState, onEvent = actions.onEvent)
                    }
                }
            }
            TriageFormButtons(
                payLabel = "Pagar ${formatVes(uiState.pricing.baseAmountVes)}",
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
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(
        modifier = Modifier.padding(CARD_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(SECTION_SPACING_DP.dp),
    ) {
        Text(
            text = "Datos del titular",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
        )
        OutlinedTextField(
            value = uiState.fullNameInput,
            onValueChange = { onEvent(TriageFormEvent.FullNameChanged(it)) },
            label = { Text("APELLIDOS, NOMBRES", color = HeroInk) },
            placeholder = { Text("GARCÍA PÉREZ, JUAN CARLOS", color = InkMuted) },
            isError = uiState.fullNameError != null,
            supportingText = uiState.fullNameError?.let { msg -> { Text(msg) } },
            singleLine = true,
            colors = triageFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        CedulaInputRow(
            prefix = uiState.cedulaPrefix,
            digits = uiState.cedulaDigitsInput,
            error = uiState.cedulaError,
            onPrefixSelect = { onEvent(TriageFormEvent.CedulaPrefixSelected(it)) },
            onDigitsChange = { onEvent(TriageFormEvent.CedulaDigitsChanged(it)) },
        )
        BirthMonthYearRow(
            selectedMonth = uiState.birthMonth,
            selectedYear = uiState.birthYear,
            onMonthSelect = { onEvent(TriageFormEvent.BirthMonthSelected(it)) },
            onYearSelect = { onEvent(TriageFormEvent.BirthYearSelected(it)) },
        )
        TriageDropdownSelectors(uiState = uiState, onEvent = onEvent)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageDropdownSelectors(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SECTION_SPACING_DP.dp)) {
        LabeledDropdownRow(
            title = "Sexo biológico",
            selectedLabel = if (uiState.selectedSex == BiologicalSex.FEMALE) "Femenino (F)" else "Masculino (M)",
            options = listOf(BiologicalSex.FEMALE to "Femenino (F)", BiologicalSex.MALE to "Masculino (M)"),
            onSelect = { onEvent(TriageFormEvent.SexSelected(it)) },
        )
        LabeledDropdownRow(
            title = "Grupo sanguíneo",
            selectedLabel = uiState.bloodType.labelEs,
            options = BloodType.entries.map { it to it.labelEs },
            onSelect = { onEvent(TriageFormEvent.BloodTypeSelected(it)) },
        )
        LabeledDropdownRow(
            title = "¿Usa lentes correctivos?",
            selectedLabel = if (uiState.usesGlasses) "Sí" else "No",
            options = listOf(false to "No", true to "Sí"),
            onSelect = { onEvent(TriageFormEvent.UsesGlassesSelected(it)) },
        )
        LabeledDropdownRow(
            title = "Grado",
            selectedLabel = "${uiState.certificateGrade.shortLabel} Grado",
            options = CertificateGrade.entries.map { it to "${it.shortLabel} Grado" },
            onSelect = { onEvent(TriageFormEvent.GradeSelected(it)) },
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun <T> LabeledDropdownRow(
    title: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            SelectorFieldBox(label = selectedLabel, onClick = { expanded = true })
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = HeroCream,
                modifier = Modifier.heightIn(max = DROPDOWN_MAX_HEIGHT_DP.dp),
            ) {
                options.forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text(label, color = HeroInk) },
                        onClick = {
                            expanded = false
                            onSelect(value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun triageFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = PaperVariant,
    unfocusedContainerColor = PaperVariant,
    focusedTextColor = HeroInk,
    unfocusedTextColor = HeroInk,
    focusedBorderColor = HeroInk,
    unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
    cursorColor = HeroInk,
)

@Suppress("FunctionNaming")
@Composable
private fun CedulaInputRow(
    prefix: CedulaPrefix,
    digits: String,
    error: String?,
    onPrefixSelect: (CedulaPrefix) -> Unit,
    onDigitsChange: (String) -> Unit,
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = PaperVariant,
        unfocusedContainerColor = PaperVariant,
        focusedTextColor = HeroInk,
        unfocusedTextColor = HeroInk,
        focusedBorderColor = HeroInk,
        unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
        cursorColor = HeroInk,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Cédula de Identidad",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CedulaPrefixDropdown(prefix = prefix, onPrefixSelect = onPrefixSelect)
            OutlinedTextField(
                value = digits,
                onValueChange = onDigitsChange,
                placeholder = { Text("22.222.222", color = InkMuted) },
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun CedulaPrefixDropdown(
    prefix: CedulaPrefix,
    onPrefixSelect: (CedulaPrefix) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier.width(PREFIX_WIDTH_DP.dp).height(56.dp),
            shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
            color = HeroIceBlue,
            border = BorderStroke(CARD_BORDER_DP.dp, HeroInk),
        ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = prefix.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = HeroInk,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    DropdownChevronIcon()
                }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = HeroCream,
        ) {
            CedulaPrefix.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (option == CedulaPrefix.V) "V (Venezolano)" else "E (Extranjero)",
                            color = HeroInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    onClick = {
                        expanded = false
                        onPrefixSelect(option)
                    },
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun BirthMonthYearRow(
    selectedMonth: Int,
    selectedYear: Int,
    onMonthSelect: (Int) -> Unit,
    onYearSelect: (Int) -> Unit,
) {
    var monthMenuOpen by remember { mutableStateOf(false) }
    var yearMenuOpen by remember { mutableStateOf(false) }
    val monthLabel = MONTHS.firstOrNull { it.first == selectedMonth }?.second
        ?: selectedMonth.toString().padStart(MONTH_PAD, '0')

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Fecha de nacimiento (Mes / Año)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SelectorFieldBox(label = monthLabel, onClick = { monthMenuOpen = true })
                DropdownMenu(
                    expanded = monthMenuOpen,
                    onDismissRequest = { monthMenuOpen = false },
                    containerColor = HeroCream,
                    modifier = Modifier.heightIn(max = DROPDOWN_MAX_HEIGHT_DP.dp),
                ) {
                    MONTHS.forEach { (num, label) ->
                        DropdownMenuItem(
                            text = { Text(label, color = HeroInk) },
                            onClick = {
                                monthMenuOpen = false
                                onMonthSelect(num)
                            },
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                SelectorFieldBox(label = selectedYear.toString(), onClick = { yearMenuOpen = true })
                DropdownMenu(
                    expanded = yearMenuOpen,
                    onDismissRequest = { yearMenuOpen = false },
                    containerColor = HeroCream,
                    modifier = Modifier.heightIn(max = DROPDOWN_MAX_HEIGHT_DP.dp),
                ) {
                    BIRTH_YEARS.forEach { year ->
                        DropdownMenuItem(
                            text = { Text(year.toString(), color = HeroInk) },
                            onClick = {
                                yearMenuOpen = false
                                onYearSelect(year)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun SelectorFieldBox(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(BUTTON_HEIGHT_DP.dp),
        shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
        color = PaperVariant,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = HeroInk,
            )
            DropdownChevronIcon()
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TriageFormButtons(
    payLabel: String,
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
            modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
            border = BorderStroke(1.dp, HeroInk),
        ) {
            Text("Atrás", fontWeight = FontWeight.SemiBold)
        }
        Button(
            onClick = onNext,
            shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
            modifier = Modifier.weight(1f).height(BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            Text(payLabel, fontWeight = FontWeight.Bold)
        }
    }
}
