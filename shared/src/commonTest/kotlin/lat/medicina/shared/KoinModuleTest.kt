package lat.medicina.shared

import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import lat.medicina.shared.di.initKoin
import lat.medicina.shared.domain.repository.CertificateCache
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.CertificateViewModel
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull

@OptIn(ExperimentalCoroutinesApi::class)
class KoinModuleTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test
    fun koinResolvesCoreAndAppDependencies() {
        val koinApp = initKoin {}
        val json: Json = koinApp.koin.get()
        val httpClient: HttpClient = koinApp.koin.get()
        val authViewModel: AuthViewModel = koinApp.koin.get()
        val certificateRepository: CertificateRepository = koinApp.koin.get()
        val certificateCache: CertificateCache = koinApp.koin.get()
        val certificateViewModel: CertificateViewModel = koinApp.koin.get()

        assertNotNull(json)
        assertNotNull(httpClient)
        assertNotNull(authViewModel)
        assertNotNull(certificateRepository)
        assertNotNull(certificateCache)
        assertNotNull(certificateViewModel)

        httpClient.close()
    }
}


