package lat.medicina.shared.presentation

import lat.medicina.shared.domain.model.AcuityLine
import lat.medicina.shared.domain.model.DEFAULT_ACUITY_LINES
import lat.medicina.shared.domain.model.DEFAULT_ISHIHARA_PLATES
import lat.medicina.shared.domain.model.IshiharaPlate
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.model.restoreColorPlates

// Explicit observation in the local draft only. An absent key means not answered yet.
internal const val NOT_VISIBLE = "not_visible"

internal val TriageStep.itemCount: Int
    get() = when (this) {
        TriageStep.COLOR_EXAM -> DEFAULT_ISHIHARA_PLATES.size
        TriageStep.ACUITY_EXAM -> DEFAULT_ACUITY_LINES.size
        else -> 1
    }

internal fun CertificateStep.Triage.forward() =
    if (item + 1 < step.itemCount) copy(item = item + 1) else CertificateStep.Triage(step.next())

internal fun CertificateStep.Triage.backward() =
    if (item > 0) copy(item = item - 1) else CertificateStep.Triage(step.previous(), step.previous().itemCount - 1)

internal val CertificateUiState.visionIndex get() = (step as? CertificateStep.Triage)?.item ?: 0
internal val CertificateUiState.currentPlate get() = colorPlates[visionIndex]
internal val CertificateUiState.currentLine get() = DEFAULT_ACUITY_LINES[visionIndex]

internal fun IshiharaPlate.accepts(value: String?) = value == NOT_VISIBLE || value in choices

private fun AcuityLine.isPartial(value: String) =
    value.length <= answer.length && value.all { it in 'A'..'Z' }

internal fun AcuityLine.accepts(value: String?) =
    value == NOT_VISIBLE || (value != null && value.length == answer.length && isPartial(value))

internal fun CertificateUiState.restorePlates(draft: TriageDraft): CertificateUiState {
    val plates = when {
        draft.plateOrder.isNotEmpty() -> restoreColorPlates(draft.plateOrder)
        draft.colorVisionReadings.isNotEmpty() -> DEFAULT_ISHIHARA_PLATES
        else -> colorPlates
    }
    // Do not attach readings from an invalid or obsolete presentation to a different test.
    val readings = draft.colorVisionReadings.filter { (id, value) ->
        plates?.any { it.id == id && it.accepts(value) } == true
    }
    return copy(colorPlates = plates ?: colorPlates, colorVisionReadings = readings)
}

internal fun validLineReadings(values: Map<String, String>) = values.filter { (id, value) ->
    DEFAULT_ACUITY_LINES.any { it.id == id && (value == NOT_VISIBLE || it.isPartial(value)) }
}

internal fun CertificateUiState.hasCompleteVisionExam() =
    colorPlates.all { it.accepts(colorVisionReadings[it.id]) } &&
        DEFAULT_ACUITY_LINES.all { it.accepts(acuityReadings[it.id]) } && astigmatismAnswer != null
