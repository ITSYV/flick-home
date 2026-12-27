package app.flick.tv

import android.app.Application

class FlickApplication : Application() {
    private val holder = lazy { FlickRuntime(this) }
    val runtime: FlickRuntime by holder
    /** For callers on other threads, which must never be the ones to start the launcher. */
    fun runningRuntime(): FlickRuntime? = if (holder.isInitialized()) holder.value else null
}
