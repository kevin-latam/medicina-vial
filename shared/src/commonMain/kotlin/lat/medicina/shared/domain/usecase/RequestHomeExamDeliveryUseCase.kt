package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.ServicePricing
import lat.medicina.shared.domain.repository.CertificateRepository

class RequestHomeExamDeliveryUseCase(
    private val repository: CertificateRepository,
) {
    suspend operator fun invoke(
        accessToken: String,
        certId: String,
        city: String,
        address: String,
        whatsappNumber: String,
    ): Result<HomeExamDelivery> = repository.requestHomeExamDelivery(
        accessToken = accessToken,
        certId = certId,
        city = city.trim(),
        address = address.trim(),
        whatsappNumber = whatsappNumber.trim(),
    )

    suspend fun loadExisting(
        accessToken: String,
        certId: String,
    ): Result<HomeExamDelivery?> = repository.findHomeExamDelivery(
        accessToken = accessToken,
        certId = certId,
    )

    suspend fun loadPricing(): Result<ServicePricing> = repository.getServicePricing()
}
