package com.example.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

enum class VolumeKeyDirection { NEXT_PAGE, PREV_PAGE }

/**
 * Allows MainActivity hardware volume-key events to turn pages cleanly inside
 * UniversalReaderScreen and PdfReaderScreen when enabled by the user.
 */
class ReaderHardwareBridge {
    @Volatile
    var captureVolumeKeys: Boolean = false

    private val _volumeEvents = MutableSharedFlow<VolumeKeyDirection>(extraBufferCapacity = 4)
    val volumeEvents: SharedFlow<VolumeKeyDirection> = _volumeEvents

    fun emitVolumeKey(dir: VolumeKeyDirection) {
        _volumeEvents.tryEmit(dir)
    }
}

val LocalReaderHardwareBridge = staticCompositionLocalOf { ReaderHardwareBridge() }
