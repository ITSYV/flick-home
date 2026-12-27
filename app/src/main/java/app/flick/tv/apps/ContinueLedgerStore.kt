package app.flick.tv.apps

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Private to this TV. A damaged record only costs remembered titles, so it starts again empty. */
internal class ContinueLedgerStore(context: Context) {
    private val preferences = context.getSharedPreferences("flick_continue", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var cached: ContinueLedger? = null

    suspend fun observe(items: List<ContinueItem>, activeProfile: String, profileIds: Set<String>): ContinueLedger = mutex.withLock {
        withContext(Dispatchers.IO) {
            val before = cached ?: runCatching { ContinueLedger.read(JSONObject(preferences.getString("ledger", "{}")!!)) }
                .getOrDefault(ContinueLedger())
            val after = before.observe(items, activeProfile, profileIds)
            if (after != before || cached == null) preferences.edit().putString("ledger", after.write().toString()).apply()
            cached = after
            after
        }
    }
}
