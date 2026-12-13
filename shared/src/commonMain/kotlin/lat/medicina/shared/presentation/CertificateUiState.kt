package lat.medicina.shared.presentation

import lat.medicina.shared.domain.model.AstigmatismAnswer
import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.DEFAULT_ACUITY_LINES
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.PaymentMethod
import lat.medicina.shared.domain.model.ServicePricing
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.model.formatCedulaOrNull

private const val DEFAULT_BIRTH_MONTH = 5
private const val DEFAULT_BIRTH_YEAR = 1983

sealed interface CertificateStep {
    data object Loading : CertificateStep
    data class Triage(val step: TriageStep) : CertificateStep
    data class CertificateList(val certificates: List<CertificateEntitlement>) : CertificateStep
    data class ProcessingPayment(val message: String) : CertificateStep
    data class ActiveTemporary(
        val certificate: CertificateEntitlement,
        val isOfflineCache: Boolean,
    ) : CertificateStep

    data class PhysicalClaimed(
        val certificate: CertificateEntitlement,
        val isOfflineCache: Boolean,
    ) : CertificateStep

    data class Rejected(
        val ruleId: String,
        val messageEs: String,
    ) : CertificateStep

    data class Error(
        val message: String,
        val canRetry: Boolean = true,
    ) : CertificateStep
}

sealed interface TriageFormEvent {
    data class FullNameChanged(val value: String) : TriageFormEvent
    data class CedulaPrefixSelected(val prefix: CedulaPrefix) : TriageFormEvent
    data class CedulaDigitsChanged(val value: String) : TriageFormEvent
    data class BirthMonthSelected(val month: Int) : TriageFormEvent
    data class BirthYearSelected(val year: Int) : TriageFormEvent
    data class SexSelected(val sex: BiologicalSex) : TriageFormEvent
    data class BloodTypeSelected(val bloodType: BloodType) : TriageFormEvent
    data class UsesGlassesSelected(val usesGlasses: Boolean) : TriageFormEvent
    data class GradeSelected(val grade: CertificateGrade) : TriageFormEvent
    data class ColorVisionReadingChanged(val plateId: String, val reading: String) : TriageFormEvent
    data class AcuityReadingChanged(val lineId: String, val reading: String) : TriageFormEvent
    data class AstigmatismAnswerSelected(val answer: AstigmatismAnswer) : TriageFormEvent
    data class PaymentReferenceChanged(val value: String) : TriageFormEvent
    data class PaymentMethodSelected(val method: PaymentMethod) : TriageFormEvent
}

/**
 * The screens of the triage questionnaire, in order.
 *
 * Each screen is one focused task: identity data, medical data, school grade, the colour-vision
 * exam and finally payment. Keeping them separate means a single screen only ever asks for one
 * kind of answer, which matters most for the interactive exam on step 4.
 */
enum class TriageStep(val titleEs: String) {
    IDENTITY("Datos de identidad"),
    MEDICAL_DATA("Datos médicos"),
    GRADE("Grado de la licencia"),
    COLOR_EXAM("Examen de visión de color"),
    ACUITY_EXAM("Examen de agudeza visual"),
    ASTIGMATISM_EXAM("Examen de astigmatismo"),
    PAYMENT("Pago"),
    ;

    val isLast: Boolean get() = this == entries.last()

    fun next(): TriageStep = entries.getOrElse(ordinal + 1) { this }

    fun previous(): TriageStep = entries.getOrElse(ordinal - 1) { this }
}

sealed interface HomeExamEvent {
    data class ToggleExpanded(val checked: Boolean) : HomeExamEvent
    data class CitySelected(val city: String) : HomeExamEvent
    data class AddressChanged(val address: String) : HomeExamEvent
    data class WhatsappChanged(val whatsapp: String) : HomeExamEvent
    data object SubmitAndPay : HomeExamEvent
}

data class HomeExamUiState(
    val isExpanded: Boolean = false,
    val selectedCity: String = "Distrito Capital",
    val addressInput: String = "",
    val whatsappInput: String = "",
    val errorMessage: String? = null,
    val isProcessingPayment: Boolean = false,
    val deliveryAmountVes: Double = 900.0,
    val delivery: HomeExamDelivery? = null,
)

data class CertificateUiState(
    val step: CertificateStep = CertificateStep.Triage(TriageStep.IDENTITY),
    val fullNameInput: String = "",
    val fullNameError: String? = null,
    val cedulaPrefix: CedulaPrefix = CedulaPrefix.V,
    val cedulaDigitsInput: String = "",
    val cedulaError: String? = null,
    val birthMonth: Int = DEFAULT_BIRTH_MONTH,
    val birthYear: Int = DEFAULT_BIRTH_YEAR,
    val selectedSex: BiologicalSex = BiologicalSex.FEMALE,
    val bloodType: BloodType = BloodType.NONE,
    val usesGlasses: Boolean = false,
    val certificateGrade: CertificateGrade = CertificateGrade.GRADE_3,
    val colorVisionReadings: Map<String, String> = emptyMap(),
    val acuityReadings: Map<String, String> = emptyMap(),
    val astigmatismAnswer: AstigmatismAnswer? = null,
    val paymentReference: String = "",
    val paymentReferenceError: String? = null,
    val paymentMethod: PaymentMethod = PaymentMethod.PAGO_MOVIL,
    val activeCertId: String? = null,
    val activeIdempotencyKey: String? = null,
    val pricing: ServicePricing = ServicePricing(),
    val homeExam: HomeExamUiState = HomeExamUiState(),
    val isDeletingData: Boolean = false,
)

sealed interface CertificateEffect {
    data class CopyPickupCode(val code: String) : CertificateEffect
    data class ShowSnackbar(val message: String) : CertificateEffect
}

/** The triage step currently on screen, or null when the flow is outside the questionnaire. */
fun CertificateUiState.currentTriageStep(): TriageStep? =
    (step as? CertificateStep.Triage)?.step

internal const val MIN_NAME_LENGTH = 3
internal const val MIN_PAYMENT_REFERENCE_LENGTH = 4

internal const val FULL_NAME_ERROR = "Ingresa apellidos y nombres completos"
internal const val CEDULA_ERROR = "Ingresa un número de cédula válido (5 a 9 dígitos)"
internal const val PAYMENT_REFERENCE_ERROR = "Ingresa la referencia de tu pago (mínimo 4 dígitos)"

/** True when the identity fields hold a usable name and cédula. */
internal fun CertificateUiState.isIdentityComplete(): Boolean =
    fullNameInput.trim().length >= MIN_NAME_LENGTH &&
        formatCedulaOrNull(cedulaPrefix, cedulaDigitsInput) != null

/** The error to show under the payment-reference field, or null when it is acceptable. */
internal fun CertificateUiState.paymentReferenceProblem(): String? =
    if (paymentReference.trim().length < MIN_PAYMENT_REFERENCE_LENGTH) PAYMENT_REFERENCE_ERROR else null

/**
 * Whether the holder may leave [step] for the next one.
 *
 * Only the steps that need something from the holder gate the button: identity and payment cannot
 * be left empty. The remaining steps carry a sensible default the holder may change, so blocking
 * them would only add friction. The navigation button and the ViewModel both read this, so the
 * button is only ever disabled when the ViewModel would genuinely refuse to advance.
 */
internal fun CertificateUiState.canProceedFrom(step: TriageStep): Boolean = when (step) {
    TriageStep.IDENTITY -> isIdentityComplete()
    TriageStep.ACUITY_EXAM -> isAcuityComplete()
    TriageStep.ASTIGMATISM_EXAM -> isAstigmatismComplete()
    TriageStep.PAYMENT -> paymentReferenceProblem() == null
    else -> true
}

/**
 * Whether the holder has started the acuity chart.
 *
 * Only the first line is required. Answering a smaller line blank is a real observation — it means
 * the holder could not resolve it — so demanding an answer for every line would push them into
 * guessing and would make the score meaningless.
 */
internal fun CertificateUiState.isAcuityComplete(): Boolean {
    val firstLine = DEFAULT_ACUITY_LINES.firstOrNull() ?: return true
    return !acuityReadings[firstLine.id].isNullOrBlank()
}

/** Whether the holder has reported how the astigmatism pattern looks. */
internal fun CertificateUiState.isAstigmatismComplete(): Boolean = astigmatismAnswer != null

/** Snapshot of the questionnaire answers, for durable storage on the device. */
internal fun CertificateUiState.toTriageDraft(): TriageDraft = TriageDraft(
    fullName = fullNameInput,
    cedulaPrefix = cedulaPrefix,
    cedulaDigits = cedulaDigitsInput,
    birthMonth = birthMonth,
    birthYear = birthYear,
    biologicalSex = selectedSex,
    bloodType = bloodType,
    usesGlasses = usesGlasses,
    certificateGrade = certificateGrade,
    colorVisionReadings = colorVisionReadings,
    acuityReadings = acuityReadings,
    astigmatismAnswer = astigmatismAnswer,
)

/**
 * Restores a stored [draft] into this state.
 *
 * Only the answers are restored. The step, the payment reference and the certificate identifiers
 * are deliberately left alone: a draft is a record of what the holder answered, not of where they
 * were, and reopening the questionnaire on the payment step without a live reservation would be
 * wrong.
 */
internal fun CertificateUiState.mergeDraft(draft: TriageDraft): CertificateUiState = copy(
    fullNameInput = draft.fullName,
    cedulaPrefix = draft.cedulaPrefix,
    cedulaDigitsInput = draft.cedulaDigits,
    birthMonth = draft.birthMonth,
    birthYear = draft.birthYear,
    selectedSex = draft.biologicalSex,
    bloodType = draft.bloodType,
    usesGlasses = draft.usesGlasses,
    certificateGrade = draft.certificateGrade,
    colorVisionReadings = draft.colorVisionReadings,
    acuityReadings = draft.acuityReadings,
    astigmatismAnswer = draft.astigmatismAnswer,
)
