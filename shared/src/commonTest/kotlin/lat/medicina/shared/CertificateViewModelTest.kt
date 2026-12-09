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
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.ProcessPaymentIntentUseCase
import lat.medicina.shared.domain.usecase.ReleaseCertificateUseCase
import lat.medicina.shared.domain.usecase.SubmitTriageAndReserveUseCase
import lat.medicina.shared.domain.usecase.ValidateTriageRulesUseCase
import lat.medicina.shared.domain.usecase.rules.MustHaveAgeRule
import lat.medicina.shared.presentation.CertificateStep
import lat.medicina.shared.presentation.CertificateViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
            dateTimeProvider = fixedClock,
        )
    }

    @Test
    fun fullFlowValidatesTriageProcessesFiveSecondPaymentAndRestoresOnRelogin() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = FIVE_SECONDS_MS)
        val cache = InMemoryCertificateCache()
        val vm = buildViewModel(repo = repo, cache = cache)

        // Initial load: no certificate yet -> TriageCapture
        vm.onLoadEntitlement(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()
        assertEquals(CertificateStep.TriageCapture, vm.uiState.value.step)

        // Invalid DOB format shows field error
        vm.onDobChange("bad-date")
        vm.onSubmitTriage(userId = "user-1", accessToken = "tok-1")
        assertNotNull(vm.uiState.value.dateOfBirthError)

        // Future DOB rejected by MustHaveAgeRule
        vm.onDobChange("2030-01-01")
        vm.onSexSelect(BiologicalSex.MALE)
        vm.onSubmitTriage(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.step is CertificateStep.Rejected)

        // Retry with valid DOB -> ProcessingPayment -> after 5s -> ActiveTemporary
        vm.onRetryFromError()
        vm.onDobChange("1992-05-18")
        vm.onSubmitTriage(userId = "user-1", accessToken = "tok-1")
        advanceTimeBy(ONE_SECOND_MS)
        assertTrue(vm.uiState.value.step is CertificateStep.ProcessingPayment)

        advanceTimeBy(FIVE_SECONDS_MS)
        advanceUntilIdle()
        val activeStep = vm.uiState.value.step as? CertificateStep.ActiveTemporary
        assertNotNull(activeStep)
        assertEquals(CertificateStatus.ACTIVE_TEMP, activeStep.certificate.status)
        assertNotNull(activeStep.certificate.pickupCode)
        assertNotNull(activeStep.certificate.passToken)

        // Re-login on a fresh ViewModel restores the same active temporary certificate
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

        vm.onDobChange("1990-01-10")
        vm.onSubmitTriage(userId = "user-2", accessToken = "tok-2")
        advanceTimeBy(ONE_SECOND_MS)

        val lockedCertId = requireNotNull(vm.uiState.value.activeCertId)
        assertEquals(CertificateStatus.RESERVED, repo.inspectStatusForTest(lockedCertId))

        vm.onCancelPayment(accessToken = "tok-2")
        advanceUntilIdle()

        assertEquals(CertificateStep.TriageCapture, vm.uiState.value.step)
        assertEquals(CertificateStatus.AVAILABLE, repo.inspectStatusForTest(lockedCertId))
    }
}
