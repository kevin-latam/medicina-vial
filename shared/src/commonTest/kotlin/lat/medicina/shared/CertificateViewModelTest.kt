package lat.medicina.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lat.medicina.shared.data.cache.InMemoryCertificateCache
import lat.medicina.shared.data.repository.MockCertificateRepository
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.ProcessPaymentIntentUseCase
import lat.medicina.shared.domain.usecase.ReleaseCertificateUseCase
import lat.medicina.shared.domain.usecase.RequestHomeExamDeliveryUseCase
import lat.medicina.shared.domain.usecase.SubmitTriageAndReserveUseCase
import lat.medicina.shared.domain.usecase.ValidateTriageRulesUseCase
import lat.medicina.shared.domain.usecase.rules.MustHaveAgeRule
import lat.medicina.shared.presentation.CertificateStep
import lat.medicina.shared.presentation.CertificateViewModel
import lat.medicina.shared.presentation.TriageFormEvent
import lat.medicina.shared.presentation.TriageStep
import lat.medicina.shared.presentation.currentTriageStep
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val VM_BASE_EPOCH_MS = 1_765_000_000_000L
private const val FIVE_SECONDS_MS = 5_000L
private const val ONE_SECOND_MS = 1_000L

@OptIn(ExperimentalCoroutinesApi::class)
class CertificateViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val fixedClock = object : DateTimeProvider {
        override fun today(): CalendarDate = CalendarDate(year = 2026, month = 12, day = 9)
        override fun nowEpochMs(): Long = VM_BASE_EPOCH_MS
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildViewModel(
        repo: MockCertificateRepository = MockCertificateRepository(
            dateTimeProvider = fixedClock,
            simulatedPaymentDelayMs = FIVE_SECONDS_MS,
        ),
        cache: InMemoryCertificateCache = InMemoryCertificateCache(),
    ): CertificateViewModel {
        val validate = ValidateTriageRulesUseCase(listOf(MustHaveAgeRule), fixedClock)
        return CertificateViewModel(
            loadCertificateUseCase = LoadCertificateUseCase(repo, cache),
            submitTriageAndReserveUseCase = SubmitTriageAndReserveUseCase(validate, repo),
            processPaymentIntentUseCase = ProcessPaymentIntentUseCase(repo, cache),
            releaseCertificateUseCase = ReleaseCertificateUseCase(repo),
            requestHomeExamDeliveryUseCase = RequestHomeExamDeliveryUseCase(repo),
            dateTimeProvider = fixedClock,
        )
    }

    private fun CertificateViewModel.fillIdentity(
        name: String = "García Pérez, Juan Carlos",
        prefix: CedulaPrefix = CedulaPrefix.V,
        digits: String = "16460141",
    ) {
        onTriageEvent(TriageFormEvent.FullNameChanged(name))
        onTriageEvent(TriageFormEvent.CedulaPrefixSelected(prefix))
        onTriageEvent(TriageFormEvent.CedulaDigitsChanged(digits))
    }

    /**
     * Walks the four data steps so the flow sits on PAYMENT with a reference typed.
     *
     * The medical and grade answers plus the colour-vision readings are filled in here as well, so
     * a caller only has to supply the values a test actually cares about.
     */
    private fun CertificateViewModel.advanceToPayment(
        userId: String = "user-1",
        accessToken: String = "tok-1",
        reference: String = "0098-1234-5678",
        colorVision: Map<String, String> = mapOf("plate_1" to "12", "plate_2" to "08", "plate_3" to "74"),
    ) {
        fillIdentity()
        onTriageNext(userId, accessToken)
        onTriageEvent(TriageFormEvent.SexSelected(BiologicalSex.MALE))
        onTriageEvent(TriageFormEvent.BloodTypeSelected(BloodType.O_POS))
        onTriageEvent(TriageFormEvent.UsesGlassesSelected(true))
        onTriageNext(userId, accessToken)
        onTriageEvent(TriageFormEvent.GradeSelected(CertificateGrade.GRADE_5))
        onTriageNext(userId, accessToken)
        colorVision.forEach { (plateId, reading) ->
            onTriageEvent(TriageFormEvent.ColorVisionReadingChanged(plateId, reading))
        }
        onTriageNext(userId, accessToken)
        onTriageEvent(TriageFormEvent.PaymentReferenceChanged(reference))
    }

    @Test
    fun loadingWithNoCertificateStartsOnTheFirstTriageStep() = runTest(testDispatcher) {
        val vm = buildViewModel()

        vm.onLoadEntitlement(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()

        assertEquals(CertificateStep.Triage(TriageStep.IDENTITY), vm.uiState.value.step)
        assertEquals(TriageStep.IDENTITY, vm.uiState.value.currentTriageStep())
    }

    @Test
    fun nextWalksThroughEveryStepAndStopsBeforeReservingOnIncompleteIdentity() = runTest(testDispatcher) {
        val vm = buildViewModel()

        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.IDENTITY), vm.uiState.value.step)
        assertNotNull(vm.uiState.value.fullNameError)
        assertNotNull(vm.uiState.value.cedulaError)

        vm.fillIdentity()
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.MEDICAL_DATA), vm.uiState.value.step)

        vm.onTriageEvent(TriageFormEvent.SexSelected(BiologicalSex.MALE))
        vm.onTriageEvent(TriageFormEvent.BloodTypeSelected(BloodType.O_POS))
        vm.onTriageEvent(TriageFormEvent.UsesGlassesSelected(true))
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.GRADE), vm.uiState.value.step)

        vm.onTriageEvent(TriageFormEvent.GradeSelected(CertificateGrade.GRADE_5))
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.COLOR_EXAM), vm.uiState.value.step)

        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.PAYMENT), vm.uiState.value.step)

        // The last step does not reserve anything while the reference is missing.
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()
        assertEquals(CertificateStep.Triage(TriageStep.PAYMENT), vm.uiState.value.step)
        assertNotNull(vm.uiState.value.paymentReferenceError)
        assertNull(vm.uiState.value.activeCertId)
    }

    @Test
    fun backFromTheFirstDataStepLeavesTheQuestionnaireAndReturnsToThePreviousStepOtherwise() = runTest(testDispatcher) {
        val vm = buildViewModel()
        var exited = false

        vm.onTriageBack(onExit = { exited = true })
        assertTrue(exited)

        vm.onStartNewCertificate()
        advanceUntilIdle()
        vm.fillIdentity()
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.MEDICAL_DATA), vm.uiState.value.step)

        vm.onTriageBack(onExit = { exited = false })
        assertEquals(CertificateStep.Triage(TriageStep.IDENTITY), vm.uiState.value.step)
    }

    @Test
    fun fullFlowValidatesTriageProcessesFiveSecondPaymentAndRestoresOnRelogin() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = FIVE_SECONDS_MS)
        val cache = InMemoryCertificateCache()
        val vm = buildViewModel(repo = repo, cache = cache)

        // A future birth year is rejected by MustHaveAgeRule.
        vm.onTriageEvent(TriageFormEvent.BirthMonthSelected(1))
        vm.onTriageEvent(TriageFormEvent.BirthYearSelected(2027))
        vm.advanceToPayment()
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.step is CertificateStep.Rejected)

        // Retry with valid 05/1983 keeps the answers gathered across the steps.
        vm.onRetryFromError()
        vm.onTriageEvent(TriageFormEvent.BirthMonthSelected(5))
        vm.onTriageEvent(TriageFormEvent.BirthYearSelected(1983))
        assertEquals(BloodType.O_POS, vm.uiState.value.bloodType)
        assertTrue(vm.uiState.value.usesGlasses)
        assertEquals(CertificateGrade.GRADE_5, vm.uiState.value.certificateGrade)

        vm.advanceToPayment()
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        advanceTimeBy(ONE_SECOND_MS)
        assertTrue(vm.uiState.value.step is CertificateStep.ProcessingPayment)

        advanceTimeBy(FIVE_SECONDS_MS)
        advanceUntilIdle()
        val activeStep = vm.uiState.value.step as? CertificateStep.ActiveTemporary
        assertNotNull(activeStep)
        assertEquals(CertificateStatus.ACTIVE_TEMP, activeStep.certificate.status)
        assertEquals("GARCÍA PÉREZ, JUAN CARLOS", activeStep.certificate.holderFullName)
        assertEquals("V 16.460.141", activeStep.certificate.holderCedula)
        assertNotNull(activeStep.certificate.pickupCode)
        assertNotNull(activeStep.certificate.passToken)

        // The triage answers reach the reservation: payment reference and colour-vision score.
        val request = repo.inspectTriageRequestForTest(requireNotNull(vm.uiState.value.activeCertId))
        assertNotNull(request)
        assertEquals("0098-1234-5678", request.answers["payment_reference"])
        assertEquals("3", request.answers["color_vision_score"])
        assertEquals("PAGO_MOVIL", request.answers["payment_method"])

        // Re-login on a fresh ViewModel restores the same active temporary certificate.
        val restoredVm = buildViewModel(repo = repo, cache = cache)
        restoredVm.onLoadEntitlement(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()
        val restoredStep = restoredVm.uiState.value.step as? CertificateStep.ActiveTemporary
        assertNotNull(restoredStep)
        assertEquals(activeStep.certificate.certId, restoredStep.certificate.certId)
    }

    @Test
    fun cancelingDuringPaymentReleasesReservedSerialBackToAvailable() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = FIVE_SECONDS_MS)
        val vm = buildViewModel(repo = repo)

        vm.advanceToPayment(userId = "user-2", accessToken = "tok-2")
        vm.onTriageNext(userId = "user-2", accessToken = "tok-2")
        advanceTimeBy(ONE_SECOND_MS)

        val lockedCertId = requireNotNull(vm.uiState.value.activeCertId)
        assertEquals(CertificateStatus.RESERVED, repo.inspectStatusForTest(lockedCertId))

        vm.onCancelPayment(accessToken = "tok-2")
        advanceUntilIdle()

        // Cancelling returns to the payment step so the holder can pay again, not to the start.
        assertEquals(CertificateStep.Triage(TriageStep.PAYMENT), vm.uiState.value.step)
        assertEquals(CertificateStatus.AVAILABLE, repo.inspectStatusForTest(lockedCertId))
    }
}
