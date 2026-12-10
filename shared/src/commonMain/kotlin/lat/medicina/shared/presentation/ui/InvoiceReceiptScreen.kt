package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.presentation.InvoiceSaveState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.ar
import lat.medicina.shared.resources.es
import lat.medicina.shared.resources.us
import lat.medicina.shared.resources.ve
import org.jetbrains.compose.resources.painterResource

@Composable
fun InvoiceReceiptScreen(
    invoice: DebtInvoice,
    accessToken: String?,
    saveState: InvoiceSaveState,
    onSaveInvoice: (DebtInvoice, String?) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(invoice.invoiceNumber) { mutableStateOf(false) }
    var paymentRequested by remember(invoice.invoiceNumber) { mutableStateOf(false) }
    val currentOnSaveInvoice by rememberUpdatedState(onSaveInvoice)

    LaunchedEffect(invoice.invoiceNumber, accessToken) {
        currentOnSaveInvoice(invoice, accessToken)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = HeroCream),
            border = BorderStroke(2.dp, HeroInk),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "FACTURA OFICIAL DE DEUDA SOBERANA",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = when (invoice.country.code) {
                            "VE" -> painterResource(Res.drawable.ve)
                            "AR" -> painterResource(Res.drawable.ar)
                            "US" -> painterResource(Res.drawable.us)
                            "ES" -> painterResource(Res.drawable.es)
                            else -> painterResource(Res.drawable.ve)
                        },
                        contentDescription = "${invoice.country.code} flag",
                        modifier = Modifier
                            .width(36.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "N.º ${invoice.invoiceNumber} • ${invoice.country.code} • ${invoice.country.nameEs}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(12.dp))

                // Base quota row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "Cuota base per cápita",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatUsd(invoice.basePerCapitaUsd),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(12.dp))

                // Itemized modifiers
                invoice.lineItems.forEach { item ->
                    val isSurcharge = item.amountUsd >= 0
                    val accentColor = if (isSurcharge) HeroInk else HeroDeepBlue
                    val pctLabel = if (item.percentageChange >= 0) {
                        "+${item.percentageChange}%"
                    } else {
                        "${item.percentageChange}%"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = item.descriptionEs,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = pctLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                        }
                        Text(
                            text = formatUsd(item.amountUsd, showSign = true),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "TOTAL A PAGAR",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Left
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${formatUsd(invoice.totalPayableUsd)} USD",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            color = HeroInk,
                            textAlign = TextAlign.Right,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Plan de financiamiento a 40 años (480 cuotas): ${formatUsd(invoice.monthlyInstallment40YearsUsd)} USD / mes",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = InkMuted
                )

                Spacer(modifier = Modifier.height(16.dp))

                when (saveState) {
                    InvoiceSaveState.Saving -> Text("Guardando factura en tu cuenta…", style = MaterialTheme.typography.bodySmall, color = InkMuted, textAlign = TextAlign.Center)
                    InvoiceSaveState.Saved -> Text(
                        text = "Factura guardada en tu cuenta",
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroDeepBlue,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    is InvoiceSaveState.Error -> Text(
                        text = (saveState as InvoiceSaveState.Error).message,
                        style = MaterialTheme.typography.bodySmall,
                        color = HeroInk,
                        textAlign = TextAlign.Center,
                    )
                    InvoiceSaveState.Idle -> Unit
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = { paymentRequested = true },
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroInk,
                contentColor = HeroCream
            )
        ) {
            Text("Pagar deuda", fontWeight = FontWeight.Bold)
        }

        if (paymentRequested) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pagos en línea disponibles próximamente.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(buildShareSummary(invoice)))
                    copied = true
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
                border = BorderStroke(1.dp, HeroInk)
            ) {
                Text(
                    text = if (copied) "Copiado" else "Compartir",
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
                border = BorderStroke(1.dp, HeroInk)
            ) {
                Text(
                    text = "Disputar",
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun buildShareSummary(invoice: DebtInvoice): String = buildString {
    appendLine("FACTURA OFICIAL DE DEUDA SOBERANA #${invoice.invoiceNumber}")
    appendLine("${invoice.country.code} • ${invoice.country.nameEs}")
    appendLine("Total a pagar: ${formatUsd(invoice.totalPayableUsd)} USD")
    appendLine("480 cuotas mensuales de ${formatUsd(invoice.monthlyInstallment40YearsUsd)} USD")
    append("Calcula la tuya en medicina.lat")
}

