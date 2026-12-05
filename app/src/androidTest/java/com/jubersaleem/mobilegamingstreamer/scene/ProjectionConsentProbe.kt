package com.jubersaleem.mobilegamingstreamer.scene

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern

/** Capture synthetic test UI evidence on a missing consent sheet; never bypass consent or retry capture. */
internal object ProjectionConsentProbe {
    fun approve(device: UiDevice) {
        val allow = device.wait(Until.findObject(By.text(Pattern.compile(
            "Start now|Start recording|Start", Pattern.CASE_INSENSITIVE)).pkg("com.android.systemui")), 15_000)
        // SystemUI variants can use a resource-labelled affirmative control rather
        // than one of the English strings. Still click the real consent dialog;
        // never grant projection via appops or reuse a prior token.
        if (allow == null && device.hasObject(By.res("com.android.systemui", "screen_share_permission_dialog"))) {
            // Android15 landscape consent is a ScrollView; hierarchy evidence
            // shows its warning fills the viewport and the real button is below it.
            // Scroll the system-owned dialog, not the game or an arbitrary view.
            androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector()
                .resourceId("com.android.systemui:id/screen_share_permission_dialog"))
                .scrollIntoView(androidx.test.uiautomator.UiSelector()
                    .textMatches("(?i)Start now|Start recording|Start"))
        }
        val affirmative = allow ?: device.findObject(By.text(Pattern.compile(
            "Start now|Start recording|Start", Pattern.CASE_INSENSITIVE)).pkg("com.android.systemui"))
            ?: device.findObject(By.res("android", "button1").pkg("com.android.systemui"))
        if (affirmative == null) {
            val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "projection-consent-ui.xml")
            val visible = runCatching {
                device.dumpWindowHierarchy(file)
                Regex("(?:text|content-desc)=\"([^\"]+)\"").findAll(file.readText())
                    .map { it.groupValues[1] }.filter { it.isNotBlank() }.distinct().joinToString(" | ").take(3000)
            }.getOrElse { "UI hierarchy unavailable: ${it.javaClass.simpleName}" }
            val hierarchy = runCatching { file.readText().take(2000) }.getOrDefault("unavailable")
            throw AssertionError("System capture-consent button missing; fixture lifecycle=${ProjectionProbeActivity.eventSummary()}; synthetic test UI: $visible; hierarchy=$hierarchy")
        }
        affirmative.click()
    }
}
