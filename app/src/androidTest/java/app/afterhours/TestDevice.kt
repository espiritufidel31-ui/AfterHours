package app.afterhours

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** TCG can show the emulator's System UI watchdog while compiling/installing APKs. */
fun dismissSlowEmulatorSystemDialog() {
    if(!Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish")) return
    val root=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow ?: return
    if(root.findAccessibilityNodeInfosByText("System UI isn't responding").isEmpty()) return
    root.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
}
