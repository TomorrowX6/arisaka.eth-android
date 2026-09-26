package eth.arisaka.writer

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.LaunchedEffect
import eth.arisaka.writer.ui.WriterScreen
import eth.arisaka.writer.ui.WriterTheme

/** Owns the browser round trip: opens GitHub in a Custom Tab and receives its redirect (singleTask). */
class MainActivity : ComponentActivity() {
    private val model: WriterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity still holds the redirect intent that was already handled.
        if (savedInstanceState == null) handleRedirect(intent)
        setContent {
            val authorizeUrl = model.state.authorizeUrl
            LaunchedEffect(authorizeUrl) {
                if (authorizeUrl != null) model.onAuthorizationLaunched(openInCustomTab(authorizeUrl))
            }
            WriterTheme {
                WriterScreen(state = model.state, onAction = model::dispatch, onUploadImage = model::uploadImage)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRedirect(intent)
    }

    override fun onStop() {
        model.flushLocalDraft()
        super.onStop()
    }

    private fun handleRedirect(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.dataString?.let(model::completeLogin)
    }

    private fun openInCustomTab(url: String): Boolean = try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, Uri.parse(url))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
