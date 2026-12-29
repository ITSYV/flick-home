package app.flick.tv.apps

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Private to this TV. Pictures are kept only as long as their title is in the row. */
internal class WatchedStore(context: Context) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("flick_watched", Context.MODE_PRIVATE)
    private val pictures = File(app.filesDir, "watched")
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(runCatching { WatchedLog.read(JSONObject(preferences.getString("log", "{}")!!)) }.getOrDefault(WatchedLog()))
    val state = mutable.asStateFlow()

    suspend fun record(profile: String, profiles: Set<String>, report: PlaybackReport, picture: ByteArray?, earlier: String? = null) = change { log ->
        val saved = report.artwork?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: picture?.let { save(report, it) }
        // Before its number was known the same episode stood here under its long title.
        (if (earlier == null) log else log.forget(profile, report.packageName, earlier)).keepProfiles(profiles).record(profile, report.copy(artwork = saved), System.currentTimeMillis())
    }

    suspend fun remove(profile: String, item: ContinueItem) = change { it.remove(profile, item) }

    private suspend fun change(edit: (WatchedLog) -> WatchedLog) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val before = mutable.value
            val after = edit(before)
            if (after == before) return@withContext
            preferences.edit().putString("log", after.write().toString()).apply()
            fun used(log: WatchedLog) = log.people.values.flatten().mapNotNullTo(mutableSetOf()) { it.artwork?.substringAfterLast('/') }
            val now = used(after)
            if (now != used(before)) pictures.listFiles()?.filter { it.name !in now }?.forEach(File::delete)
            mutable.value = after
        }
    }

    private fun save(report: PlaybackReport, bytes: ByteArray): String? {
        if (bytes.size > 400_000) return null
        val name = MessageDigest.getInstance("SHA-256").digest((report.packageName + "\n" + report.title + "\n" + report.season + "\n" + report.episode).toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32) + ".jpg"
        return runCatching {
            pictures.mkdirs()
            val file = File(pictures, name)
            if (!file.isFile) file.writeBytes(bytes)
            "file://" + file.path
        }.getOrNull()
    }
}
