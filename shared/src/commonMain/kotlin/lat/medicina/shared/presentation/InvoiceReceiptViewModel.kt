package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.domain.repository.InvoiceRepository

sealed interface InvoiceSaveState {
    data object Idle : InvoiceSaveState
    data object Saving : InvoiceSaveState
    data object Saved : InvoiceSaveState
    data class Error(val message: String) : InvoiceSaveState
}

class InvoiceReceiptViewModel(
    private val repository: InvoiceRepository,
) : ViewModel() {
    private val _saveState = MutableStateFlow<InvoiceSaveState>(InvoiceSaveState.Idle)
    val saveState: StateFlow<InvoiceSaveState> = _saveState.asStateFlow()
    private var savedInvoiceNumber: String? = null
    private val _latestInvoice = MutableStateFlow<DebtInvoice?>(null)
    val latestInvoice: StateFlow<DebtInvoice?> = _latestInvoice.asStateFlow()
    private val _isLoadingLatestInvoice = MutableStateFlow(false)
    val isLoadingLatestInvoice: StateFlow<Boolean> = _isLoadingLatestInvoice.asStateFlow()

    fun saveForAuthenticatedUser(invoice: DebtInvoice, accessToken: String?) {
        val token = accessToken?.trim().orEmpty()
        if (token.isEmpty()) {
            _saveState.update { InvoiceSaveState.Idle }
            return
        }
        if (savedInvoiceNumber == invoice.invoiceNumber) return
        if (_latestInvoice.value?.invoiceId == invoice.invoiceId) {
            _saveState.update { InvoiceSaveState.Saved }
            return
        }

        savedInvoiceNumber = invoice.invoiceNumber
        viewModelScope.launch {
            _saveState.update { InvoiceSaveState.Saving }
            repository.saveInvoice(invoice, token)
                .onSuccess {
                    _saveState.update { InvoiceSaveState.Saved }
                    _latestInvoice.value = invoice
                }
                .onFailure { error ->
                    savedInvoiceNumber = null
                    _saveState.update {
                        InvoiceSaveState.Error(error.message ?: "No se pudo guardar la factura")
                    }
                }
        }
    }

    fun loadLatestInvoice(accessToken: String?) {
        val token = accessToken?.trim().orEmpty()
        if (token.isEmpty()) {
            _isLoadingLatestInvoice.update { false }
            _latestInvoice.update { null }
            return
        }
        _isLoadingLatestInvoice.update { true }
        viewModelScope.launch {
            repository.getLatestInvoice(token)
                .onSuccess { invoice ->
                    _latestInvoice.update { invoice }
                    _isLoadingLatestInvoice.update { false }
                }
                .onFailure {
                    _latestInvoice.update { null }
                    _isLoadingLatestInvoice.update { false }
                }
        }
    }

    fun clearLatestInvoice() {
        _isLoadingLatestInvoice.update { false }
        _latestInvoice.update { null }
    }
}
