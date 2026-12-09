package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.DebtInvoice

interface InvoiceRepository {
    suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit>
    suspend fun getLatestInvoice(accessToken: String): Result<DebtInvoice?>
}
