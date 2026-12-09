package lat.medicina.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import lat.medicina.shared.data.remote.dto.SavedInvoiceDto
import lat.medicina.shared.data.remote.dto.toCreateInvoiceDto
import lat.medicina.shared.data.remote.dto.toDomain
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.domain.repository.InvoiceRepository

class SupabaseInvoiceRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : InvoiceRepository {

    override suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit> = runCatching {
        val existing = client.get("${config.supabaseUrl.trimEnd('/')}/rest/v1/invoices") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            url {
                parameters.append("select", "invoice_id")
                parameters.append("invoice_id", "eq.${invoice.invoiceId}")
                parameters.append("limit", "1")
            }
        }.body<List<ExistingInvoiceIdDto>>()

        if (existing.isNotEmpty()) return@runCatching

        val response = client.post("${config.supabaseUrl.trimEnd('/')}/rest/v1/invoices") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            header("Prefer", "resolution=ignore-duplicates,return=minimal")
            contentType(ContentType.Application.Json)
            setBody(invoice.toCreateInvoiceDto())
        }

        if (!response.status.isSuccess()) {
            val details = response.bodyAsText()
            val duplicateKey = details.contains("23505") || details.contains("duplicate key") || details.contains("invoices_invoice_id_key") || details.contains("invoices_invoice_number_key")
            if (duplicateKey) return@runCatching
            error("Supabase no pudo guardar la factura (${response.status.value}): $details")
        }
    }

    override suspend fun getLatestInvoice(accessToken: String): Result<DebtInvoice?> = runCatching {
        val rows = client.get("${config.supabaseUrl.trimEnd('/')}/rest/v1/invoices") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            url {
                parameters.append("select", "*")
                parameters.append("order", "created_at.desc")
                parameters.append("limit", "1")
            }
        }.body<List<SavedInvoiceDto>>()

        rows.firstOrNull()?.toDomain()
    }

    @Serializable
    private data class ExistingInvoiceIdDto(val invoice_id: String)
}
