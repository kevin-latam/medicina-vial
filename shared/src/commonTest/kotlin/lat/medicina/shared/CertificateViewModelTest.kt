package lat.medicina.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lat.medicina.shared.data.cache.InMemoryCertificateCache
import lat.medicina.shared.data.repository.InMemoryTriageDraftRepository
import lat.medicina.shared.data.repository.MockCertificateRepository
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.AstigmatismAnswer
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.DEFAULT_ACUITY_LINES
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.DeleteUserDataUseCase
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
        drafts: InMemoryTriageDraftRepository = InMemoryTriageDraftRepository(),
    ): CertificateViewModel {
        val validate = ValidateTriageRulesUseCase(listOf(MustHaveAgeRule), fixedClock)
        return CertificateViewModel(
            loadCertificateUseCase = LoadCertificateUseCase(repo, cache),
            deleteUserDataUseCase = DeleteUserDataUseCase(repo, cache, drafts),
            submitTriageAndReserveUseCase = SubmitTriageAndReserveUseCase(validate, repo),
            processPaymentIntentUseCase = ProcessPaymentIntentUseCase(repo, cache),
            releaseCertificateUseCase = ReleaseCertificateUseCase(repo),
            requestHomeExamDeliveryUseCase = RequestHomeExamDeliveryUseCase(repo),
            triageDraftRepository = drafts,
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
     * Walks every step of the questionnaire so the flow sits on PAYMENT with a reference typed.
     *
     * All the answers are filled in here, so a caller only has to supply the values a test actually
     * cares about. The acuity chart is answered on its first line, which is all the step requires.
     */
    @Suppress("LongParameterList")
    private fun CertificateViewModel.advanceToPayment(
        userId: String = "user-1",
        accessToken: String = "tok-1",
        reference: String = "0098-1234-5678",
        colorVision: Map<String, String> = mapOf("plate_1" to "12", "plate_2" to "08", "plate_3" to "74"),
        acuity: Map<String, String> = mapOf(
            DEFAULT_ACUITY_LINES.first().id to DEFAULT_ACUITY_LINES.first().answer,
        ),
        astigmatism: AstigmatismAnswer = AstigmatismAnswer.SHARP,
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
        acuity.forEach { (lineId, reading) ->
            onTriageEvent(TriageFormEvent.AcuityReadingChanged(lineId, reading))
        }
        onTriageNext(userId, accessToken)
        onTriageEvent(TriageFormEvent.AstigmatismAnswerSelected(astigmatism))
        onTriageNext(userId, accessToken)
        onTriageEvent(TriageFormEvent.PaymentReferenceChanged(reference))
    }

    @Test
    fun answersSurviveAnInterruptionBecauseTheyAreSavedOnTheDeviceAsTheyAreEntered() =
        runTest(testDispatcher) {
            val drafts = InMemoryTriageDraftRepository()
            val vm = buildViewModel(drafts = drafts)
            vm.onStartNewCertificate("user-1")

            vm.fillIdentity(name = "García Pérez, Juan Carlos")
            val firstLine = DEFAULT_ACUITY_LINES.first()
            vm.onTriageEvent(TriageFormEvent.ColorVisionReadingChanged("plate_1", "12"))
            vm.onTriageEvent(TriageFormEvent.AcuityReadingChanged(firstLine.id, firstLine.answer))
            vm.onTriageEvent(TriageFormEvent.AstigmatismAnswerSelected(AstigmatismAnswer.DISTORTED))
            advanceUntilIdle()

            val saved = assertNotNull(drafts.load("user-1"))
            assertEquals("García Pérez, Juan Carlos", saved.fullName)
            assertEquals("16460141", saved.cedulaDigits)
            assertEquals(firstLine.answer, saved.acuityReadings[firstLine.id])
            assertEquals(AstigmatismAnswer.DISTORTED, saved.astigmatismAnswer)

            // A fresh session for the same holder starts on identity but carries the answers over,
            // so the questionnaire can be resumed instead of re-answered.
            val resumed = buildViewModel(drafts = drafts)
            resumed.onStartNewCertificate("user-1")
            advanceUntilIdle()

            assertEquals(CertificateStep.Triage(TriageStep.IDENTITY), resumed.uiState.value.step)
            assertEquals("García Pérez, Juan Carlos", resumed.uiState.value.fullNameInput)
            assertEquals("12", resumed.uiState.value.colorVisionReadings["plate_1"])
            assertEquals(firstLine.answer, resumed.uiState.value.acuityReadings[firstLine.id])
            assertEquals(AstigmatismAnswer.DISTORTED, resumed.uiState.value.astigmatismAnswer)
        }

    @Test
    fun openingTheQuestionnaireWithoutAnsweringDoesNotLeaveADraftBehind() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(drafts = drafts)

        vm.onStartNewCertificate("user-1")
        advanceUntilIdle()

        assertNull(drafts.load("user-1"))
    }

    @Test
    fun submittingClearsTheDraftBecauseTheAnswersAreNowInTheDatabase() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(drafts = drafts)
        vm.onStartNewCertificate("user-1")

        vm.advanceToPayment()
        advanceUntilIdle()
        assertNotNull(drafts.load("user-1"))

        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.step is CertificateStep.ActiveTemporary)
        assertNull(drafts.load("user-1"))
    }

    @Test
    fun newCertificateStartsWithFreshVisionTestsAfterCompletedExam() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = 0L)
        val vm = buildViewModel(repo = repo, drafts = drafts)
        vm.onStartNewCertificate("user-1")
        advanceUntilIdle()
        vm.advanceToPayment()
        advanceUntilIdle()
        vm.onTriageNext("user-1", "tok-1")
        advanceUntilIdle()
        val completedId = requireNotNull(vm.uiState.value.activeCertId)
        assertNotNull(repo.inspectTriageRequestForTest(completedId))

        vm.onStartNewCertificate("user-1")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.colorVisionReadings.isEmpty())
        assertTrue(vm.uiState.value.acuityReadings.isEmpty())
        assertNull(vm.uiState.value.astigmatismAnswer)
        assertNotNull(repo.inspectTriageRequestForTest(completedId))
        assertNull(drafts.load("user-1"))
    }

    @Test
    fun canceledPaymentKeepsUnfinishedVisionTestsForResume() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(drafts = drafts)
        vm.onStartNewCertificate("user-1")
        advanceUntilIdle()
        vm.advanceToPayment()
        advanceUntilIdle()
        vm.onTriageNext("user-1", "tok-1")
        advanceTimeBy(ONE_SECOND_MS)
        vm.onCancelPayment("tok-1")
        advanceUntilIdle()

        val resumed = buildViewModel(drafts = drafts)
        resumed.onStartNewCertificate("user-1")
        advanceUntilIdle()
        assertEquals("12", resumed.uiState.value.colorVisionReadings["plate_1"])
        assertEquals(
            DEFAULT_ACUITY_LINES.first().answer,
            resumed.uiState.value.acuityReadings[DEFAULT_ACUITY_LINES.first().id],
        )
        assertEquals(AstigmatismAnswer.SHARP, resumed.uiState.value.astigmatismAnswer)
    }

    @Test
    fun queuedRestoreCannotRepopulateTheFormAfterSignOut() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        drafts.save("previous", TriageDraft(fullName = "Previous holder"))
        val vm = buildViewModel(drafts = drafts)
        vm.onStartNewCertificate("previous")
        vm.onClearSession()
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.fullNameInput)
        vm.fillIdentity()
        advanceUntilIdle()
        assertEquals("Previous holder", drafts.load("previous")?.fullName)
    }

    @Test
    fun deletionWithoutVerifiedSessionDoesNotReportSuccessOrRemoveDrafts() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        drafts.save("user-1", TriageDraft(fullName = "Holder"))
        val vm = buildViewModel(drafts = drafts)
        var completed = false
        vm.onDeleteAllUserData("user-1", null) { completed = true }
        advanceUntilIdle()
        assertTrue(!completed)
        assertEquals("Holder", drafts.load("user-1")?.fullName)
    }

    @Test
    fun signingOutKeepsTheDraftButAnotherHolderNeverSeesIt() = runTest(testDispatcher) {
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(drafts = drafts)
        vm.onStartNewCertificate("user-1")

        vm.fillIdentity()
        advanceUntilIdle()
        assertNotNull(drafts.load("user-1"))

        // Signing out is not a discard: the holder's own answers stay available so the
        // questionnaire can still be resumed when they sign back in.
        vm.onClearSession()
        vm.onStartNewCertificate("user-1")
        advanceUntilIdle()
        assertEquals("García Pérez, Juan Carlos", vm.uiState.value.fullNameInput)

        // A different holder is keyed separately and starts from an empty questionnaire.
        vm.onClearSession()
        vm.onStartNewCertificate("user-2")
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.fullNameInput)
        assertNull(drafts.load("user-2"))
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
        assertEquals(CertificateStep.Triage(TriageStep.ACUITY_EXAM), vm.uiState.value.step)

        // The acuity step holds until the first line is answered, because the score is only
        // meaningful once the holder has reported something they could read.
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.ACUITY_EXAM), vm.uiState.value.step)

        val firstLine = DEFAULT_ACUITY_LINES.first()
        vm.onTriageEvent(TriageFormEvent.AcuityReadingChanged(firstLine.id, firstLine.answer))
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.ASTIGMATISM_EXAM), vm.uiState.value.step)

        // The astigmatism step holds until the holder reports how the pattern looks.
        vm.onTriageNext(userId = "user-1", accessToken = "tok-1")
        assertEquals(CertificateStep.Triage(TriageStep.ASTIGMATISM_EXAM), vm.uiState.value.step)

        vm.onTriageEvent(TriageFormEvent.AstigmatismAnswerSelected(AstigmatismAnswer.SHARP))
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

    @Test
    fun deleteUserCertificateVoidsOwnedCertAndClearsLocalCache() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = 0L)
        val cache = InMemoryCertificateCache()
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(repo = repo, cache = cache, drafts = drafts)

        vm.advanceToPayment(userId = "user-del-1", accessToken = "token-del-1")
        vm.onSubmitTriage(userId = "user-del-1", accessToken = "token-del-1")
        advanceUntilIdle()

        val activeCertId = vm.uiState.value.activeCertId
        assertNotNull(activeCertId)
        assertNotNull(cache.getCached("user-del-1"))

        vm.onOpenCertificateList(userId = "user-del-1", accessToken = "token-del-1")
        advanceUntilIdle()
        vm.onDeleteUserCertificate(userId = "user-del-1", accessToken = "token-del-1", certId = activeCertId)
        advanceUntilIdle()

        assertEquals(CertificateStatus.VOID, repo.inspectStatusForTest(activeCertId))
        assertNull(repo.inspectTriageRequestForTest(activeCertId))
        assertNull(cache.getCached("user-del-1"))
        assertTrue((vm.uiState.value.step as CertificateStep.CertificateList).certificates.isEmpty())
    }

    @Test
    fun deletingSelectedCertificatePreservesOtherCertificatesAndTheirCache() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = 0L)
        val cache = InMemoryCertificateCache()
        val vm = buildViewModel(repo = repo, cache = cache)
        val request = TriageRequest(CalendarDate(1990, 3, 15), BiologicalSex.MALE)
        val first = repo.reserve("token", request, "first").getOrThrow()
        val firstCertificate = repo.awaitPaymentConfirmation("token", first.certId, first.paymentIntentId).getOrThrow()
        val second = repo.reserve("token", request, "second").getOrThrow()
        repo.awaitPaymentConfirmation("token", second.certId, second.paymentIntentId).getOrThrow()

        vm.onSelectCertificate(firstCertificate, "token")
        vm.onOpenCertificateList("user", "token")
        advanceUntilIdle()
        cache.save("user", firstCertificate)

        vm.onDeleteUserCertificate("user", "token", "missing")
        advanceUntilIdle()
        assertEquals(2, (vm.uiState.value.step as CertificateStep.CertificateList).certificates.size)
        assertEquals(first.certId, vm.uiState.value.activeCertId)
        assertEquals(first.certId, cache.getCached("user")?.certId)

        vm.onDeleteUserCertificate("user", "token", second.certId)
        advanceUntilIdle()

        assertEquals(CertificateStatus.VOID, repo.inspectStatusForTest(second.certId))
        assertEquals(CertificateStatus.ACTIVE_TEMP, repo.inspectStatusForTest(first.certId))
        assertEquals(listOf(first.certId), repo.findAllForCurrentUser("token").getOrThrow().map { it.certId })
        assertEquals(
            listOf(first.certId),
            (vm.uiState.value.step as CertificateStep.CertificateList).certificates.map { it.certId },
        )
        assertEquals(first.certId, vm.uiState.value.activeCertId)
        assertEquals(first.certId, cache.getCached("user")?.certId)
    }

    @Test
    fun deleteAllUserDataWipesCertificatesDraftsCacheAndInvokesCompletion() = runTest(testDispatcher) {
        val repo = MockCertificateRepository(dateTimeProvider = fixedClock, simulatedPaymentDelayMs = 0L)
        val cache = InMemoryCertificateCache()
        val drafts = InMemoryTriageDraftRepository()
        val vm = buildViewModel(repo = repo, cache = cache, drafts = drafts)

        vm.advanceToPayment(userId = "user-del-2", accessToken = "token-del-2")
        vm.onSubmitTriage(userId = "user-del-2", accessToken = "token-del-2")
        advanceUntilIdle()
        val firstCertId = requireNotNull(vm.uiState.value.activeCertId)

        // Start a second draft too so both certificate + draft exist.
        vm.onStartNewCertificate(userId = "user-del-2")
        vm.fillIdentity(name = "Persona Prueba", digits = "19876543")
        advanceUntilIdle()
        assertNotNull(drafts.load("user-del-2"))

        val completed = CompletableDeferred<Unit>()
        vm.onDeleteAllUserData(
            userId = "user-del-2",
            accessToken = "token-del-2",
            onComplete = { completed.complete(Unit) },
        )
        advanceUntilIdle()

        completed.await()
        assertEquals(CertificateStatus.VOID, repo.inspectStatusForTest(firstCertId))
        assertNull(cache.getCached("user-del-2"))
        assertNull(drafts.load("user-del-2"))
        assertTrue(repo.findAllForCurrentUser("token-del-2").getOrThrow().isEmpty())
    }
}
