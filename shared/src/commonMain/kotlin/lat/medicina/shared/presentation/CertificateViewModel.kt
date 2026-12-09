package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.ProcessPaymentIntentUseCase
import lat.medicina.shared.domain.usecase.ReleaseCertificateUseCase
import lat.medicina.shared.domain.usecase.ReserveCertificateResult
import lat.medicina.shared.domain.usecase.SubmitTriageAndReserveUseCase

private const val PAYMENT_SIMULATION_MESSAGE = "Procesando pago… (simulación)"
private const val DOB_FORMAT_ERROR = "Ingresa una fecha válida en formato AAAA-MM-DD"
private const val SIGN_IN_REQUIRED_MESSAGE = "Inicia sesión con Google para obtener tu certificado temporal"

class CertificateViewModel(
    private val loadCertificateUseCase: LoadCertificateUseCase,
    private val submitTriageAndReserveUseCase: SubmitTriageAndReserveUseCase,
    private val processPaymentIntentUseCase: ProcessPaymentIntentUseCase,
    private val releaseCertificateUseCase: ReleaseCertificateUseCase,
    private val dateTimeProvider: DateTimeProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CertificateUiState())
    val uiState: StateFlow<CertificateUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<CertificateEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<CertificateEffect> = _effects.asSharedFlow()

    private var paymentJob: Job? = null
    private var attemptCounter: Int = 0

    fun onLoadEntitlement(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    step = CertificateStep.TriageCapture,
                    activeCertId = null,
                    activeIdempotencyKey = null,
                )
            }
            return
        }

        paymentJob?.cancel()
        _uiState.update { it.copy(step = CertificateStep.Loading) }
        viewModelScope.launch {
            val result = loadCertificateUseCase(userId = userId, accessToken = accessToken)
            result.fold(
                onSuccess = { loaded ->
                    val entitlement = loaded.entitlement
                    if (entitlement != null) {
                        _uiState.update {
                            it.copy(
                                step = entitlement.toCertificateStep(loaded.isFromOfflineCache),
                                activeCertId = entitlement.certId,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(step = CertificateStep.TriageCapture) }
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            step = CertificateStep.Error(
                                message = error.message ?: "No se pudo consultar tu certificado",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun onDobChange(raw: String) {
        _uiState.update {
            it.copy(
                dateOfBirthInput = raw,
                dateOfBirthError = null,
            )
        }
    }

    fun onSexSelect(sex: BiologicalSex) {
        _uiState.update { it.copy(selectedSex = sex) }
    }

    fun onSubmitTriage(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank() || accessToken.isNullOrBlank()) {
            _uiState.update {
                it.copy(step = CertificateStep.Error(message = SIGN_IN_REQUIRED_MESSAGE, canRetry = false))
            }
            return
        }

        val state = _uiState.value
        val parsedDob = CalendarDate.parseIsoOrNull(state.dateOfBirthInput)
        if (parsedDob == null) {
            _uiState.update { it.copy(dateOfBirthError = DOB_FORMAT_ERROR) }
            return
        }

        val idempotencyKey = state.activeIdempotencyKey
            ?: buildIdempotencyKey(userId, dateTimeProvider.nowEpochMs(), ++attemptCounter)
        val request = TriageRequest(
            dateOfBirth = parsedDob,
            sex = state.selectedSex,
        )

        paymentJob?.cancel()
        paymentJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    step = CertificateStep.ProcessingPayment(PAYMENT_SIMULATION_MESSAGE),
                    activeIdempotencyKey = idempotencyKey,
                )
            }
            executeReserveAndPayment(
                userId = userId,
                accessToken = accessToken,
                request = request,
                idempotencyKey = idempotencyKey,
            )
        }
    }

    fun onCancelPayment(accessToken: String?) {
        val certId = _uiState.value.activeCertId
        val key = _uiState.value.activeIdempotencyKey
        paymentJob?.cancel()
        paymentJob = null

        _uiState.update {
            it.copy(
                step = CertificateStep.TriageCapture,
                activeCertId = null,
                activeIdempotencyKey = null,
            )
        }

        if (!accessToken.isNullOrBlank() && !certId.isNullOrBlank() && !key.isNullOrBlank()) {
            viewModelScope.launch {
                releaseCertificateUseCase(
                    accessToken = accessToken,
                    certId = certId,
                    idempotencyKey = key,
                )
            }
        }
    }

    fun onCopyPickupCode(code: String) {
        _effects.tryEmit(CertificateEffect.CopyPickupCode(code))
        _effects.tryEmit(CertificateEffect.ShowSnackbar("Código de retiro copiado: $code"))
    }

    fun onRetryFromError() {
        _uiState.update {
            it.copy(
                step = CertificateStep.TriageCapture,
                dateOfBirthError = null,
                activeIdempotencyKey = null,
            )
        }
    }

    fun onClearSession() {
        paymentJob?.cancel()
        paymentJob = null
        _uiState.value = CertificateUiState()
    }

    private suspend fun executeReserveAndPayment(
        userId: String,
        accessToken: String,
        request: TriageRequest,
        idempotencyKey: String,
    ) {
        when (val reserveResult = submitTriageAndReserveUseCase(accessToken, request, idempotencyKey)) {
            is ReserveCertificateResult.Rejected -> {
                _uiState.update {
                    it.copy(
                        step = CertificateStep.Rejected(
                            ruleId = reserveResult.ruleId,
                            messageEs = reserveResult.messageEs,
                        ),
                        activeIdempotencyKey = null,
                    )
                }
            }
            is ReserveCertificateResult.Failed -> {
                _uiState.update {
                    it.copy(
                        step = CertificateStep.Error(message = reserveResult.message),
                        activeIdempotencyKey = null,
                    )
                }
            }
            is ReserveCertificateResult.Reserved -> {
                val reservation = reserveResult.reservation
                _uiState.update { it.copy(activeCertId = reservation.certId) }
                awaitPaymentOrRelease(
                    userId = userId,
                    accessToken = accessToken,
                    certId = reservation.certId,
                    paymentIntentId = reservation.paymentIntentId,
                    idempotencyKey = idempotencyKey,
                )
            }
        }
    }

    private suspend fun awaitPaymentOrRelease(
        userId: String,
        accessToken: String,
        certId: String,
        paymentIntentId: String,
        idempotencyKey: String,
    ) {
        val paymentResult = processPaymentIntentUseCase(
            userId = userId,
            accessToken = accessToken,
            certId = certId,
            paymentIntentId = paymentIntentId,
        )
        paymentResult.fold(
            onSuccess = { entitlement ->
                _uiState.update {
                    it.copy(
                        step = entitlement.toCertificateStep(isOfflineCache = false),
                        activeCertId = entitlement.certId,
                        activeIdempotencyKey = null,
                    )
                }
            },
            onFailure = { error ->
                releaseCertificateUseCase(accessToken, certId, idempotencyKey)
                _uiState.update {
                    it.copy(
                        step = CertificateStep.Error(
                            message = error.message ?: "No se pudo confirmar el pago",
                        ),
                        activeCertId = null,
                        activeIdempotencyKey = null,
                    )
                }
            },
        )
    }
}

private fun buildIdempotencyKey(userId: String, nowEpochMs: Long, sequence: Int): String =
    "idem-$userId-$nowEpochMs-$sequence"

private fun CertificateEntitlement.toCertificateStep(isOfflineCache: Boolean): CertificateStep =
    when (status) {
        CertificateStatus.PHYSICAL_CLAIMED -> CertificateStep.PhysicalClaimed(
            certificate = this,
            isOfflineCache = isOfflineCache,
        )
        else -> CertificateStep.ActiveTemporary(
            certificate = this,
            isOfflineCache = isOfflineCache,
        )
    }
