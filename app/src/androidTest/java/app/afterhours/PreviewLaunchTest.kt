package app.afterhours

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import app.afterhours.data.SettingsStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** Covers Android's real ViewModel factory and navigation, without injecting the app graph. */
@RunWith(AndroidJUnit4::class)
class PreviewLaunchTest {
    // TCG can continuously miss animation frame deadlines and prevent instrumentation idle.
    // Keep the real app graph/factory; turn off only decorative effects for this launch check.
    @get:Rule(order=0) val quietLaunch=object:ExternalResource() {
        private var effects=true
        override fun before() { runBlocking {
            dismissSlowEmulatorSystemDialog()
            val settings=SettingsStore(ApplicationProvider.getApplicationContext<AfterHoursApp>())
            effects=settings.flow.first().effects;settings.set("effects",false)
        } }
        override fun after() { runBlocking { SettingsStore(ApplicationProvider.getApplicationContext<AfterHoursApp>()).set("effects",effects) } }
    }
    @get:Rule(order=1) val compose=createAndroidComposeRule<MainActivity>()
    @Test fun normalLaunchOpensVersionedKeylessSearch() {
        dismissSlowEmulatorSystemDialog()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Find a song").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Search") and hasClickAction()).performClick()
        compose.onNodeWithText("AFTERHOURS ${BuildConfig.VERSION_NAME}",ignoreCase=true).assertIsDisplayed()
        compose.onNodeWithText("YouTube search needs no account or developer ID.").assertIsDisplayed()
        compose.onNodeWithText("Search YouTube (unofficial)").assertExists()
    }
}
