import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import lat.medicina.shared.App
import lat.medicina.shared.di.initKoin
import lat.medicina.shared.di.initLogger
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initLogger()
    initKoin()

    ComposeViewport(document.body!!) {
        App()
        LaunchedEffect(Unit) {
            document.getElementById("startup")?.remove()
        }
    }
}
