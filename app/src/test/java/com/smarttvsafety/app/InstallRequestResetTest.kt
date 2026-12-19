package com.smarttvsafety.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The update installer is an Activity outside this app, and JVM unit tests have no Android
 * Activity runtime. The lifecycle wiring that drops a failed or cancelled install request is
 * therefore checked against the real source, the same way [WarningPersistenceTest] checks the
 * warning field's save points. `installRequested` lets a manual install keep downloading while
 * automatic updates are off; if it stayed true after a cancel or a failed launch, a later resume
 * would fetch and launch the update again without a fresh tap.
 */
class InstallRequestResetTest {

    private fun mainActivity(): File =
        listOf(
            File("src/main/java/com/smarttvsafety/app/MainActivity.kt"),
            File("app/src/main/java/com/smarttvsafety/app/MainActivity.kt"),
        ).first { it.isFile }

    /** The balanced `{ ... }` body of the first block that starts with [signature]. */
    private fun block(source: String, signature: String, from: Int = 0): String {
        val start = source.indexOf(signature, from)
        assertTrue("missing $signature", start >= 0)
        val open = source.indexOf('{', start)
        assertTrue("missing body for $signature", open >= 0)
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return source.substring(open, i + 1) }
            }
        }
        error("unterminated $signature")
    }

    @Test fun aFailedInstallerLaunchDropsTheRequest() {
        val source = mainActivity().readText()
        val launch = block(source, "private fun launchInstaller(f: java.io.File)")
        val catch = block(launch, "catch (e: Exception)")
        assertTrue("a failed installer launch must clear installRequested", catch.contains("installRequested = false"))
        assertTrue("a failed installer launch must clear installLaunched", catch.contains("installLaunched = false"))
        val permissionOpenFailed = launch.substringAfter("if (!Updater.openUnknownSources(this))")
            .substringBefore("return")
        assertTrue("a permission page that never opens must clear installRequested", permissionOpenFailed.contains("installRequested = false"))
    }

    @Test fun returningFromTheInstallerWithoutInstallingDropsTheRequest() {
        val source = mainActivity().readText()
        val resume = block(source, "override fun onResume()")
        val backFromInstaller = resume.substringAfter("super.onResume()")
            .substringBefore("if (installAfterPermission)")
        assertTrue(
            "coming back from the installer without a new version must clear the request",
            backFromInstaller.contains("if (installLaunched && !installAfterPermission)") &&
                backFromInstaller.contains("installRequested = false") &&
                backFromInstaller.contains("installLaunched = false"),
        )
        val denied = resume.substringAfter("} else {").substringBefore("// The permission can be taken away")
        assertTrue(
            "returning from the permission page without allowing installs must clear the request",
            denied.contains("installLaunched = false") && denied.contains("installRequested = false"),
        )
    }
}
