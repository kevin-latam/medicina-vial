package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.usecase.VerifyCertificatePassUseCase

sealed interface VerifyCertificateUiState {
    data object Loading : VerifyCertificateUiState
    data class Verified(val result: CertificateVerificationResult) : VerifyCertificateUiState
    data class Error(val message: String) : VerifyCertificateUiState
}

class VerifyCertificateViewModel(
    private val verifyCertificatePassUseCase: VerifyCertificatePassUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<VerifyCertificateUiState>(VerifyCertificateUiState.Loading)
    val uiState: StateFlow<VerifyCertificateUiState> = _uiState.asStateFlow()

    fun verify(token: String) {
        _uiState.value = VerifyCertificateUiState.Loading
        viewModelScope.launch {
            verifyCertificatePassUseCase(token).fold(
                onSuccess = { result ->
                    _uiState.value = VerifyCertificateUiState.Verified(result)
                },
                onFailure = { error ->
                    _uiState.value = VerifyCertificateUiState.Error(
                        message = error.message ?: "No se pudo verificar el certificado",
                    )
                },
            )
        }
    }
}
