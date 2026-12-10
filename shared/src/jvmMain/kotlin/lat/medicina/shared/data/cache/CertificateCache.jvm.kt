package lat.medicina.shared.data.cache

import lat.medicina.shared.domain.repository.CertificateCache

actual fun createPlatformCertificateCache(): CertificateCache = InMemoryCertificateCache()
