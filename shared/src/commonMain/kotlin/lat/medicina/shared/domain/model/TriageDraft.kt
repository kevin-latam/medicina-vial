package lat.medicina.shared.domain.model

/**
 * The answers the holder has given so far in the triage questionnaire.
 *
 * This is the payload of a resumable draft: it is written to durable device storage on every
 * change, so a holder who closes the app mid-way does not lose the exam results they already
 * entered. It contains no certificate and no payment reference, so it can be stored without
 * handling anything as sensitive as a reserved serial.
 */
@kotlinx.serialization.Serializable
data class TriageDraft(
    val fullName: String = "",
    val cedulaPrefix: CedulaPrefix = CedulaPrefix.V,
    val cedulaDigits: String = "",
    val birthMonth: Int = 5,
    val birthYear: Int = 1983,
    val biologicalSex: BiologicalSex = BiologicalSex.FEMALE,
    val bloodType: BloodType = BloodType.NONE,
    val usesGlasses: Boolean = false,
    val certificateGrade: CertificateGrade = CertificateGrade.GRADE_3,
    val colorVisionReadings: Map<String, String> = emptyMap(),
    val acuityReadings: Map<String, String> = emptyMap(),
    val astigmatismAnswer: AstigmatismAnswer? = null,
    val plateOrder: List<PlateOrder> = emptyList(),
) {
    /** True when the holder has not entered anything worth keeping. */
    val isEmpty: Boolean
        get() = fullName.isBlank() &&
            cedulaDigits.isBlank() &&
            colorVisionReadings.isEmpty() &&
            acuityReadings.isEmpty() &&
            astigmatismAnswer == null
}
