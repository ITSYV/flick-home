package app.flick.tv.profiles

import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.flick.tv.apps.*
import app.flick.tv.ui.components.NativeTextField
import app.flick.tv.ui.components.TvChoiceDialog
import app.flick.tv.ui.components.TvDialog
import app.flick.tv.ui.components.TvLazyPanel
import app.flick.tv.ui.components.TvPanel
import app.flick.tv.ui.components.TvSettingRow
import app.flick.tv.ui.theme.FlickColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private sealed interface RowStep {
    data object List : RowStep
    data object Add : RowStep
    /** First the app, then its channels: one long list is unusable with a remote. */
    data class Channels(val app: String? = null) : RowStep
    data object Link : RowStep
    data class Catalogues(val found: kotlin.collections.List<AddonCatalogue>, val source: String) : RowStep
    data class Genres(val catalogue: AddonCatalogue, val from: RowStep) : RowStep
}

private const val NO_GENRE = "All"
private fun AddonCatalogue.label() = "$name · ${if (type == "movie") "films" else "series"}"

/** Only an adult reaches this panel. Children see the chosen rows but cannot change them. */
@Composable
internal fun ProfileRowsPanel(profile: Profile, apps: List<AppEntry>, loadChannels: suspend () -> List<AppChannel>,
    loadCatalogues: suspend (String) -> List<AddonCatalogue>, onChange: (List<HomeRow>) -> Unit, onBack: () -> Unit) {
    val allowed = if (profile.child) apps.filter { it.packageName in profile.allowedApps } else apps
    val names = allowed.associate { it.packageName to it.name }
    val openers = HomeRows.openers.filter(names::containsKey)
    var step by remember { mutableStateOf<RowStep>(RowStep.List) }
    var opener by remember(openers) { mutableStateOf(openers.firstOrNull()) }
    var choosingOpener by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<HomeRow?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var channels by remember { mutableStateOf<List<AppChannel>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(step is RowStep.Channels) {
        if (step is RowStep.Channels) channels = try { loadChannels() }
            catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { emptyList() }
    }
    fun go(next: RowStep) { status = null; step = next }
    fun add(row: HomeRow) {
        if (profile.rows.none { it.key == row.key }) onChange((profile.rows + row).take(HomeRows.MAX))
        go(RowStep.List)
    }
    fun pick(catalogue: AddonCatalogue, genre: String) {
        val app = opener ?: return
        val kind = if (catalogue.type == "movie") "films" else "series"
        add(HomeRow(HomeRowKind.Addon, listOf(catalogue.name, genre, kind).filter(String::isNotBlank).joinToString(" · ").take(80), app,
            address = catalogue.address, type = catalogue.type, catalogue = catalogue.id, genre = genre))
    }
    fun fetch(address: String, source: String) {
        if (busy) return
        scope.launch {
            busy = true
            status = "Loading…"
            try {
                val found = loadCatalogues(address)
                if (found.isEmpty()) status = "This addon has no catalogues for the home screen." else go(RowStep.Catalogues(found, source))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: Exception) { status = problem.message?.take(160) ?: "The addon could not be loaded." }
            finally { busy = false }
        }
    }
    @Composable fun note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
    when (val current = step) {
        RowStep.List -> TvPanel("Extra rows", onBack = onBack, focusKey = profile.rows.size) {
            profile.rows.forEach { row -> key(row.key) {
                TvSettingRow(row.title, detail = "Opens in ${names[row.app] ?: "an app that is not allowed here"}", icon = Icons.Default.ViewCarousel,
                    onClick = { selected = row })
            } }
            if (profile.rows.size < HomeRows.MAX) TvSettingRow("Add a row", icon = Icons.Default.Add, onClick = { go(RowStep.Add) })
            note("Rows appear under Continue watching while ${profile.name} is active.")
        }
        RowStep.Add -> TvPanel("Add a row", onBack = { go(RowStep.List) }) {
            TvSettingRow("From an installed app", detail = "Channels the app publishes itself", icon = Icons.Default.Apps, onClick = { go(RowStep.Channels()) })
            if (opener != null) {
                TvSettingRow("Popular films and series", detail = "With a genre if you like", icon = Icons.Default.Movie,
                    onClick = { fetch(HomeRows.CINEMETA, "Popular") })
                TvSettingRow("From an addon link", detail = "The same link as in Nuvio or Stremio", icon = Icons.Default.Link, onClick = { go(RowStep.Link) })
                if (openers.size > 1) TvSettingRow("Open titles in", detail = names[opener].orEmpty(), icon = Icons.Default.PlayArrow,
                    onClick = { choosingOpener = true })
                if (profile.child) note("A genre is no age rating. Check what a row shows before you leave it to the children.")
            } else note(if (profile.child) "Allow Nuvio or Stremio for this profile to add film and series catalogues." else "Install Nuvio or Stremio to add film and series catalogues.")
            status?.let { note(it) }
        }
        is RowStep.Channels -> {
            val byApp = channels?.let { HomeRows.byApp(it, names) }
            val app = current.app
            if (app == null) TvLazyPanel("From an installed app", onBack = { go(RowStep.Add) }, focusKey = byApp?.size ?: -1) {
                items(byApp.orEmpty(), key = { it.first }) { (packageName, offered) ->
                    TvSettingRow(names[packageName].orEmpty(), detail = if (offered.size == 1) offered.first().name else "${offered.size} rows",
                        icon = Icons.Default.Apps, onClick = { go(RowStep.Channels(packageName)) })
                }
                if (byApp.isNullOrEmpty()) item(key = "none") {
                    note(if (byApp == null) "Loading…" else "No installed app offers a row here. Some apps add theirs only after you open them once, and access to TV recommendations must be on.")
                }
            } else TvLazyPanel(names[app] ?: "Rows", onBack = { go(RowStep.Channels()) }, focusKey = app) {
                items(byApp.orEmpty().find { it.first == app }?.second.orEmpty(), key = { it.id }) { channel ->
                    val added = profile.rows.any { it.kind == HomeRowKind.Channel && it.app == app && it.channel == channel.id }
                    TvSettingRow(channel.name, detail = if (added) "Already on this home screen" else "", onClick = {
                        add(HomeRow(HomeRowKind.Channel, channel.name, app, channel = channel.id))
                    })
                }
            }
        }
        RowStep.Link -> TvPanel("Addon link", onBack = { go(RowStep.Add) }) {
            NativeTextField("Link", link, { link = it.trim() }, keyboardType = KeyboardType.Uri)
            TvSettingRow(if (busy) "Loading…" else "Show catalogues", icon = Icons.Default.Check, onClick = {
                val address = HomeRows.address(link)
                if (address == null) status = "Use the full link, ending in /manifest.json." else fetch(address, "Catalogues")
            })
            note("Paste the link with the Google TV app on your phone.")
            status?.let { note(it) }
        }
        is RowStep.Catalogues -> TvLazyPanel(current.source, onBack = { go(RowStep.Add) }) {
            items(current.found, key = { it.type + "/" + it.id }) { catalogue ->
                TvSettingRow(catalogue.label(), detail = if (catalogue.genres.isEmpty()) "" else "Choose a genre next", onClick = {
                    if (catalogue.genres.isEmpty()) pick(catalogue, "") else go(RowStep.Genres(catalogue, current))
                })
            }
        }
        is RowStep.Genres -> TvLazyPanel(current.catalogue.label(), onBack = { go(current.from) }) {
            items((if (current.catalogue.genreRequired) emptyList() else listOf(NO_GENRE)) + current.catalogue.genres.distinct(), key = { it }) { genre ->
                TvSettingRow(genre, onClick = { pick(current.catalogue, if (genre == NO_GENRE && !current.catalogue.genreRequired) "" else genre) })
            }
        }
    }
    if (choosingOpener) TvChoiceDialog("Open titles in", openers, opener ?: openers.first(), { names[it] ?: it }, { opener = it }, { choosingOpener = false })
    selected?.let { row ->
        val index = profile.rows.indexOfFirst { it.key == row.key }
        TvDialog(row.title, onDismiss = { selected = null }) {
            if (index > 0) TvSettingRow("Move up", icon = Icons.Default.ArrowUpward, onClick = {
                onChange(profile.rows.toMutableList().apply { add(index - 1, removeAt(index)) }); selected = null
            })
            TvSettingRow("Remove row", icon = Icons.Default.Delete, onClick = { onChange(profile.rows.filterNot { it.key == row.key }); selected = null })
        }
    }
}
