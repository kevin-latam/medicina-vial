package lat.medicina.shared.presentation

import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.BloodType
import lat.medicina.shared.domain.model.CedulaPrefix
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateGrade
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.ServicePricing

private const val DEFAULT_BIRTH_MONTH = 5
private const val DEFAULT_BIRTH_YEAR = 1983

sealed interface CertificateStep {
    data object Loading : CertificateStep
    data object TriageCapture : CertificateStep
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
    data class CedulaDigitsChanged(val digits: String) : TriageFormEvent
    data class BirthMonthSelected(val month: Int) : TriageFormEvent
    data class BirthYearSelected(val year: Int) : TriageFormEvent
    data class SexSelected(val sex: BiologicalSex) : TriageFormEvent
    data class BloodTypeSelected(val bloodType: BloodType) : TriageFormEvent
    data class UsesGlassesSelected(val usesGlasses: Boolean) : TriageFormEvent
    data class GradeSelected(val grade: CertificateGrade) : TriageFormEvent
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
    val step: CertificateStep = CertificateStep.TriageCapture,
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
    val activeCertId: String? = null,
    val activeIdempotencyKey: String? = null,
    val pricing: ServicePricing = ServicePricing(),
    val homeExam: HomeExamUiState = HomeExamUiState(),
)

sealed interface CertificateEffect {
    data class CopyPickupCode(val code: String) : CertificateEffect
    data class ShowSnackbar(val message: String) : CertificateEffect
}
