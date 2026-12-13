package lat.medicina.shared.domain.model

/**
 * A pseudoisochromatic ("Ishihara") plate used for red-green colour-vision screening.
 *
 * The plate renders a number built from dots of one colour over a background of dots in a
 * confusable colour, so a holder with normal colour vision reads [answer] while someone with a
 * red-green deficiency does not. [answer] is therefore both the expected reading and the value the
 * test is scored against.
 */
data class IshiharaPlate(
    val id: String,
    val answer: String,
    val instructionEs: String = "¿Qué número ves?",
)

/**
 * The plates shown during triage, in order.
 *
 * Kept deliberately short: this is a screening aid for a driving certificate, not a clinical
 * diagnosis. Every [IshiharaPlate.answer] uses two digits so the plate discriminates between a
 * wrong reading and a guess, and so the rendered figure keeps the same size on every plate.
 */
val DEFAULT_ISHIHARA_PLATES: List<IshiharaPlate> = listOf(
    IshiharaPlate(id = "plate_1", answer = "12"),
    IshiharaPlate(id = "plate_2", answer = "08"),
    IshiharaPlate(id = "plate_3", answer = "74"),
)

/** Number of plates a holder must read correctly to pass the screening. */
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
