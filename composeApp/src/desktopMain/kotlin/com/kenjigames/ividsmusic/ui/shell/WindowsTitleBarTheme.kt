package com.kenjigames.ividsmusic.ui.shell

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Window

private interface DwmApi : Library {
    /** Sets a Desktop Window Manager (DWM) attribute on a native Win32 window handle. */
    fun DwmSetWindowAttribute(
        hwnd: Pointer,
        dwAttribute: Int,
        pvAttribute: IntByReference,
        cbAttribute: Int
    ): Int
}

private const val DWMWA_USE_IMMUTABLE_DARK_MODE = 20
private const val DWMWA_BORDER_COLOR = 34
private const val DWMWA_CAPTION_COLOR = 35
private const val DWMWA_TEXT_COLOR = 36
private const val COLORREF_OBSIDIAN_STAGE = 0x00090909
private const val COLORREF_CHALK_INK = 0x00F4F4F4

/**
 * Applies native Windows 11 DWM dark-mode styling (`#090909` caption and border, light title
 * text, and native dark-mode caption glyphs) to [awtWindow] without disabling OS window chrome.
 */
fun applyWindowsDarkTitleBar(awtWindow: Window) {
    val osName = System.getProperty("os.name").orEmpty()
    if (!osName.contains("Windows", ignoreCase = true)) return

    runCatching {
        val hwnd = Native.getWindowPointer(awtWindow) ?: return
        val dwm = Native.load("dwmapi", DwmApi::class.java)
        val intSize = 4
        dwm.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMUTABLE_DARK_MODE, IntByReference(1), intSize)
        dwm.DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, IntByReference(COLORREF_OBSIDIAN_STAGE), intSize)
        dwm.DwmSetWindowAttribute(hwnd, DWMWA_BORDER_COLOR, IntByReference(COLORREF_OBSIDIAN_STAGE), intSize)
        dwm.DwmSetWindowAttribute(hwnd, DWMWA_TEXT_COLOR, IntByReference(COLORREF_CHALK_INK), intSize)
    }
}
