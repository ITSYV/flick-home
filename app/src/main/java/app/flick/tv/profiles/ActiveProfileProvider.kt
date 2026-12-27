package app.flick.tv.profiles

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import app.flick.tv.FlickApplication

/**
 * Tells a companion app which profile is in use, so it can log to the right account. The manifest limits it
 * to apps signed with the same key. Only the ID, name and active flag are shared.
 */
class ActiveProfileProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val result = MatrixCursor(arrayOf("id", "name", "active"))
        val runtime = (context?.applicationContext as? FlickApplication)?.runningRuntime() ?: return result
        val settings = runtime.store.state.value
        val active = runtime.profileSession.state.value.authorizedProfileId
        settings.profiles.forEach { result.addRow(arrayOf(it.id, it.name, if (it.id == active) 1 else 0)) }
        return result
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
}
