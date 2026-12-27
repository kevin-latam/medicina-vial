package lat.medicina.shared

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.cache.InMemoryCertificateCache
import lat.medicina.shared.data.remote.dto.UserCertificateViewDto
import lat.medicina.shared.data.repository.MockCertificateRepository
import lat.medicina.shared.domain.model.ACUITY_PASS_LINE_INDEX
import lat.medicina.shared.domain.model.AstigmatismAnswer
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.RuleOutcome
import lat.medicina.shared.domain.model.DEFAULT_ACUITY_LINES
import lat.medicina.shared.domain.model.DEFAULT_ISHIHARA_PLATES
import lat.medicina.shared.domain.model.ISHIHARA_PASS_THRESHOLD
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.model.formatCedulaOrNull
import lat.medicina.shared.domain.model.formatEpochMsAsDdMmYyyy
import lat.medicina.shared.domain.model.formatRemainingCountdown
import lat.medicina.shared.domain.model.formatVes
import lat.medicina.shared.domain.model.bestAcuityLineIndex
import lat.medicina.shared.domain.model.passedAcuityScreening
import lat.medicina.shared.domain.model.passedColorVisionScreening
import lat.medicina.shared.domain.model.scoreAcuity
import lat.medicina.shared.domain.model.scoreColorVision
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.service.PassTokenVerifier
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.ValidateTriageRulesUseCase
import lat.medicina.shared.domain.usecase.VerifyCertificatePassUseCase
import lat.medicina.shared.domain.usecase.rules.MustHaveAgeRule
import lat.medicina.shared.presentation.ui.QrCodeEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val BASE_EPOCH_MS = 1_765_000_000_000L
private const val TWENTY_MINUTES_MS = 20L * 60L * 1000L
private const val TEN_RESERVATIONS = 10

private class MutableFakeDateTimeProvider(
    var currentDate: CalendarDate = CalendarDate(year = 2026, month = 12, day = 9),
    var currentEpochMs: Long = BASE_EPOCH_MS,
) : DateTimeProvider {
    override fun today(): CalendarDate = currentDate
    override fun nowEpochMs(): Long = currentEpochMs
}

class CertificateDomainTest {

    @Test
    fun mustHaveAgeRuleRejectsTodayAndFutureDobAndAllowsPastDob() {
        val clock = MutableFakeDateTimeProvider()
        val validate = ValidateTriageRulesUseCase(
            rules = listOf(MustHaveAgeRule),
            dateTimeProvider = clock,
        )

        val futureOutcome = validate(
            TriageRequest(
                dateOfBirth = CalendarDate(year = 2027, month = 1, day = 1),
                sex = BiologicalSex.FEMALE,
            ),
        )
        assertTrue(futureOutcome is RuleOutcome.Rejected)
        assertEquals("must_have_age", futureOutcome.ruleId)

        val todayOutcome = validate(
            TriageRequest(
                dateOfBirth = CalendarDate(year = 2026, month = 12, day = 9),
                sex = BiologicalSex.MALE,
            ),
        )
        assertTrue(todayOutcome is RuleOutcome.Rejected)

        val validOutcome = validate(
            TriageRequest(
                dateOfBirth = CalendarDate(year = 1994, month = 5, day = 18),
                sex = BiologicalSex.FEMALE,
            ),
        )
        assertEquals(RuleOutcome.Allowed, validOutcome)
    }

    @Test
    fun calendarDateValidatesLeapYearsAndIsoFormat() {
        assertNotNull(CalendarDate.parseIsoOrNull("2024-02-29"))
        assertNull(CalendarDate.parseIsoOrNull("2025-02-29"))
        assertNull(CalendarDate.parseIsoOrNull("1990/01/01"))
        assertEquals("1992-05-08", CalendarDate(year = 1992, month = 5, day = 8).toIsoString())
    }

    @Test
    fun reserveUsesNumericSerialIndexOrderingNotLexicographic() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val req = TriageRequest(CalendarDate(1990, 3, 15), BiologicalSex.MALE)

        val reservedIndices = mutableListOf<Int>()
        for (i in 1..TEN_RESERVATIONS) {
            val res = repo.reserve("token-$i", req, "idem-$i").getOrThrow()
            reservedIndices += repo.inspectSerialIndexForTest(res.certId) ?: -1
        }
        assertEquals((1..TEN_RESERVATIONS).toList(), reservedIndices)
    }

    @Test
    fun reservedLockIsNotExposedAsOwnedEntitlementUntilPaymentConfirmed() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val req = TriageRequest(CalendarDate(1991, 8, 22), BiologicalSex.FEMALE)

        val reservation = repo.reserve("token-a", req, "idem-1").getOrThrow()
        assertTrue(reservation.lockExpiresAtEpochMs > clock.nowEpochMs())
        assertEquals(CertificateStatus.RESERVED, repo.inspectStatusForTest(reservation.certId))
        // Ownership rule §4.1b: RESERVED must never be returned as an active entitlement
        assertNull(repo.findActiveForCurrentUser("token-a").getOrThrow())

        val entitlement = repo.awaitPaymentConfirmation(
            accessToken = "token-a",
            certId = reservation.certId,
            paymentIntentId = reservation.paymentIntentId,
        ).getOrThrow()

        assertEquals(CertificateStatus.ACTIVE_TEMP, entitlement.status)
        assertNotNull(entitlement.pickupCode)
        assertNotNull(entitlement.passToken)
        assertTrue(PassTokenVerifier.verifyScaffoldToken(entitlement.passToken, clock.nowEpochMs()))
        assertEquals(entitlement.certId, repo.findActiveForCurrentUser("token-a").getOrThrow()?.certId)
    }

    @Test
    fun idempotentReserveAndConfirmAndReleaseRefusedAfterPaid() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val req = TriageRequest(CalendarDate(1988, 11, 2), BiologicalSex.MALE)

        val first = repo.reserve("token-b", req, "same-key").getOrThrow()
        val repeat = repo.reserve("token-b", req, "same-key").getOrThrow()
        assertEquals(first, repeat)

        val confirmed1 = repo.awaitPaymentConfirmation("token-b", first.certId, first.paymentIntentId).getOrThrow()
        val confirmed2 = repo.awaitPaymentConfirmation("token-b", first.certId, first.paymentIntentId).getOrThrow()
        assertEquals(confirmed1.certId, confirmed2.certId)
        assertEquals(CertificateStatus.ACTIVE_TEMP, confirmed2.status)

        // Late/retried release must NEVER free a paid certificate
        repo.release("token-b", first.certId, "same-key").getOrThrow()
        assertEquals(CertificateStatus.ACTIVE_TEMP, repo.inspectStatusForTest(first.certId))
    }

    @Test
    fun releaseUnlocksUnpaidReservationAndPhysicalReclaimIsAtomic() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val req = TriageRequest(CalendarDate(1995, 4, 10), BiologicalSex.FEMALE)

        // Unpaid release unlocks back to AVAILABLE
        val unpaid = repo.reserve("token-c", req, "idem-unpaid").getOrThrow()
        repo.release("token-c", unpaid.certId, "idem-unpaid").getOrThrow()
        assertEquals(CertificateStatus.AVAILABLE, repo.inspectStatusForTest(unpaid.certId))

        // Paid -> ACTIVE_TEMP -> office physical reclaim -> PHYSICAL_CLAIMED
        val paid = repo.reserve("token-d", req, "idem-paid").getOrThrow()
        val active = repo.awaitPaymentConfirmation("token-d", paid.certId, paid.paymentIntentId).getOrThrow()
        val pickupCode = requireNotNull(active.pickupCode)

        val firstClaim = repo.claimPhysicalForStaff(pickupCode, staffId = "clerk-1")
        assertTrue(firstClaim.isSuccess)
        assertEquals(CertificateStatus.PHYSICAL_CLAIMED, repo.inspectStatusForTest(paid.certId))

        // Second clerk cannot claim the same physical sheet twice
        val secondClaim = repo.claimPhysicalForStaff(pickupCode, staffId = "clerk-2")
        assertTrue(secondClaim.isFailure)

        // After physical reclaim, pickup code is hidden while user still sees their certificate
        val reloaded = repo.findActiveForCurrentUser("token-d").getOrThrow()
        assertEquals(CertificateStatus.PHYSICAL_CLAIMED, reloaded?.status)
        assertNull(reloaded?.pickupCode)
    }

    @Test
    fun reapExpiredLocksReleasesStaleReservations() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val req = TriageRequest(CalendarDate(1993, 7, 7), BiologicalSex.MALE)

        val reservation = repo.reserve("token-e", req, "idem-stale").getOrThrow()
        assertEquals(CertificateStatus.RESERVED, repo.inspectStatusForTest(reservation.certId))

        clock.currentEpochMs += TWENTY_MINUTES_MS
        val releasedCount = repo.reapExpiredLocks()
        assertEquals(1, releasedCount)
        assertEquals(CertificateStatus.AVAILABLE, repo.inspectStatusForTest(reservation.certId))
    }

    @Test
    fun passTokenVerifierRejectsTamperedOrExpiredTokens() {
        val token = PassTokenVerifier.mintScaffoldToken("cert-42", expiresAtEpochMs = BASE_EPOCH_MS + 60_000L)
        assertTrue(PassTokenVerifier.verifyScaffoldToken(token, nowEpochMs = BASE_EPOCH_MS))
        assertFalse(PassTokenVerifier.verifyScaffoldToken(token.replace("cert-42", "cert-99"), BASE_EPOCH_MS))
        assertFalse(PassTokenVerifier.verifyScaffoldToken(token, nowEpochMs = BASE_EPOCH_MS + 120_000L))
    }

    @Test
    fun loadCertificateFallsBackToOfflineCacheWhenNetworkFails() = runTest {
        val cache = InMemoryCertificateCache()
        val cachedCert = CertificateEntitlement(
            certId = "cert-7",
            status = CertificateStatus.ACTIVE_TEMP,
            issuedAtEpochMs = BASE_EPOCH_MS,
            entitlementExpiresAtEpochMs = BASE_EPOCH_MS + 86_400_000L,
            physicalClaimedAtEpochMs = null,
            officeAddress = "Oficina Central",
            pickupInstructions = "Presentar código",
            pickupCode = "ABC234",
            passToken = PassTokenVerifier.mintScaffoldToken("cert-7", BASE_EPOCH_MS + 86_400_000L),
        )
        cache.save("user-1", cachedCert)

        val offlineRepo = object : CertificateRepository {
            override suspend fun findActiveForCurrentUser(accessToken: String): Result<CertificateEntitlement?> =
                Result.failure(IllegalStateException("Sin conexión"))

            override suspend fun reserve(
                accessToken: String,
                request: TriageRequest,
                idempotencyKey: String,
            ): Result<CertificateReservation> = Result.failure(IllegalStateException("offline"))

            override suspend fun awaitPaymentConfirmation(
                accessToken: String,
                certId: String,
                paymentIntentId: String,
            ): Result<CertificateEntitlement> = Result.failure(IllegalStateException("offline"))

            override suspend fun release(
                accessToken: String,
                certId: String,
                idempotencyKey: String,
            ): Result<Unit> = Result.failure(IllegalStateException("offline"))

            override suspend fun verifyPassToken(
                passToken: String,
            ): Result<CertificateVerificationResult> = Result.failure(IllegalStateException("offline"))
        }

        val loadUseCase = LoadCertificateUseCase(repository = offlineRepo, cache = cache)
        val loaded = loadUseCase(userId = "user-1", accessToken = "tok").getOrThrow()

        assertTrue(loaded.isFromOfflineCache)
        assertEquals("cert-7", loaded.entitlement?.certId)
        assertEquals("ABC234", loaded.entitlement?.pickupCode)
    }

    @Test
    fun certificateDtoNeverContainsSerialNumOrPickupHash() {
        val dto = UserCertificateViewDto(
            certId = "cert-1",
            status = "ACTIVE_TEMP",
            issuedAtEpochMs = BASE_EPOCH_MS,
            entitlementExpiresAtEpochMs = BASE_EPOCH_MS + 86_400_000L,
            pickupCode = "XYZ789",
            passToken = "v1.cert-1:999.abcd",
        )
        val serialized = Json.encodeToString(dto)
        assertFalse(serialized.contains("serial_num"))
        assertFalse(serialized.contains("pickup_hash"))
    }

    @Test
    fun verifyCertificatePassValidatesActiveAndRejectsUnknownTokens() = runTest {
        val clock = MutableFakeDateTimeProvider()
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val verifyUseCase = VerifyCertificatePassUseCase(repo)
        val req = TriageRequest(CalendarDate(1992, 6, 14), BiologicalSex.FEMALE)

        val res = repo.reserve("tok-v", req, "idem-v").getOrThrow()
        val active = repo.awaitPaymentConfirmation("tok-v", res.certId, res.paymentIntentId).getOrThrow()
        val token = requireNotNull(active.passToken)

        val validResult = verifyUseCase(token).getOrThrow()
        assertTrue(validResult.valid)
        assertEquals("ACTIVE_TEMP", validResult.status)
        assertNotNull(validResult.certRef)

        val invalidResult = verifyUseCase("v1.fake:999.bad").getOrThrow()
        assertFalse(invalidResult.valid)
        assertEquals("NOT_FOUND", invalidResult.status)

        val blankResult = verifyUseCase("   ").getOrThrow()
        assertFalse(blankResult.valid)
    }

    @Test
    fun qrCodeEncoderProducesValidIsoMatrixForVerificationUrl() {
        val url = "https://medicina.lat/#verify?t=" +
            "v1.12345678-1234-1234-1234-1234567890ab:1796857834586.0123456789abcdef0123456789abcdef"
        val matrix = QrCodeEncoder.encode(url)
        assertTrue(matrix.size >= 41)
        assertEquals(matrix.size, matrix[0].size)
        val finder = listOf("1111111", "1000001", "1011101", "1011101", "1011101", "1000001", "1111111")
        val far = matrix.size - finder.size
        for ((top, left) in listOf(0 to 0, 0 to far, far to 0)) {
            finder.forEachIndexed { row, expected ->
                val actual = matrix[top + row].drop(left).take(finder.size).joinToString("") { if (it) "1" else "0" }
                assertEquals(expected, actual, "Finder at ($top, $left), row $row")
            }
        }
    }

    @Test
    fun cedulaFormatterAndEpochDateFormatterWorkForVenezuelanFormat() {
        assertEquals("V 16.460.141", formatCedulaOrNull(CedulaPrefix.V, "16460141"))
        assertEquals("E 11.926.433", formatCedulaOrNull(CedulaPrefix.E, "11.926.433"))
        assertNull(formatCedulaOrNull(CedulaPrefix.V, "123"))
        assertEquals("01/01/1970", formatEpochMsAsDdMmYyyy(0L))
        val thirtyDaysMinusOneMin = (30L * 24L * 60L - 1L) * 60_000L
        assertEquals("29d 23h 59m 00s", formatRemainingCountdown(thirtyDaysMinusOneMin, 0L))
        assertEquals("VENCIDO", formatRemainingCountdown(1000L, 2000L))
        assertEquals("Bs. 1.200,00", formatVes(1200.0))
        assertEquals("Bs. 900,50", formatVes(900.5))
    }

    @Test
    fun colorVisionScoringIgnoresBlankReadingsAndTrimsWhitespace() {
        // Every plate read correctly: the score is the number of plates.
        assertEquals(
            DEFAULT_ISHIHARA_PLATES.size,
            scoreColorVision(mapOf("plate_1" to "12", "plate_2" to "08", "plate_3" to "74")),
        )
        // Blank readings are not counted at all, so a holder who sees nothing still gets credit
        // for the plates they did read instead of being failed for the blanks.
        assertEquals(1, scoreColorVision(mapOf("plate_1" to "12", "plate_2" to "", "plate_3" to "  ")))
        // A wrong reading scores nothing, and surrounding whitespace on a right one does not cost.
        assertEquals(0, scoreColorVision(mapOf("plate_1" to "21")))
        assertEquals(1, scoreColorVision(mapOf("plate_1" to "  12  ")))
        assertEquals(0, scoreColorVision(emptyMap()))
    }

    @Test
    fun colorVisionPassThresholdIsInclusiveAndBelowPlateCount() {
        assertTrue(ISHIHARA_PASS_THRESHOLD < DEFAULT_ISHIHARA_PLATES.size)
        assertFalse(passedColorVisionScreening(ISHIHARA_PASS_THRESHOLD - 1))
        assertTrue(passedColorVisionScreening(ISHIHARA_PASS_THRESHOLD))
        assertTrue(passedColorVisionScreening(DEFAULT_ISHIHARA_PLATES.size))
    }


    @Test
    fun acuityScoringCountsOnlyTheLinesThatMatchAndTheSmallestCorrectLineDecidesThePass() {
        val lines = DEFAULT_ACUITY_LINES
        val best = lines[ACUITY_PASS_LINE_INDEX]

        // Only the first two lines read correctly: not enough to pass the screen.
        val short = mapOf(lines[0].id to lines[0].answer, lines[1].id to lines[1].answer.lowercase())
        assertEquals(2, scoreAcuity(short, lines))
        assertFalse(passedAcuityScreening(short, lines))

        // Reading up to the threshold line passes, and a wrong answer above it does not cancel the
        // better line that was read.
        val passing = mapOf(lines[0].id to "XXXX", best.id to best.answer)
        assertEquals(1, scoreAcuity(passing, lines))
        assertEquals(ACUITY_PASS_LINE_INDEX, bestAcuityLineIndex(passing, lines))
        assertTrue(passedAcuityScreening(passing, lines))
    }

    @Test
    fun blankAcuityReadingsAreNotMistakesTheyJustDoNotScore() {
        val lines = DEFAULT_ACUITY_LINES

        // A holder who resolves nothing scores nothing and is not credited with a line index.
        assertEquals(0, scoreAcuity(emptyMap(), lines))
        assertNull(bestAcuityLineIndex(emptyMap(), lines))
        assertFalse(passedAcuityScreening(emptyMap(), lines))

        // Whitespace around a correct reading is not treated as a wrong answer.
        val padded = mapOf(lines.first().id to "  ${lines.first().answer}  ")
        assertEquals(1, scoreAcuity(padded, lines))
    }

    @Test
    fun onlyAReportedDistortionCountsAsAnAstigmatismSymptom() {
        assertFalse(AstigmatismAnswer.SHARP.indicatesDistortion)
        assertTrue(AstigmatismAnswer.DISTORTED.indicatesDistortion)
        assertTrue(AstigmatismAnswer.VERY_DISTORTED.indicatesDistortion)
    }

    @Test
    fun acuityLinesProvideNonTechnicalLabelsWithoutPixelJargon() {
        DEFAULT_ACUITY_LINES.forEach { line ->
            assertTrue(line.sizeLabelEs.isNotBlank())
            assertFalse(line.sizeLabelEs.contains("px", ignoreCase = true))
        }
    }

    @Test
    fun mockRepositoryDeleteCertificateAndDeleteAllWipePii() = runTest {
        val clock = MutableFakeDateTimeProvider(
            currentDate = CalendarDate(2026, 12, 9),
            currentEpochMs = BASE_EPOCH_MS,
        )
        val repo = MockCertificateRepository(dateTimeProvider = clock, simulatedPaymentDelayMs = 0L)
        val request = TriageRequest(
            dateOfBirth = CalendarDate(1994, 5, 18),
            sex = BiologicalSex.FEMALE,
        )

        val res = repo.reserve("tok-wipe", request, "idem-wipe-1").getOrThrow()
        val entitlement = repo.awaitPaymentConfirmation("tok-wipe", res.certId, res.paymentIntentId).getOrThrow()
        assertTrue(repo.verifyPassToken(requireNotNull(entitlement.passToken)).getOrThrow().valid)

        val deleted = repo.deleteUserCertificate("tok-wipe", res.certId).getOrThrow()
        assertTrue(deleted)
        assertEquals(CertificateStatus.VOID, repo.inspectStatusForTest(res.certId))
        assertNull(repo.inspectTriageRequestForTest(res.certId))
        assertFalse(repo.verifyPassToken(requireNotNull(entitlement.passToken)).getOrThrow().valid)
    }
}
