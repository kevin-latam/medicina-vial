package lat.medicina.shared.domain.model

/** Uncalibrated near-reading exercise. Font scale and screen density vary between devices. */
data class AcuityLine(
    val id: String,
    val answer: String,
    val letterHeightSp: Float,
    val sizeLabelEs: String = "",
)

/** Largest to smallest. These font sizes have no clinical Snellen equivalent. */
val DEFAULT_ACUITY_LINES: List<AcuityLine> = listOf(
    AcuityLine(
        id = "acuity_1",
        answer = "FELI",
        letterHeightSp = 48f,
        sizeLabelEs = "Letras muy grandes",
    ),
    AcuityLine(
        id = "acuity_2",
        answer = "ZOBA",
        letterHeightSp = 34f,
        sizeLabelEs = "Letras grandes",
    ),
    AcuityLine(
        id = "acuity_3",
        answer = "MITO",
        letterHeightSp = 24f,
        sizeLabelEs = "Letras medianas",
    ),
    AcuityLine(
        id = "acuity_4",
        answer = "CUBA",
        letterHeightSp = 17f,
        sizeLabelEs = "Letras pequeñas",
    ),
    AcuityLine(
        id = "acuity_5",
        answer = "NANO",
        letterHeightSp = 12f,
        sizeLabelEs = "Letras muy pequeñas",
    ),
)

/** Legacy threshold for the demo's acuity_pass field, not a driving standard. */
const val ACUITY_PASS_LINE_INDEX = 3

/**
 * The spoke pattern used to screen for astigmatism.
 *
 * With regular astigmatism the radial lines do not converge evenly on the retina, so the spokes
 * appear blurred, doubled or smeared in one direction. With normal vision they stay sharp. The
 * holder is asked whether the pattern looks sharp or distorted, which is what makes this a
 * self-reported observation rather than a measured value.
 */
enum class AstigmatismPattern(val id: String, val labelEs: String) {
    RADIAL("astig_radial", "Patrón radial"),
    ;

    /** The answers the holder may pick for this pattern. */
    val answers: List<AstigmatismAnswer> = listOf(
        AstigmatismAnswer.SHARP,
        AstigmatismAnswer.DISTORTED,
        AstigmatismAnswer.VERY_DISTORTED,
    )
}

/** What the holder reports when looking at the astigmatism pattern. */
enum class AstigmatismAnswer(val id: String, val labelEs: String) {
    SHARP("sharp", "Todas las líneas se ven nítidas"),
    DISTORTED("distorted", "Algunas se ven borrosas o dobles"),
    VERY_DISTORTED("very_distorted", "Me cuesta distinguir las líneas"),
    ;

    /** True when the report indicates an astigmatism symptom. */
    val indicatesDistortion: Boolean get() = this != SHARP
}

/** The visual exam a step asks the holder to perform. */
enum class VisionExamKind(val id: String, val titleEs: String) {
    COLOR("color", "Visión de color"),
    ACUITY("acuity", "Agudeza visual"),
    ASTIGMATISM("astigmatism", "Astigmatismo"),
    ;

    /** True when the exam must be answered before the step can be completed. */
    val isRequired: Boolean get() = true
}

/**
 * Number of acuity lines from [lines] that [readings] answered correctly.
 *
 * A blank reading is not counted, so a holder who cannot resolve a line is not penalised twice.
 * [readings] is keyed by [AcuityLine.id].
 */
fun scoreAcuity(
    readings: Map<String, String>,
    lines: List<AcuityLine> = DEFAULT_ACUITY_LINES,
): Int = lines.count { line -> readings[line.id]?.trim().equals(line.answer, ignoreCase = true) }

/**
 * The smallest line the holder read correctly, or null when none was read.
 *
 * The chart is ordered from the largest line to the smallest, so the *last* correct line is the
 * best one the holder managed. Returns the index of that line, which is what the pass threshold
 * compares against.
 */
fun bestAcuityLineIndex(
    readings: Map<String, String>,
    lines: List<AcuityLine> = DEFAULT_ACUITY_LINES,
): Int? = lines.indexOfLast { line -> readings[line.id]?.trim().equals(line.answer, ignoreCase = true) }
    .takeIf { it >= 0 }

/** True when the holder read at least up to [ACUITY_PASS_LINE_INDEX]. */
fun passedAcuityScreening(
    readings: Map<String, String>,
    lines: List<AcuityLine> = DEFAULT_ACUITY_LINES,
): Boolean = (bestAcuityLineIndex(readings, lines) ?: -1) >= ACUITY_PASS_LINE_INDEX
