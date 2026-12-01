package com.kenjigames.ividsmusic.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests confirming error notifications suppress transient popups and populate copyable [AppErrorLog].
 */
class AppErrorLogAndToastTest {

    /** Verifies `ToastController.show(..., isError = true)` logs without showing a 1-second banner popup. */
    @Test
    fun errorToastsLogSilentlyWithoutBannerPopup() {
        AppErrorLog.clear()
        val controller = ToastController()

        controller.show("Stream resolution failed: detailed diagnostics", isError = true)
        assertNull(controller.current.value)
        assertEquals(1, AppErrorLog.entries.value.size)
        assertTrue(AppErrorLog.formatAll(AppErrorLog.entries.value).contains("Stream resolution failed"))

        controller.show("Copied", isError = false)
        assertEquals("Copied", controller.current.value?.text)
        AppErrorLog.clear()
        assertTrue(AppErrorLog.entries.value.isEmpty())
    }
}
