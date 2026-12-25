package com.ghostassist.app.llm

import com.ghostassist.app.util.AppLogger

/**
 * Safe JNI availability check and native library loader for llama.cpp / ggml.
 */
object LlamaCppBridge {

    private const val TAG = "LlamaCppBridge"
    private var libraryLoaded: Boolean = false
    private var loadAttempted: Boolean = false

    @Synchronized
    fun isLibraryLoaded(): Boolean {
        if (!loadAttempted) {
            loadAttempted = true
            libraryLoaded = checkNativeAvailability()
        }
        return libraryLoaded
    }

    private fun checkNativeAvailability(): Boolean {
        val classAvailable = try {
            Class.forName(
                "org.nehuatl.llamacpp.LlamaContext",
                false,
                LlamaCppBridge::class.java.classLoader
            ) != null
        } catch (t: Throwable) {
            AppLogger.d(TAG, "LlamaContext class check failed: ${t.message}")
            false
        }

        val candidates = listOf("rnllama", "llama", "ggml", "llamacpp_jni")
        var anyLoaded = false
        for (lib in candidates) {
            try {
                System.loadLibrary(lib)
                AppLogger.i(TAG, "Successfully loaded native library: $lib")
                anyLoaded = true
            } catch (unsatisfied: UnsatisfiedLinkError) {
                AppLogger.d(TAG, "Native library $lib not found in library path: ${unsatisfied.message}")
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Unexpected error loading $lib: ${t.message}", t)
            }
        }
        return classAvailable || anyLoaded
    }
}
