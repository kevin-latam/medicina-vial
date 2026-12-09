package lat.medicina.shared.di

import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration

fun initKoin(appDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    appDeclaration()
    modules(platformModule, appModule, networkModule)
}

/**
 * Convenience overload for iOS (Swift) and Wasm entry points that do not need platform Koin DSL
 * or KoinApplication on their classpath.
 */
fun initKoin() {
    initKoin {}
}

/**
 * Initializes cross-platform Napier logging. Call once at app startup on each platform.
 * Only installs [DebugAntilog] when [isDebug] is true so release builds do not emit debug logs.
 */
fun initLogger(isDebug: Boolean) {
    if (isDebug) {
        Napier.base(DebugAntilog())
    }
}

/**
 * Convenience zero-arg overload for Swift/Wasm entry points.
 */
fun initLogger() {
    initLogger(isDebug = true)
}

