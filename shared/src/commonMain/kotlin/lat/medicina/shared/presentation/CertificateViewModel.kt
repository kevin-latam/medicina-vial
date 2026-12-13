@file:Suppress("TooManyFunctions")

package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.model.formatCedulaOrNull
import lat.medicina.shared.domain.model.passedAcuityScreening
import lat.medicina.shared.domain.model.scoreAcuity
import lat.medicina.shared.domain.model.scoreColorVision
import lat.medicina.shared.domain.repository.TriageDraftRepository
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.DeleteUserDataUseCase
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.ProcessPaymentIntentUseCase
import lat.medicina.shared.domain.usecase.ReleaseCertificateUseCase
import lat.medicina.shared.domain.usecase.RequestHomeExamDeliveryUseCase
import lat.medicina.shared.domain.usecase.ReserveCertificateResult
import lat.medicina.shared.domain.usecase.SubmitTriageAndReserveUseCase

private const val PROCESSING_PAYMENT_MESSAGE = "Confirmando tu reserva y el pago…"
private const val SIGN_IN_REQUIRED_MESSAGE = "Inicia sesión con Google para obtener tu certificado temporal"
private const val FIRST_DAY_OF_MONTH = 1
private const val MIN_ADDRESS_LENGTH = 5
private const val MIN_WHATSAPP_DIGITS = 7
private const val HOME_EXAM_MOCK_PAY_DELAY_MS = 2_500L
private const val HOME_EXAM_FEE_USD = 15

// Each parameter is a distinct use case the screen drives, so grouping them into a holder would
// only add indirection without making the dependency set smaller.
@Suppress("LongParameterList")
class CertificateViewModel(
    private val loadCertificateUseCase: LoadCertificateUseCase,
    private val deleteUserDataUseCase: DeleteUserDataUseCase,
    private val submitTriageAndReserveUseCase: SubmitTriageAndReserveUseCase,
    private val processPaymentIntentUseCase: ProcessPaymentIntentUseCase,
    private val releaseCertificateUseCase: ReleaseCertificateUseCase,
    private val requestHomeExamDeliveryUseCase: RequestHomeExamDeliveryUseCase,
    private val triageDraftRepository: TriageDraftRepository,
    private val dateTimeProvider: DateTimeProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CertificateUiState())
    val uiState: StateFlow<CertificateUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<CertificateEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<CertificateEffect> = _effects.asSharedFlow()

    private var paymentJob: Job? = null
    private var draftJob: Job? = null
    private var attemptCounter: Int = 0
    private var draftUserId: String? = null

    fun onStartNewCertificate(userId: String? = null) {
        paymentJob?.cancel()
        _uiState.update {
            it.copy(
                step = CertificateStep.Triage(TriageStep.IDENTITY),
                fullNameError = null,
                cedulaError = null,
                fullNameInput = "",
                cedulaDigitsInput = "",
                colorVisionReadings = emptyMap(),
                acuityReadings = emptyMap(),
                astigmatismAnswer = null,
                paymentReference = "",
                paymentReferenceError = null,
                activeCertId = null,
                activeIdempotencyKey = null,
                homeExam = HomeExamUiState(deliveryAmountVes = it.pricing.deliveryAmountVes),
            )
        }
        if (!userId.isNullOrBlank()) restoreDraft(userId)
        viewModelScope.launch {
            requestHomeExamDeliveryUseCase.loadPricing().onSuccess { pricing ->
                _uiState.update {
                    it.copy(
                        pricing = pricing,
                        homeExam = it.homeExam.copy(deliveryAmountVes = pricing.deliveryAmountVes),
                    )
                }
            }
        }
    }

    fun onOpenCertificateList(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank()) {
            onStartNewCertificate()
            return
        }
        paymentJob?.cancel()
        _uiState.update { it.copy(step = CertificateStep.Loading) }
        viewModelScope.launch {
            requestHomeExamDeliveryUseCase.loadPricing().onSuccess { pricing ->
                _uiState.update {
                    it.copy(
                        pricing = pricing,
                        homeExam = it.homeExam.copy(deliveryAmountVes = pricing.deliveryAmountVes),
                    )
                }
            }
            loadCertificateUseCase.loadAll(userId = userId, accessToken = accessToken).fold(
                onSuccess = { list ->
                    _uiState.update { it.copy(step = CertificateStep.CertificateList(list)) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            step = CertificateStep.Error(
                                message = error.message ?: "No se pudieron cargar tus certificados",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun onSelectCertificate(certificate: CertificateEntitlement, accessToken: String?) {
        _uiState.update {
            it.copy(
                step = certificate.toCertificateStep(isOfflineCache = false),
                activeCertId = certificate.certId,
                homeExam = HomeExamUiState(deliveryAmountVes = it.pricing.deliveryAmountVes),
            )
        }
        if (!accessToken.isNullOrBlank()) {
            viewModelScope.launch {
                val existing = requestHomeExamDeliveryUseCase
                    .loadExisting(accessToken, certificate.certId)
                    .getOrNull()
                if (existing != null) {
                    _uiState.update { it.copy(homeExam = it.homeExam.copy(delivery = existing)) }
                }
            }
        }
    }

    fun onLoadEntitlement(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    step = CertificateStep.Triage(TriageStep.IDENTITY),
                    activeCertId = null,
                    activeIdempotencyKey = null,
                )
            }
            return
        }

        paymentJob?.cancel()
        _uiState.update { it.copy(step = CertificateStep.Loading) }
        viewModelScope.launch {
            requestHomeExamDeliveryUseCase.loadPricing().onSuccess { pricing ->
                _uiState.update {
                    it.copy(
                        pricing = pricing,
                        homeExam = it.homeExam.copy(deliveryAmountVes = pricing.deliveryAmountVes),
                    )
                }
            }
            val result = loadCertificateUseCase(userId = userId, accessToken = accessToken)
            result.fold(
                onSuccess = { loaded ->
                    val entitlement = loaded.entitlement
                    if (entitlement != null) {
                        val existingDelivery = if (!accessToken.isNullOrBlank()) {
                            requestHomeExamDeliveryUseCase.loadExisting(accessToken, entitlement.certId).getOrNull()
                        } else {
                            null
                        }
                        _uiState.update {
                            it.copy(
                                step = entitlement.toCertificateStep(loaded.isFromOfflineCache),
                                activeCertId = entitlement.certId,
                                homeExam = it.homeExam.copy(delivery = existingDelivery ?: it.homeExam.delivery),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(step = CertificateStep.Triage(TriageStep.IDENTITY)) }
                        restoreDraft(userId)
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

    fun onTriageEvent(event: TriageFormEvent) {
        _uiState.update { state -> state.applyTriageEvent(event) }
        scheduleDraftSave()
    }

    /**
     * Folds one [event] into the questionnaire state.
     *
     * Kept separate from [onTriageEvent] so each answer is a single line: the reducer stays readable
     * as the questionnaire grows, and the save that follows it is written once rather than after
     * every branch.
     */
    private fun CertificateUiState.applyTriageEvent(event: TriageFormEvent): CertificateUiState =
        when (event) {
            is TriageFormEvent.FullNameChanged,
            is TriageFormEvent.CedulaPrefixSelected,
            is TriageFormEvent.CedulaDigitsChanged,
            is TriageFormEvent.BirthMonthSelected,
            is TriageFormEvent.BirthYearSelected,
            -> applyIdentityEvent(event)

            else -> applyLaterStepEvent(event)
        }

    /** Answers from the identity step, which are the only ones that carry a validation error. */
    private fun CertificateUiState.applyIdentityEvent(event: TriageFormEvent): CertificateUiState =
        when (event) {
            is TriageFormEvent.FullNameChanged -> copy(
                fullNameInput = event.value,
                fullNameError = null,
            )
            is TriageFormEvent.CedulaPrefixSelected -> copy(
                cedulaPrefix = event.prefix,
                cedulaError = null,
            )
            is TriageFormEvent.CedulaDigitsChanged -> copy(
                cedulaDigitsInput = event.value,
                cedulaError = null,
            )
            is TriageFormEvent.BirthMonthSelected -> copy(birthMonth = event.month)
            is TriageFormEvent.BirthYearSelected -> copy(birthYear = event.year)
            else -> this
        }

    /**
     * Answers from the medical, grade, exam and payment steps.
     *
     * These are all free selections with no validation error to clear, so they share one branch
     * per event and differ only in the field they write.
     */
    private fun CertificateUiState.applyLaterStepEvent(event: TriageFormEvent): CertificateUiState =
        when (event) {
            is TriageFormEvent.SexSelected -> copy(selectedSex = event.sex)
            is TriageFormEvent.BloodTypeSelected -> copy(bloodType = event.bloodType)
            is TriageFormEvent.UsesGlassesSelected -> copy(usesGlasses = event.usesGlasses)
            is TriageFormEvent.GradeSelected -> copy(certificateGrade = event.grade)
            is TriageFormEvent.ColorVisionReadingChanged -> copy(
                colorVisionReadings = colorVisionReadings + (event.plateId to event.reading),
            )
            is TriageFormEvent.AcuityReadingChanged -> copy(
                acuityReadings = acuityReadings + (event.lineId to event.reading),
            )
            is TriageFormEvent.AstigmatismAnswerSelected -> copy(astigmatismAnswer = event.answer)
            is TriageFormEvent.PaymentReferenceChanged -> copy(
                paymentReference = event.value,
                paymentReferenceError = null,
            )
            is TriageFormEvent.PaymentMethodSelected -> copy(paymentMethod = event.method)
            else -> this
        }

    /**
     * Persists the answers collected so far, without blocking the event handler.
     *
     * The previous save is cancelled first so a burst of keystrokes collapses into the single
     * write that carries the final text, and the holder never waits on storage between two
     * characters. Nothing is written before the first answer arrives, so merely opening the
     * questionnaire does not leave a draft behind.
     */
    private fun scheduleDraftSave() {
        val userId = draftUserId ?: return
        val draft = _uiState.value.toTriageDraft()
        if (draft.isEmpty) return
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            triageDraftRepository.save(userId, draft)
        }
    }

    /** Restores the answers saved on this device, so an interrupted questionnaire can be resumed. */
    private fun restoreDraft(userId: String) {
        draftUserId = userId
        viewModelScope.launch {
            val draft = triageDraftRepository.load(userId) ?: return@launch
            _uiState.update { it.mergeDraft(draft) }
        }
    }

    /** Drops the stored draft once the answers are safely part of a submitted request. */
    private fun discardDraft() {
        val userId = draftUserId ?: return
        draftJob?.cancel()
        viewModelScope.launch { triageDraftRepository.clear(userId) }
    }

    /** Advances to the next step of the questionnaire, validating the current one first. */
    fun onTriageNext(userId: String?, accessToken: String?) {
        val state = _uiState.value
        val step = state.currentTriageStep() ?: return
        if (!validateStep(state, step)) return
        if (step.isLast) {
            onSubmitTriage(userId = userId, accessToken = accessToken)
        } else {
            _uiState.update { it.copy(step = CertificateStep.Triage(step.next())) }
        }
    }

    /** Goes back one step; on the first step it leaves the questionnaire. */
    fun onTriageBack(onExit: () -> Unit) {
        val state = _uiState.value
        val step = state.currentTriageStep() ?: return
        if (step.ordinal == 0) {
            onExit()
            return
        }
        _uiState.update { it.copy(step = CertificateStep.Triage(step.previous())) }
    }

    /**
     * Validates [step] and, when something is missing, surfaces the error on that same step.
     *
     * The holder is never sent off to a generic error screen for a field they can simply fix: a
     * blank name or cédula marks the identity fields and stays on the identity step, and a missing
     * payment reference marks the reference field and stays on the payment step.
     */
    private fun validateStep(state: CertificateUiState, step: TriageStep): Boolean = when (step) {
        TriageStep.IDENTITY -> {
            if (state.isIdentityComplete()) {
                true
            } else {
                _uiState.update {
                    it.copy(
                        fullNameError = if (it.fullNameInput.trim().length < MIN_NAME_LENGTH) {
                            FULL_NAME_ERROR
                        } else {
                            null
                        },
                        cedulaError = if (formatCedulaOrNull(it.cedulaPrefix, it.cedulaDigitsInput) == null) {
                            CEDULA_ERROR
                        } else {
                            null
                        },
                    )
                }
                false
            }
        }
        TriageStep.PAYMENT -> {
            val problem = state.paymentReferenceProblem()
            if (problem != null) {
                _uiState.update { it.copy(paymentReferenceError = problem) }
            }
            problem == null
        }
        // The exams have no text field to mark, so an unanswered exam simply holds the step. The
        // screen already disables the button for the same reason, which is what the holder sees.
        TriageStep.ACUITY_EXAM -> state.isAcuityComplete()
        TriageStep.ASTIGMATISM_EXAM -> state.isAstigmatismComplete()
        else -> true
    }

    /**
     * Submits the triage request and reserves a certificate, then confirms the payment.
     *
     * The field-level validation already happened as the holder advanced through the steps, so the
     * only guard left here is the session: without a user and a token there is nothing to reserve
     * against. The payment itself goes through [SubmitTriageAndReserveUseCase] and
     * [ProcessPaymentIntentUseCase]; there is no simulated payment path.
     */
    fun onSubmitTriage(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank() || accessToken.isNullOrBlank()) {
            _uiState.update {
                it.copy(step = CertificateStep.Error(message = SIGN_IN_REQUIRED_MESSAGE, canRetry = false))
            }
            return
        }

        val state = _uiState.value
        val trimmedName = state.fullNameInput.trim()
        val formattedCedula = requireNotNull(
            formatCedulaOrNull(state.cedulaPrefix, state.cedulaDigitsInput),
        ) { "onSubmitTriage requires a complete identity step" }

        val idempotencyKey = state.activeIdempotencyKey
            ?: buildIdempotencyKey(userId, dateTimeProvider.nowEpochMs(), ++attemptCounter)
        val request = TriageRequest(
            dateOfBirth = CalendarDate(
                year = state.birthYear,
                month = state.birthMonth,
                day = FIRST_DAY_OF_MONTH,
            ),
            sex = state.selectedSex,
            fullName = trimmedName.uppercase(),
            cedula = formattedCedula,
            answers = buildMap {
                put("blood_type", state.bloodType.name)
                put("uses_glasses", if (state.usesGlasses) "SI" else "NO")
                put("certificate_grade", state.certificateGrade.number.toString())
                put("payment_reference", state.paymentReference.trim())
                put("payment_method", state.paymentMethod.name)
                put("color_vision_score", scoreColorVision(state.colorVisionReadings).toString())
                put("acuity_score", scoreAcuity(state.acuityReadings).toString())
                put("acuity_pass", if (passedAcuityScreening(state.acuityReadings)) "SI" else "NO")
                put("astigmatism_answer", state.astigmatismAnswer?.id.orEmpty())
            },
        )

        paymentJob?.cancel()
        paymentJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    step = CertificateStep.ProcessingPayment(PROCESSING_PAYMENT_MESSAGE),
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
                step = CertificateStep.Triage(TriageStep.PAYMENT),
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

    fun onHomeExamEvent(event: HomeExamEvent, accessToken: String?) {
        when (event) {
            is HomeExamEvent.ToggleExpanded -> _uiState.update {
                it.copy(homeExam = it.homeExam.copy(isExpanded = event.checked, errorMessage = null))
            }
            is HomeExamEvent.CitySelected -> _uiState.update {
                it.copy(homeExam = it.homeExam.copy(selectedCity = event.city, errorMessage = null))
            }
            is HomeExamEvent.AddressChanged -> _uiState.update {
                it.copy(homeExam = it.homeExam.copy(addressInput = event.address, errorMessage = null))
            }
            is HomeExamEvent.WhatsappChanged -> _uiState.update {
                it.copy(homeExam = it.homeExam.copy(whatsappInput = event.whatsapp, errorMessage = null))
            }
            HomeExamEvent.SubmitAndPay -> submitHomeExamDelivery(accessToken)
        }
    }

    private fun submitHomeExamDelivery(accessToken: String?) {
        val state = _uiState.value
        val certId = state.activeCertId
        val address = state.homeExam.addressInput.trim()
        val whatsapp = state.homeExam.whatsappInput.trim()
        val digitsCount = whatsapp.count { it.isDigit() }
        val validationError = when {
            certId.isNullOrBlank() || accessToken.isNullOrBlank() -> SIGN_IN_REQUIRED_MESSAGE
            address.length < MIN_ADDRESS_LENGTH -> "Ingresa una dirección completa para el domicilio"
            digitsCount < MIN_WHATSAPP_DIGITS -> "Ingresa un número de WhatsApp válido"
            else -> null
        }
        if (validationError != null) {
            _uiState.update { it.copy(homeExam = it.homeExam.copy(errorMessage = validationError)) }
            return
        }

        val activeStep = state.step as? CertificateStep.ActiveTemporary ?: return
        val activeCert = activeStep.certificate
        val optimistic = HomeExamDelivery(
            deliveryId = "pending-$certId",
            certId = requireNotNull(certId),
            holderFullName = activeCert.holderFullName,
            holderCedula = activeCert.holderCedula,
            city = state.homeExam.selectedCity,
            address = address,
            whatsappNumber = whatsapp,
            feeUsd = HOME_EXAM_FEE_USD,
            feeVes = state.pricing.deliveryAmountVes,
            paid = true,
            status = "SCHEDULED_PENDING",
        )
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    step = CertificateStep.ProcessingPayment("Procesando pago de domicilio… (simulación)"),
                    homeExam = it.homeExam.copy(isProcessingPayment = true, errorMessage = null),
                )
            }
            delay(HOME_EXAM_MOCK_PAY_DELAY_MS)
            _uiState.update {
                it.copy(
                    step = CertificateStep.ActiveTemporary(activeCert, isOfflineCache = activeStep.isOfflineCache),
                    homeExam = it.homeExam.copy(isProcessingPayment = false, isExpanded = false, delivery = optimistic),
                )
            }
            requestHomeExamDeliveryUseCase(
                accessToken = requireNotNull(accessToken),
                certId = certId,
                city = state.homeExam.selectedCity,
                address = address,
                whatsappNumber = whatsapp,
            ).onSuccess { persisted ->
                _uiState.update { it.copy(homeExam = it.homeExam.copy(delivery = persisted)) }
            }
        }
    }

    fun onRetryFromError() {
        _uiState.update {
            it.copy(
                step = CertificateStep.Triage(TriageStep.IDENTITY),
                fullNameError = null,
                cedulaError = null,
                paymentReferenceError = null,
                activeIdempotencyKey = null,
            )
        }
    }

    fun onClearSession() {
        paymentJob?.cancel()
        paymentJob = null
        _uiState.value = CertificateUiState()
    }

    fun onDeleteUserCertificate(userId: String?, accessToken: String?) {
        if (userId.isNullOrBlank() || accessToken.isNullOrBlank()) {
            _effects.tryEmit(CertificateEffect.ShowSnackbar(SIGN_IN_REQUIRED_MESSAGE))
            return
        }
        val targetCertId = _uiState.value.activeCertId
        val wasInList = _uiState.value.step is CertificateStep.CertificateList
        paymentJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingData = true) }
            deleteUserDataUseCase.deleteCertificate(
                userId = userId,
                accessToken = accessToken,
                certId = targetCertId,
            ).fold(
                onSuccess = { deleted ->
                    _uiState.update { it.copy(isDeletingData = false, activeCertId = null) }
                    if (deleted) {
                        _effects.tryEmit(
                            CertificateEffect.ShowSnackbar("Certificado eliminado correctamente"),
                        )
                        if (wasInList) {
                            onOpenCertificateList(userId = userId, accessToken = accessToken)
                        } else {
                            onLoadEntitlement(userId = userId, accessToken = accessToken)
                        }
                    } else {
                        _effects.tryEmit(
                            CertificateEffect.ShowSnackbar("No tienes certificados activos para eliminar"),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isDeletingData = false) }
                    _effects.tryEmit(
                        CertificateEffect.ShowSnackbar(
                            error.message ?: "No se pudo eliminar tu certificado",
                        ),
                    )
                },
            )
        }
    }

    fun onDeleteAllUserData(
        userId: String?,
        accessToken: String?,
        onComplete: () -> Unit = {},
    ) {
        paymentJob?.cancel()
        draftJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingData = true) }
            deleteUserDataUseCase.deleteAllData(
                userId = userId,
                accessToken = accessToken,
            ).fold(
                onSuccess = {
                    onClearSession()
                    onComplete()
                    _effects.tryEmit(
                        CertificateEffect.ShowSnackbar("Todos tus datos fueron eliminados"),
                    )
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isDeletingData = false) }
                    _effects.tryEmit(
                        CertificateEffect.ShowSnackbar(
                            error.message ?: "No se pudieron eliminar tus datos",
                        ),
                    )
                },
            )
        }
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
                discardDraft()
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
