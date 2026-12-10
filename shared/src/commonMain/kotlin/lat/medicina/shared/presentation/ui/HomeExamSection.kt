package lat.medicina.shared.presentation.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.formatVes
import lat.medicina.shared.presentation.HomeExamEvent
import lat.medicina.shared.presentation.HomeExamUiState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.PaperVariant
import lat.medicina.shared.presentation.ui.theme.StampRed

private const val DELIVERY_YELLOW_HEX = 0xFFF7D969L
private val DeliveryYellowBg = Color(DELIVERY_YELLOW_HEX)
private val DeliveryCities = listOf("Distrito Capital")
private const val FIELD_CORNER_DP = 10
private const val PAY_BUTTON_HEIGHT_DP = 48

@Suppress("FunctionNaming")
@Composable
fun HomeExamSection(
    state: HomeExamUiState,
    onEvent: (HomeExamEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val existingDelivery = state.delivery
    if (existingDelivery != null) {
        HomeExamConfirmedBanner(delivery = existingDelivery, modifier = modifier)
        return
    }
    val formattedPrice = formatVes(state.deliveryAmountVes)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEvent(HomeExamEvent.ToggleExpanded(!state.isExpanded)) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    checked = state.isExpanded,
                    onCheckedChange = { onEvent(HomeExamEvent.ToggleExpanded(it)) },
                    colors = CheckboxDefaults.colors(
                        checkedColor = HeroInk,
                        checkmarkColor = HeroCream,
                        uncheckedColor = HeroInk,
                    ),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Solicitar examen a domicilio (+$formattedPrice)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = HeroInk,
                    )
                    Text(
                        text = "Recibe la evaluación médica y entrega física en tu dirección",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                    )
                }
            }
            AnimatedVisibility(visible = state.isExpanded) {
                HomeExamFormFields(
                    state = state,
                    formattedPrice = formattedPrice,
                    onEvent = onEvent,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun HomeExamFormFields(
    state: HomeExamUiState,
    formattedPrice: String,
    onEvent: (HomeExamEvent) -> Unit,
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = HeroCream,
        unfocusedContainerColor = HeroCream,
        focusedTextColor = HeroInk,
        unfocusedTextColor = HeroInk,
        focusedBorderColor = HeroInk,
        unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
        cursorColor = HeroInk,
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeExamCityDropdown(
            selectedCity = state.selectedCity,
            formattedPrice = formattedPrice,
            onCitySelect = { onEvent(HomeExamEvent.CitySelected(it)) },
        )
        OutlinedTextField(
            value = state.addressInput,
            onValueChange = { onEvent(HomeExamEvent.AddressChanged(it)) },
            label = { Text("Dirección exacta", color = HeroInk) },
            placeholder = { Text("Av. Francisco de Miranda, Edif. ..., Piso ...", color = InkMuted) },
            enabled = !state.isProcessingPayment,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.whatsappInput,
            onValueChange = { onEvent(HomeExamEvent.WhatsappChanged(it)) },
            label = { Text("Número de WhatsApp", color = HeroInk) },
            placeholder = { Text("+58 412 1234567", color = InkMuted) },
            singleLine = true,
            enabled = !state.isProcessingPayment,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        state.errorMessage?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = StampRed)
        }
        Button(
            onClick = { onEvent(HomeExamEvent.SubmitAndPay) },
            enabled = !state.isProcessingPayment,
            shape = RoundedCornerShape(FIELD_CORNER_DP.dp),
            modifier = Modifier.fillMaxWidth().height(PAY_BUTTON_HEIGHT_DP.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            if (state.isProcessingPayment) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = HeroCream)
            } else {
                Text("Pagar domicilio ($formattedPrice)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun HomeExamCityDropdown(
    selectedCity: String,
    formattedPrice: String,
    onCitySelect: (String) -> Unit,
) {
    var cityMenuOpen by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { cityMenuOpen = true },
            modifier = Modifier.fillMaxWidth().height(PAY_BUTTON_HEIGHT_DP.dp),
            shape = RoundedCornerShape(FIELD_CORNER_DP.dp),
            color = HeroCream,
            border = BorderStroke(1.5.dp, HeroInk),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$selectedCity (+$formattedPrice)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HeroInk,
                )
                DropdownChevronIcon()
            }
        }
        DropdownMenu(
            expanded = cityMenuOpen,
            onDismissRequest = { cityMenuOpen = false },
            containerColor = HeroCream,
        ) {
            DeliveryCities.forEach { city ->
                DropdownMenuItem(
                    text = { Text("$city (+$formattedPrice)", color = HeroInk) },
                    onClick = {
                        cityMenuOpen = false
                        onCitySelect(city)
                    },
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun HomeExamConfirmedBanner(
    delivery: HomeExamDelivery,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DeliveryYellowBg,
        border = BorderStroke(2.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "EXAMEN A DOMICILIO PAGADO (${formatVes(delivery.feeVes)})",
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "${delivery.city} · ${delivery.address}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "WhatsApp: ${delivery.whatsappNumber} · Estado: Coordinando visita",
                style = MaterialTheme.typography.labelSmall,
                color = HeroInk,
                textAlign = TextAlign.Center,
            )
        }
    }
}
