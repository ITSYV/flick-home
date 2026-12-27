package app.flick.tv.profiles

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import app.flick.tv.FlickApplication
import app.flick.tv.apps.PlaybackReport
import app.flick.tv.settings.SettingsCodec

/**
 * Tells a companion app which profile is in use, so it can log to the right account, and takes in what is
 * playing for the Continue watching row. The manifest limits both to apps signed with the same key.
 */
class ActiveProfileProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        if (uri.lastPathSegment == "screen") return onScreen()
        val result = MatrixCursor(arrayOf("id", "name", "active"))
        val runtime = (context?.applicationContext as? FlickApplication)?.runningRuntime() ?: return result
        val settings = runtime.store.state.value
        val active = runtime.profileSession.state.value.authorizedProfileId
        settings.profiles.forEach { result.addRow(arrayOf(it.id, it.name, if (it.id == active) 1 else 0)) }
        return result
    }

    /** Playback read from a player that tells Android nothing itself. Empty when there is none. */
    private fun onScreen(): Cursor {
        val result = MatrixCursor(arrayOf("package", "title", "subtitle", "position", "duration", "playing"))
        val player = (context?.applicationContext as? FlickApplication)?.runningRuntime()?.playerScreen ?: return result
        player.current()?.let { result.addRow(arrayOf<Any>(it.packageName, it.title, it.subtitle, player.position(it), it.duration, if (it.playing) 1 else 0)) }
        return result
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val runtime = (context?.applicationContext as? FlickApplication)?.runningRuntime() ?: return null
        if (uri.lastPathSegment != "playing" || values == null) return null
        val name = values.getAsString("package")?.takeIf(SettingsCodec::validPackageName) ?: return null
        runtime.recordPlayback(PlaybackReport(name, values.getAsString("title").orEmpty(), values.getAsString("season"),
            values.getAsString("episode"), values.getAsLong("position") ?: return null, values.getAsLong("duration") ?: return null,
            values.getAsString("artwork")), values.getAsByteArray("picture"))
        return uri
    }
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
}
