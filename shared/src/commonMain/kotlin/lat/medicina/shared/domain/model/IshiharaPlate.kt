package lat.medicina.shared.domain.model

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** Generated demo stimulus, not a validated Ishihara plate or diagnostic test. */
data class IshiharaPlate(
    val id: String,
    val answer: String,
    val choices: List<String>,
    val instructionEs: String = "¿Qué número ves?",
) {
    val paletteIndex get() = id.hashCode().mod(DEFAULT_ISHIHARA_PLATES.size)
}

/** Keep IDs and expected readings stable for existing drafts and the 0..3 score contract. */
val DEFAULT_ISHIHARA_PLATES: List<IshiharaPlate> = listOf(
    IshiharaPlate("plate_1", "12", listOf("17", "12", "72")),
    IshiharaPlate("plate_2", "08", listOf("08", "03", "68")),
    IshiharaPlate("plate_3", "74", listOf("14", "71", "74")),
)

internal val plateCatalogue = DEFAULT_ISHIHARA_PLATES + listOf(
    IshiharaPlate("plate_4", "29", listOf("29", "28", "79")),
    IshiharaPlate("plate_5", "56", listOf("36", "58", "56")),
    IshiharaPlate("plate_6", "35", listOf("85", "35", "38")),
    IshiharaPlate("plate_7", "16", listOf("18", "76", "16")),
    IshiharaPlate("plate_8", "42", listOf("42", "47", "12")),
    IshiharaPlate("plate_9", "83", listOf("63", "83", "88")),
    IshiharaPlate("plate_10", "57", listOf("37", "57", "51")),
    IshiharaPlate("plate_11", "26", listOf("26", "76", "28")),
    IshiharaPlate("plate_12", "91", listOf("97", "81", "91")),
)

/** Persist the presentation order, not the answer key or a platform-specific random seed. */
@Serializable
data class PlateOrder(val id: String, val choices: List<String>)

internal fun drawColorPlates(random: Random = Random.Default): List<IshiharaPlate> =
    plateCatalogue.groupBy { it.paletteIndex }.values.shuffled(random).map { group ->
        val plate = group.random(random)
        plate.copy(choices = plate.choices.shuffled(random))
    }

internal fun restoreColorPlates(order: List<PlateOrder>): List<IshiharaPlate>? {
    val count = DEFAULT_ISHIHARA_PLATES.size
    val restored = order.mapNotNull { saved ->
        val plate = plateCatalogue.firstOrNull { it.id == saved.id } ?: return@mapNotNull null
        if (saved.choices.sorted() != plate.choices.sorted()) return@mapNotNull null
        plate.copy(choices = saved.choices)
    }
    return restored.takeIf { order.size == count && it.distinctBy { plate -> plate.id }.size == count }
}

/** Legacy demo threshold, not a medical or certificate eligibility decision. */
const val ISHIHARA_PASS_THRESHOLD = 2

/**
 * Number of plates from [plates] that [readings] answered correctly.
 *
 * A plate counts as read when the trimmed reading matches the plate's own number. Blank readings
 * are simply not counted, so a holder who cannot see a number on some plates still scores on the
 * others instead of being failed outright. [readings] is keyed by [IshiharaPlate.id].
 */
fun scoreColorVision(
    readings: Map<String, String>,
    plates: List<IshiharaPlate> = DEFAULT_ISHIHARA_PLATES,
): Int = plates.count { plate -> readings[plate.id]?.trim() == plate.answer }

/** True when [correctCount] meets or exceeds [ISHIHARA_PASS_THRESHOLD]. */
fun passedColorVisionScreening(correctCount: Int): Boolean = correctCount >= ISHIHARA_PASS_THRESHOLD
