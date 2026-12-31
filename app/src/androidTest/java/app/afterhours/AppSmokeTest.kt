package app.afterhours

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue

@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Before fun dismissEmulatorDialog() { dismissSlowEmulatorSystemDialog() }
    private fun applyTheme(theme:String,label:String) {
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Apply $theme") or hasText("$theme is active"))
        val apply=compose.onAllNodesWithText("Apply $theme")
        if(apply.fetchSemanticsNodes().isNotEmpty()) apply.onFirst().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("$theme is active").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun launchLibraryAndThemeSettingsAreReachable() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Find a song").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Library") and hasClickAction()).performClick()
        compose.onNodeWithText("Achievements").performClick()
        compose.onNodeWithText("complete",substring=true).assertExists()
        compose.onNode(hasText("Settings") and hasClickAction()).performClick()
        applyTheme("Cyberpunk","02 / Cyberpunk — signal & interference")
        compose.onNodeWithText("Cyberpunk is active").assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNode(hasText("Settings") and hasClickAction()).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Cyberpunk is active"))
        compose.onNodeWithText("Cyberpunk is active").assertExists()
    }
    @Test fun discoveryHeadingRemainsReadableInEveryTheme() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Find a song").fetchSemanticsNodes().isNotEmpty() }
        listOf("Minimalist" to "01 / Minimalist — quiet & spacious","Cyberpunk" to "02 / Cyberpunk — signal & interference","Tokyo Ghoul" to "03 / Tokyo Ghoul inspired — ink & shadow").forEach { (theme,label)->
            compose.onNode(hasText("Settings") and hasClickAction()).performClick()
            applyTheme(theme,label)
            compose.onNode(hasText("Search") and hasClickAction()).performClick()
            val results=mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("Discovery").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            assertTrue("$theme heading must be light on its dark background",results.single().layoutInput.style.color.luminance()>.6f)
        }
    }
}
