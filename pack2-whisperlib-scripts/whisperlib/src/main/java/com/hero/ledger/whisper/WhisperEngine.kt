// SPDX-License-Identifier: GPL-3.0-only
package com.hero.ledger.whisper

import java.io.File
import java.util.concurrent.Executors

/**
 * Offline Whisper engine (whisper.cpp). All calls are serialized on one
 * thread because a whisper context is not safe for concurrent use.
 * Audio/transcripts stay in memory; nothing is logged or saved here.
 */
class WhisperEngine private constructor(private var ptr: Long) {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hero-whisper").apply { isDaemon = true }
    }

    /** Blocking; call from a background thread. Returns null on error. */
    fun transcribe(samples: FloatArray, threads: Int = 4, beamSize: Int = 5, audioCtx: Int = 0): String? {
        if (ptr == 0L) return null
        return try {
            executor.submit<String?> { nativeTranscribe(ptr, samples, threads, beamSize, audioCtx) }.get()
        } catch (e: Exception) {
            null
        }
    }

    fun close() {
        val p = ptr
        ptr = 0
        if (p != 0L) executor.execute { nativeFree(p) }
        executor.shutdown()
    }

    private external fun nativeTranscribe(
        ptr: Long, samples: FloatArray, threads: Int, beamSize: Int, audioCtx: Int
    ): String?

    private external fun nativeFree(ptr: Long)

    companion object {
        @Volatile
        private var libraryLoaded = false

        fun isAvailable(): Boolean {
            if (libraryLoaded) return true
            return try {
                try {
                    System.loadLibrary("whisper_v8fp16_va")
                } catch (e: UnsatisfiedLinkError) {
                    System.loadLibrary("whisper")
                }
                libraryLoaded = true
                true
            } catch (e: Throwable) {
                false
            }
        }

        /** Blocking model load (can take seconds for a 253MB model); background thread only. */
        fun create(modelFile: File): WhisperEngine? {
            if (!isAvailable() || !modelFile.isFile) return null
            val ptr = try {
                nativeInit(modelFile.absolutePath)
            } catch (e: Throwable) {
                0L
            }
            return if (ptr != 0L) WhisperEngine(ptr) else null
        }

        @JvmStatic
        private external fun nativeInit(modelPath: String): Long
    }
}
