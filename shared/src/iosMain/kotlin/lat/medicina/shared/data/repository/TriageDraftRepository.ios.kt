package lat.medicina.shared.data.repository

import lat.medicina.shared.domain.repository.TriageDraftRepository

actual fun createPlatformTriageDraftRepository(): TriageDraftRepository =
    InMemoryTriageDraftRepository()
