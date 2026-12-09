package lat.medicina.shared.data.remote.dto

import kotlinx.serialization.Serializable
import lat.medicina.shared.domain.model.CountryDebtProfile
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.domain.model.InvoiceLineItem

@Serializable
data class InvoiceLineItemDto(
    val description_es: String,
    val percentage_change: Int,
    val amount_usd: Double
)

@Serializable
data class CreateInvoiceDto(
    val invoice_id: String,
    val invoice_number: String,
    val country_code: String,
    val country_name_es: String,
    val base_per_capita_usd: Double,
    val line_items: List<InvoiceLineItemDto>,
    val total_payable_usd: Double,
    val monthly_installment_40_years_usd: Double
)

@Serializable
data class SavedInvoiceDto(
    val invoice_id: String,
    val invoice_number: String,
    val country_code: String,
    val country_name_es: String,
    val base_per_capita_usd: Double,
    val line_items: List<InvoiceLineItemDto>,
    val total_payable_usd: Double,
    val monthly_installment_40_years_usd: Double
)

fun DebtInvoice.toCreateInvoiceDto(): CreateInvoiceDto = CreateInvoiceDto(
    invoice_id = invoiceId,
    invoice_number = invoiceNumber,
    country_code = country.code,
    country_name_es = country.nameEs,
    base_per_capita_usd = basePerCapitaUsd,
    line_items = lineItems.map { item ->
        InvoiceLineItemDto(
            description_es = item.descriptionEs,
            percentage_change = item.percentageChange,
            amount_usd = item.amountUsd
        )
    },
    total_payable_usd = totalPayableUsd,
    monthly_installment_40_years_usd = monthlyInstallment40YearsUsd
)

fun SavedInvoiceDto.toDomain(): DebtInvoice = DebtInvoice(
    invoiceId = invoice_id,
    invoiceNumber = invoice_number,
    country = CountryDebtProfile(
        code = country_code,
        nameEs = country_name_es,
        flagEmoji = "",
        totalDebtUsd = 0.0,
        totalPopulation = 0,
        activeTaxpayerRatio = 0.0,
        dataSourceNoteEs = "",
        lastUpdatedYear = 0
    ),
    basePerCapitaUsd = base_per_capita_usd,
    lineItems = line_items.map { item ->
        InvoiceLineItem(
            descriptionEs = item.description_es,
            percentageChange = item.percentage_change,
            amountUsd = item.amount_usd
        )
    },
    totalPayableUsd = total_payable_usd,
    monthlyInstallment40YearsUsd = monthly_installment_40_years_usd
)
