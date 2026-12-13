package lat.medicina.androidApp

import android.app.Application
import lat.medicina.shared.data.cache.AndroidCertificateCacheHolder
import lat.medicina.shared.data.repository.AndroidTriageDraftStoreHolder
import lat.medicina.shared.di.initKoin
import lat.medicina.shared.di.initLogger
import lat.medicina.shared.domain.service.AndroidAuthBrowserBridge
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger

class AndroidApp : Application() {
    override fun onCreate() {
        super.onCreate()

        AndroidAuthBrowserBridge.initialize(this)
        AndroidCertificateCacheHolder.initialize(this)
        AndroidTriageDraftStoreHolder.initialize(this)
        initLogger(isDebug = BuildConfig.DEBUG)

        initKoin {
            if (BuildConfig.DEBUG) {
                androidLogger()
            }
            androidContext(this@AndroidApp)
        }
    }
}
