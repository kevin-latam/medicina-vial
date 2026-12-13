@file:Suppress("TooManyFunctions")

package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.appTextFieldColors

internal const val BUTTON_CORNER_DP = 10
internal const val DROPDOWN_MAX_HEIGHT_DP = 260
internal const val PREFIX_WIDTH_DP = 76
internal const val FIELD_HEIGHT_DP = 48
private const val SECTION_GAP_DP = 14
private const val MONTH_LABEL_OFFSET = 1
private const val MIN_BIRTH_YEAR = 1930
private const val MAX_BIRTH_YEAR = 2026

private val MONTHS = listOf(
    "01 - Ene", "02 - Feb", "03 - Mar", "04 - Abr",
    "05 - May", "06 - Jun", "07 - Jul", "08 - Ago",
    "09 - Sep", "10 - Oct", "11 - Nov", "12 - Dic",
).mapIndexed { index, label -> (index + MONTH_LABEL_OFFSET) to label }

private val BIRTH_YEARS = (MAX_BIRTH_YEAR downTo MIN_BIRTH_YEAR).toList()

/** Step 1: who the certificate belongs to. */
@Suppress("FunctionNaming")
@Composable
internal fun IdentityStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp)) {
        FullNameField(uiState = uiState, onEvent = onEvent)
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
    }
}

@Suppress("FunctionNaming")
@Composable
private fun FullNameField(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    OutlinedTextField(
        value = uiState.fullNameInput,
        onValueChange = { onEvent(TriageFormEvent.FullNameChanged(it)) },
        label = { Text("APELLIDOS, NOMBRES", color = HeroInk) },
        placeholder = { Text("GARCÍA PÉREZ, JUAN CARLOS", color = InkMuted) },
        isError = uiState.fullNameError != null,
        supportingText = uiState.fullNameError?.let { msg -> { Text(msg) } },
        singleLine = true,
        colors = appTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Step 2: the medical facts the certificate records. */
@Suppress("FunctionNaming")
@Composable
internal fun MedicalDataStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp)) {
        LabeledChipRow(
            title = "Sexo biológico",
            options = listOf(
                BiologicalSex.FEMALE to "Femenino (F)",
                BiologicalSex.MALE to "Masculino (M)",
            ),
            isSelected = { it == uiState.selectedSex },
            onSelect = { onEvent(TriageFormEvent.SexSelected(it)) },
        )
        LabeledChipRow(
            title = "Grupo sanguíneo",
            options = BloodType.entries.map { it to it.labelEs },
            isSelected = { it == uiState.bloodType },
            onSelect = { onEvent(TriageFormEvent.BloodTypeSelected(it)) },
        )
        LabeledChipRow(
            title = "¿Usa lentes correctivos?",
            options = listOf(false to "No", true to "Sí"),
            isSelected = { it == uiState.usesGlasses },
            onSelect = { onEvent(TriageFormEvent.UsesGlassesSelected(it)) },
        )
    }
}

/** Step 3: the grade of the licence the certificate is issued for. */
@Suppress("FunctionNaming")
@Composable
internal fun GradeStepContent(
    uiState: CertificateUiState,
    onEvent: (TriageFormEvent) -> Unit,
) {
    LabeledChipRow(
        title = "Grado de la licencia",
        options = CertificateGrade.entries.map { it to it.labelEs },
        isSelected = { it == uiState.certificateGrade },
        onSelect = { onEvent(TriageFormEvent.GradeSelected(it)) },
    )
}

@Suppress("FunctionNaming")
@Composable
private fun CedulaInputRow(
    prefix: CedulaPrefix,
    digits: String,
    error: String?,
    onPrefixSelect: (CedulaPrefix) -> Unit,
    onDigitsChange: (String) -> Unit,
) {
    val fieldColors = appTextFieldColors()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Cédula de identidad",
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
                placeholder = { Text("22.222.222", color = InkMuted, fontFamily = FontFamily.Monospace) },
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
            color = HeroCream,
            border = BorderStroke(1.dp, HeroInk),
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
        ?: selectedMonth.toString().padStart(2, '0')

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
internal fun SelectorFieldBox(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(FIELD_HEIGHT_DP.dp),
        shape = RoundedCornerShape(BUTTON_CORNER_DP.dp),
        color = HeroCream,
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

/**
 * A question whose answers are short, laid out as a wrapping row of chips instead of a
 * full-width dropdown: a dropdown would waste most of the row on options like "O+" or "M".
 */
@Suppress("FunctionNaming")
@Composable
internal fun <T> LabeledChipRow(
    title: String,
    options: List<Pair<T, String>>,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { (value, label) ->
                val selected = isSelected(value)
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(value) },
                    shape = RoundedCornerShape(8.dp),
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = HeroCream,
                        labelColor = HeroInk,
                        selectedContainerColor = HeroInk,
                        selectedLabelColor = HeroCream,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = HeroInk,
                        selectedBorderColor = HeroInk,
                        borderWidth = 1.5.dp,
                        selectedBorderWidth = 1.5.dp,
                    ),
                )
            }
        }
    }
}
