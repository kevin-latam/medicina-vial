package lat.medicina.shared.domain.model

/**
 * A line of the visual-acuity chart.
 *
 * Each line is a row of letters that get smaller as the chart goes down, the way a Snellen chart
 * works: a holder with myopia cannot resolve the smaller lines, so the smallest line they read
 * correctly is a rough screen of their distance acuity. [letterHeightSp] is the size the line is
 * rendered at, and [answer] is the string the holder has to type.
 */
data class AcuityLine(
    val id: String,
    val answer: String,
    val letterHeightSp: Float,
    val sizeLabelEs: String = "",
    val snellenEquiv: String = "",
)

/**
 * The acuity chart shown during triage, from the largest line to the smallest.
 *
 * The sizes step down in the ratio a Snellen chart uses (each line is half the height of the one
 * above it, doubled every few lines), so the smallest readable line is meaningful rather than
 * arbitrary. The chart is a screening aid on a phone screen, not a clinical refraction.
 */
val DEFAULT_ACUITY_LINES: List<AcuityLine> = listOf(
    AcuityLine(
        id = "acuity_1",
        answer = "FELI",
        letterHeightSp = 48f,
        sizeLabelEs = "Letras muy grandes",
        snellenEquiv = "20/100",
    ),
    AcuityLine(
        id = "acuity_2",
        answer = "ZOBA",
        letterHeightSp = 34f,
        sizeLabelEs = "Letras grandes",
        snellenEquiv = "20/70",
    ),
    AcuityLine(
        id = "acuity_3",
        answer = "MITO",
        letterHeightSp = 24f,
        sizeLabelEs = "Letras medianas",
        snellenEquiv = "20/50",
    ),
    AcuityLine(
        id = "acuity_4",
        answer = "CUBA",
        letterHeightSp = 17f,
        sizeLabelEs = "Letras pequeñas",
        snellenEquiv = "20/40",
    ),
    AcuityLine(
        id = "acuity_5",
        answer = "NANO",
        letterHeightSp = 12f,
        sizeLabelEs = "Letras muy pequeñas",
        snellenEquiv = "20/25",
    ),
)

/**
 * The smallest line a holder must read to pass the acuity screen.
 *
 * It corresponds to roughly 20/40 on a Snellen chart, which is the usual driving threshold for a
 * holder of a professional licence.
 */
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
    SHARP("sharp", "Se ve nítido"),
    DISTORTED("distorted", "Se ve borroso o deformado"),
    VERY_DISTORTED("very_distorted", "Se ve muy deformado"),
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
