package com.kenjigames.ividsmusic.platform

import com.kenjigames.ividsmusic.domain.model.AudioEngineCommand
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Registers Windows global hardware media hotkeys (`Play/Pause`, `Next`, `Previous`, `Stop`) via
 * Win32 `RegisterHotKey` so media keys control IVIDS Music even when unfocused or minimized to tray.
 */
class WindowsSmtcBridge {

    private interface User32HotKeyLib : Library {
        fun RegisterHotKey(hWnd: Pointer?, id: Int, fsModifiers: Int, vk: Int): Boolean
        fun UnregisterHotKey(hWnd: Pointer?, id: Int): Boolean
        fun PeekMessageW(lpMsg: Msg, hWnd: Pointer?, wMsgFilterMin: Int, wMsgFilterMax: Int, wRemoveMsg: Int): Boolean
        fun PostThreadMessageW(idThread: Int, msg: Int, wParam: Pointer?, lParam: Pointer?): Boolean
    }

    private interface Kernel32Lib : Library {
        fun GetCurrentThreadId(): Int
    }

    @Structure.FieldOrder("hwnd", "message", "wParam", "lParam", "time", "ptX", "ptY")
    class Msg : Structure() {
        @JvmField var hwnd: Pointer? = null
        @JvmField var message: Int = 0
        @JvmField var wParam: Pointer? = null
        @JvmField var lParam: Pointer? = null
        @JvmField var time: Int = 0
        @JvmField var ptX: Int = 0
        @JvmField var ptY: Int = 0
    }

    private val running = AtomicBoolean(false)
    @Volatile
    private var workerThreadId: Int = 0
    private var workerThread: Thread? = null

    /**
     * Starts listening for global Windows hardware media keys on a lightweight daemon thread and
     * dispatches mapped [AudioEngineCommand] events to [onCommand].
     */
    fun start(onCommand: (AudioEngineCommand) -> Unit) {
        val osName = System.getProperty("os.name").orEmpty()
        if (!osName.contains("Windows", ignoreCase = true) || running.getAndSet(true)) return

        val user32 = runCatching { Native.load("user32", User32HotKeyLib::class.java) }.getOrNull() ?: return
        val kernel32 = runCatching { Native.load("kernel32", Kernel32Lib::class.java) }.getOrNull()

        workerThread = thread(isDaemon = true, name = "ivids-global-media-keys") {
            workerThreadId = kernel32?.GetCurrentThreadId() ?: 0
            val registeredIds = mutableListOf<Int>()
            HOTKEY_BINDINGS.forEach { (id, vk) ->
                if (runCatching { user32.RegisterHotKey(null, id, 0, vk) }.getOrDefault(false)) {
                    registeredIds += id
                }
            }
            if (registeredIds.isEmpty()) {
                running.set(false)
                return@thread
            }

            val msg = Msg()
            try {
                while (running.get()) {
                    var hasMessage = runCatching {
                        user32.PeekMessageW(msg, null, 0, 0, PM_REMOVE)
                    }.getOrDefault(false)
                    while (hasMessage && running.get()) {
                        if (msg.message == WM_HOTKEY) {
                            val id = Pointer.nativeValue(msg.wParam).toInt()
                            when (id) {
                                ID_PLAY_PAUSE -> onCommand(AudioEngineCommand.TOGGLE_PLAY_PAUSE)
                                ID_NEXT -> onCommand(AudioEngineCommand.NEXT)
                                ID_PREV -> onCommand(AudioEngineCommand.PREVIOUS)
                                ID_STOP -> onCommand(AudioEngineCommand.PAUSE)
                            }
                        } else if (msg.message == WM_QUIT) {
                            running.set(false)
                            break
                        }
                        hasMessage = runCatching {
                            user32.PeekMessageW(msg, null, 0, 0, PM_REMOVE)
                        }.getOrDefault(false)
                    }
                    if (running.get()) {
                        runCatching { Thread.sleep(40L) }
                    }
                }
            } finally {
                registeredIds.forEach { id -> runCatching { user32.UnregisterHotKey(null, id) } }
                workerThreadId = 0
            }
        }
    }

    /**
     * Unregisters global media hotkeys and stops the background listener thread cleanly.
     */
    fun stop() {
        running.set(false)
        val tid = workerThreadId
        if (tid != 0) {
            runCatching {
                val user32 = Native.load("user32", User32HotKeyLib::class.java)
                user32.PostThreadMessageW(tid, WM_QUIT, null, null)
            }
        }
        workerThread = null
    }

    private companion object {
        const val WM_HOTKEY = 0x0312
        const val WM_QUIT = 0x0012
        const val PM_REMOVE = 0x0001
        const val ID_PLAY_PAUSE = 101
        const val ID_NEXT = 102
        const val ID_PREV = 103
        const val ID_STOP = 104
        const val VK_MEDIA_NEXT_TRACK = 0xB0
        const val VK_MEDIA_PREV_TRACK = 0xB1
        const val VK_MEDIA_STOP = 0xB2
        const val VK_MEDIA_PLAY_PAUSE = 0xB3

        val HOTKEY_BINDINGS = listOf(
            ID_PLAY_PAUSE to VK_MEDIA_PLAY_PAUSE,
            ID_NEXT to VK_MEDIA_NEXT_TRACK,
            ID_PREV to VK_MEDIA_PREV_TRACK,
            ID_STOP to VK_MEDIA_STOP
        )
    }
}
