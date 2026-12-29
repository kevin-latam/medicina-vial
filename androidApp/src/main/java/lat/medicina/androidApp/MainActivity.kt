package lat.medicina.androidApp

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import lat.medicina.shared.App
import lat.medicina.shared.presentation.LocalGoogleSignIn
import lat.medicina.shared.domain.service.AndroidAuthBrowserBridge
import lat.medicina.shared.presentation.ui.theme.HeroInk

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // White system icons: the strips drawn below fill the system-bar areas with HeroInk,
        // the same color as the in-app footer.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) AndroidAuthBrowserBridge.handleCallbackUri(intent?.dataString)

        // Debug signing keys need not be registered for native Google sign-in; use browser OAuth.
        val googleSignIn = if (BuildConfig.DEBUG) null else AndroidGoogleSignIn(this)
        setContent {
            CompositionLocalProvider(LocalGoogleSignIn provides googleSignIn) {
                Box(modifier = Modifier.fillMaxSize()) {
                    App()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(HeroInk)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsBottomHeight(WindowInsets.navigationBars)
                            .background(HeroInk)
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AndroidAuthBrowserBridge.handleCallbackUri(intent.dataString)
    }
}
