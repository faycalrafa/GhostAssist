package com.ghostassist.app.companion.overlay

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ghostassist.app.util.AppLogger

/**
 * Lightweight lifecycle/saved-state/ViewModelStore host so Jetpack Compose `ComposeView`
 * instances run safely inside `WindowManager` overlays owned by an `AccessibilityService`.
 *
 * Each instance is single-use per `attach()`: once [onDestroy] has run, a fresh
 * `ServiceLifecycleOwner` must be created for the next overlay attach cycle because
 * [LifecycleRegistry] cannot transition out of `DESTROYED`.
 */
class ServiceLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private var created = false
    var isDestroyed: Boolean = false
        private set

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    fun attachTo(view: View) {
        try {
            view.setViewTreeLifecycleOwner(this)
            view.setViewTreeViewModelStoreOwner(this)
            view.setViewTreeSavedStateRegistryOwner(this)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed attaching ServiceLifecycleOwner to overlay view: ${t.message}", t)
        }
    }

    fun onCreate() {
        if (isDestroyed) {
            AppLogger.w(TAG, "Ignoring lifecycle transition on destroyed ServiceLifecycleOwner")
            return
        }
        if (created) return
        try {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
            created = true
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed transitioning overlay lifecycle to CREATED: ${t.message}", t)
        }
    }

    fun onStart() {
        if (isDestroyed) {
            AppLogger.w(TAG, "Ignoring lifecycle transition on destroyed ServiceLifecycleOwner")
            return
        }
        if (!created) onCreate()
        try {
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed transitioning overlay lifecycle to STARTED: ${t.message}", t)
        }
    }

    fun onResume() {
        if (isDestroyed) {
            AppLogger.w(TAG, "Ignoring lifecycle transition on destroyed ServiceLifecycleOwner")
            return
        }
        if (!created) onCreate()
        try {
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed transitioning overlay lifecycle to RESUMED: ${t.message}", t)
        }
    }

    fun onPause() {
        if (!created || isDestroyed) return
        try {
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                lifecycleRegistry.currentState = Lifecycle.State.STARTED
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed transitioning overlay lifecycle to STARTED: ${t.message}", t)
        }
    }

    fun onStop() {
        if (!created || isDestroyed) return
        try {
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
                lifecycleRegistry.currentState = Lifecycle.State.CREATED
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed transitioning overlay lifecycle to CREATED: ${t.message}", t)
        }
    }

    fun onDestroy() {
        if (isDestroyed) return
        if (!created) {
            isDestroyed = true
            return
        }
        try {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            store.clear()
            created = false
            isDestroyed = true
        } catch (t: Throwable) {
            isDestroyed = true
            AppLogger.w(TAG, "Failed destroying overlay lifecycle: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "ServiceLifecycleOwner"
    }
}
