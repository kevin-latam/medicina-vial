package lat.medicina.shared

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.DEFAULT_ISHIHARA_PLATES
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.model.drawColorPlates
import lat.medicina.shared.domain.model.plateCatalogue
import lat.medicina.shared.domain.model.scoreColorVision
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.mergeDraft
import lat.medicina.shared.presentation.toTriageDraft
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VisionDraftTest {
    @Test
    fun randomizedSetsKeepThreePalettesAndOnlyScorePresentedItems() {
        val random = Random(42)
        val sets = List(100) { drawColorPlates(random) }
        assertEquals(12, sets.flatten().map { it.id }.toSet().size)
        val readings = plateCatalogue.associate { it.id to it.answer }
        sets.forEach { plates ->
            assertEquals(3, plates.map { it.paletteIndex }.distinct().size)
            assertEquals(3, scoreColorVision(readings, plates))
            plates.forEach { plate ->
                assertEquals(3, plate.choices.distinct().size)
                assertEquals(1, plate.choices.count { it == plate.answer })
            }
        }
    }

    @Test
    fun savedOrderSurvivesSerializationAndCorruptOrdersDoNotReuseReadings() {
        val plates = drawColorPlates(Random(9))
        val readings = plates.associate { it.id to it.choices.last() }
        val original = CertificateUiState(colorPlates = plates, colorVisionReadings = readings)
        val draft = Json.decodeFromString<TriageDraft>(Json.encodeToString(original.toTriageDraft()))
        val restored = CertificateUiState().mergeDraft(draft)
        assertEquals(plates, restored.colorPlates)
        assertEquals(readings, restored.colorVisionReadings)
        val invalid = draft.copy(plateOrder = List(3) { draft.plateOrder.first() })
        assertTrue(CertificateUiState().mergeDraft(invalid).colorVisionReadings.isEmpty())
    }

    @Test
    fun legacyDraftKeepsKnownReadingsButRequiresNewChoicesForUnsupportedNumbers() {
        val old = Json.decodeFromString<TriageDraft>(
            """{"colorVisionReadings":{"plate_1":"12","plate_2":"99","plate_3":""}}""",
        )
        val restored = CertificateUiState().mergeDraft(old)
        assertEquals(DEFAULT_ISHIHARA_PLATES, restored.colorPlates)
        assertEquals(mapOf("plate_1" to "12"), restored.colorVisionReadings)
    }
}
