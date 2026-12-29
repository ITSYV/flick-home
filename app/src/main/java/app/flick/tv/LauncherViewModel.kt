package app.flick.tv

import android.app.Application
import android.net.Uri
import app.flick.tv.themes.ThemeCatalog
import app.flick.tv.themes.ThemeDefinition
import app.flick.tv.themes.ThemeDocuments
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.flick.tv.apps.AndroidCatalogue
import app.flick.tv.apps.AppEntry
import app.flick.tv.apps.ContinueItem
import app.flick.tv.apps.ContinueLedger
import app.flick.tv.apps.ContinueLedgerStore
import app.flick.tv.apps.HomeRow
import app.flick.tv.apps.HomeRowItem
import app.flick.tv.apps.HomeRowSource
import app.flick.tv.apps.LoadedHomeRow
import app.flick.tv.screensaver.ImmichAlbum
import app.flick.tv.screensaver.ImmichStore
import app.flick.tv.home.HomePolicy
import app.flick.tv.home.HomeState
import app.flick.tv.homeassistant.HaControl
import app.flick.tv.homeassistant.HaControlSpec
import app.flick.tv.homeassistant.HaPolicy
import app.flick.tv.homeassistant.HomeAssistantRepository
import app.flick.tv.profiles.Profile
import app.flick.tv.profiles.ProfileSecurity
import app.flick.tv.profiles.withChildApp
import app.flick.tv.profiles.withoutProfile
import app.flick.tv.settings.LauncherSettings
import app.flick.tv.settings.SettingsCodec
import app.flick.tv.settings.SettingsStore
import app.flick.tv.wallpaper.WallpaperRepository
import app.flick.tv.wallpaper.WallpaperSettings
import app.flick.tv.weather.WeatherRepository
import app.flick.tv.weather.WeatherLocation
import app.flick.tv.weather.refreshWeather
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val runtime = (application as FlickApplication).runtime
    private val store = runtime.store
    private val profiles = runtime.profiles
    private val catalogue = runtime.catalogue
    private val weather = WeatherRepository()
    private val homeAssistant = runtime.homeAssistant
    private val wallpapers = runtime.wallpapers
    private val backups = runtime.backups
    private val themeDocuments = ThemeDocuments(application)
    private val mutable = MutableStateFlow(HomeState(settings = store.state.value, profileSession = runtime.profileSession.state.value))
    val state = mutable.asStateFlow()
    private val profileLock = runtime.profileLock
    private val privilegedJobs = runtime.privilegedJobs
    private var switchingProfile: Boolean
        get() = runtime.switchingProfile
        set(value) { runtime.switchingProfile = value }
    private var allApps = emptyList<AppEntry>()
    private var allContinue = emptyList<ContinueItem>()
    private val continueStore = ContinueLedgerStore(application)
    private var continueLedger = ContinueLedger()
    private var placeSearch: Job? = null
    private var placeSearchGeneration = 0L
    private var weatherLoop: Job? = null
    private var displayedWeatherLocation: WeatherLocation? = null
    private val catalogueActive = MutableStateFlow(false)
    private var continueRead: Job? = null
    private val rowSource = HomeRowSource(application)
    private var rowsRead: Job? = null
    private var active = true

    init {
        viewModelScope.launch {
            combine(catalogue.revision, catalogueActive) { _, visible -> visible }.collectLatest { visible ->
                if (visible) {
                    try {
                        allApps = catalogue.apps()
                        updateCatalogue()
                        mutable.update { it.copy(loading = false) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        mutable.update { it.copy(loading = false) }
                        message("Apps could not be loaded. Open Home to try again.")
                    }
                }
            }
        }
        viewModelScope.launch { backups.state.collect { value -> mutable.update { it.copy(backup = value) } } }
        viewModelScope.launch { runtime.profileSession.state.collect { session ->
            mutable.update { it.copy(profileSession = session, profileError = null, profileErrorTarget = null) }
            updateCatalogue()
            refreshContinue()
            refreshRows()
            if (!runtime.canManage()) backups.discard()
        } }
        viewModelScope.launch { store.state.collect { settings ->
            runtime.reconcileProfileSession()
            val previous = mutable.value.settings
            mutable.update { it.copy(settings = settings, profileSession = runtime.profileSession.state.value) }
            updateCatalogue()
            if (previous.activeProfileId != settings.activeProfileId || previous.showContinue != settings.showContinue || previous.profiles != settings.profiles ||
                HomePolicy.canManage(previous) != HomePolicy.canManage(settings)) { refreshContinue(); refreshRows() }
        } }
        viewModelScope.launch { runtime.remoteButtons.state.collect { value -> mutable.update { it.copy(remoteButtons = value) } } }
        viewModelScope.launch { runtime.appProfiles.names.collect { value -> mutable.update { it.copy(appProfileNames = value) } } }
        viewModelScope.launch { runtime.watched.state.collect { if (active) updateCatalogue() } }
        viewModelScope.launch { runtime.immich.url.collect { value -> mutable.update { it.copy(immichUrl = value) } } }
        viewModelScope.launch { runtime.profileRequests.collect { value -> mutable.update { it.copy(profileRequestVersion = value) } } }
        viewModelScope.launch { store.requiresRecovery.collect { required -> mutable.update { it.copy(recoveryRequired = required) } } }
        viewModelScope.launch { runtime.updates.state.collect { update -> mutable.update { it.copy(update = update) } } }
        viewModelScope.launch { homeAssistant.configuration.collect { value -> mutable.update { it.copy(haConfiguration = value) } } }
        viewModelScope.launch { homeAssistant.connectionState.collect { value -> mutable.update { it.copy(haConnectionState = value) } } }
        viewModelScope.launch { homeAssistant.controls.collect { value -> mutable.update { it.copy(homeControls = value) } } }
        viewModelScope.launch { runtime.bridge.state.collect { value -> mutable.update { it.copy(bridge = value) } } }
        viewModelScope.launch { runtime.bridge.homeText.collect { value -> mutable.update { it.copy(homeText = value) } } }
        viewModelScope.launch { runtime.notifications.state.collect { value -> mutable.update { it.copy(notifications = value) } } }
        viewModelScope.launch { wallpapers.settings.collect { value -> mutable.update { it.copy(wallpaperSettings = value) } } }
        viewModelScope.launch { wallpapers.current.collect { value -> mutable.update { it.copy(wallpaperUri = value?.uri) } } }
    }

    fun setActive(active: Boolean) {
        this.active = active
        catalogueActive.value = active
        wallpapers.setActive(active)
        weatherLoop?.cancel()
        if (active) {
            refreshContinue()
            refreshRows()
            weatherLoop = viewModelScope.launch {
                store.state.map { settings -> settings.weatherLocation.takeIf { settings.showWeather } }.distinctUntilChanged().collectLatest { location ->
                    if (displayedWeatherLocation != location) {
                        displayedWeatherLocation = location
                        mutable.update { it.copy(weather = null) }
                    }
                    if (location != null) refreshWeather(
                        load = { weather.conditions(location) },
                        onReading = { reading -> mutable.update { it.copy(weather = reading) } },
                    )
                }
            }
        } else { continueRead?.cancel(); rowsRead?.cancel() }
    }

    /** Rows belong to the unlocked profile. A slow answer never lands in the profile chosen after it. */
    private fun refreshRows() {
        rowsRead?.cancel()
        val profile = runtime.profileSession.profile(store.state.value)
        val wanted = profile?.rows.orEmpty().filter { runtime.canLaunch(it.app) }
        mutable.update { shown -> shown.copy(rows = shown.rows.filter { it.row in wanted }.sortedBy { wanted.indexOf(it.row) }) }
        if (!active || wanted.isEmpty()) return
        val generation = runtime.profileSession.state.value.generation
        rowsRead = viewModelScope.launch {
            wanted.forEach { row -> launch {
                val items = try { rowSource.load(row) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { return@launch }
                if (runtime.profileSession.profile(store.state.value)?.id != profile?.id ||
                    runtime.profileSession.state.value.generation != generation) return@launch
                mutable.update { shown -> shown.copy(rows = (shown.rows.filterNot { it.row == row } +
                    listOfNotNull(LoadedHomeRow(row, items).takeIf { items.isNotEmpty() })).sortedBy { wanted.indexOf(it.row) }) }
            } }
        }
    }

    private fun refreshContinue() {
        continueRead?.cancel()
        val settings = store.state.value
        val profile = runtime.profileSession.profile(settings)
        if (!active || !state.value.continueAccess || !settings.showContinue || profile == null) {
            allContinue = emptyList()
            updateCatalogue()
            return
        }
        val generation = runtime.profileSession.state.value.generation
        continueRead = task {
            val items = catalogue.continueItems()
            if (runtime.profileSession.profile(store.state.value)?.id == profile.id &&
                runtime.profileSession.state.value.generation == generation) {
                continueLedger = continueStore.observe(items, profile.id, settings.profiles.mapTo(mutableSetOf()) { it.id })
                allContinue = items
                updateCatalogue()
            }
        }
    }

    private fun updateCatalogue() {
        val settings = store.state.value
        val current = runtime.profileSession.profile(settings)
        mutable.update { it.copy(
            apps = if (current == null) emptyList() else HomePolicy.visibleApps(settings, allApps),
            continueItems = if (current == null || !settings.showContinue || !it.continueAccess) emptyList() else
                (continueLedger.itemsFor(current, allContinue, settings.removedContinue) +
                    runtime.watched.state.value.itemsFor(current, allContinue.mapTo(mutableSetOf()) { item -> item.packageName }))
                    .sortedByDescending { item -> item.engagedAt }.take(30),
            allApps = allApps,
        ) }
    }

    fun launchApp(app: AppEntry) {
        if (state.value.loading || !runtime.canLaunch(app.packageName)) return
        runCatching { runtime.launchApp(app.packageName) }.onFailure { message("This app could not be opened") }
    }

    fun openContinue(item: ContinueItem) {
        if (switchingProfile || !runtime.canLaunch(item.packageName) || state.value.continueItems.none { it.id == item.id }) return
        runCatching { if (item.intentUri.isEmpty()) runtime.launchApp(item.packageName) else runtime.openTitle(item) }.onFailure { message("This item is unavailable. Open its app instead.") }
    }

    fun openRowItem(row: HomeRow, item: HomeRowItem) {
        if (switchingProfile || !runtime.canLaunch(row.app) || state.value.rows.none { it.row == row && item in it.items }) return
        runCatching { runtime.openTitle(ContinueItem(0, row.app, item.title, null, item.intentUri)) }
            .onFailure { message("This title is unavailable. Open its app instead.") }
    }

    suspend fun homeChannels() = runtime.withAdultSession { rowSource.channels() }
    suspend fun addonCatalogues(address: String) = runtime.withAdultSession { rowSource.catalogues(address) }

    fun updateSettings(before: LauncherSettings, settings: LauncherSettings) {
        editSettings { current -> SettingsCodec.mergePresentation(current, before, settings) }
    }

    fun reorderApps(profileId: String, order: List<String>) {
        val generation = runtime.profileSession.state.value.generation
        if (switchingProfile || !runtime.profileSession.canEditAppOrder(store.state.value, profileId, generation)) return
        task {
            profileLock.withLock {
                store.update { current ->
                    check(!switchingProfile && runtime.profileSession.canEditAppOrder(current, profileId, generation)) {
                        "Choose this profile again"
                    }
                    HomePolicy.reorderApps(current, profileId, order, allApps)
                }
            }
        }
    }

    fun removeContinue(item: ContinueItem) {
        if (item.intentUri.isEmpty()) {
            // Watching it again may bring it back, so it is forgotten instead of hidden.
            val profile = runtime.profileSession.profile(store.state.value) ?: return
            if (adult()) task { runtime.watched.remove(profile.id, item) }
            return
        }
        editSettings { current -> current.copy(removedContinue = (current.removedContinue + HomePolicy.continueKey(item)).takeLastBounded(250)) }
    }

    fun chooseProfile(profile: Profile, pin: String, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (switchingProfile) {
                onComplete(Result.failure(IllegalStateException("A profile change is already in progress")))
                return@launch
            }
            switchingProfile = true
            runtime.updates.cancel()
            val job = currentCoroutineContext().job
            runtime.profileSelection = job
            val generation = runtime.profileSession.state.value.generation
            var cancellation: CancellationException? = null
            val result = try {
                val pending = privilegedJobs.toList()
                pending.forEach { it.cancel() }
                pending.joinAll()
                profileLock.withLock {
                    val settings = store.state.value
                    val target = settings.profiles.firstOrNull { it.id == profile.id }
                        ?: error("This profile no longer exists")
                    if (runtime.profileSession.profile(settings)?.id == target.id) return@withLock
                    val accepted = withContext(Dispatchers.Default) { profiles.verify(target, pin) }
                    check(accepted) { "PIN not accepted" }
                    currentCoroutineContext().ensureActive()
                    check(generation == runtime.profileSession.state.value.generation) { "Choose a profile again" }
                    store.save(settings.copy(activeProfileId = target.id))
                    check(runtime.profileSession.authorize(store.state.value, target, generation)) { "Choose a profile again" }
                }
                mutable.update { it.copy(profileError = null, profileErrorTarget = null) }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                cancellation = cancelled
                Result.failure(IllegalStateException("Profile change was cancelled. Try again."))
            } catch (error: Exception) {
                if (generation == runtime.profileSession.state.value.generation) mutable.update {
                    it.copy(profileError = error.message?.take(160) ?: "This profile could not be opened", profileErrorTarget = profile.id)
                }
                Result.failure(error)
            } finally {
                if (runtime.profileSelection === job) runtime.profileSelection = null
                switchingProfile = false
                runtime.reconcileProfileSession()
            }
            onComplete(result)
            cancellation?.let { throw it }
        }
    }

    fun cancelProfileSelection() {
        runtime.profileSession.cancelSelection()
        runtime.profileSelection?.cancel()
    }

    fun searchPlaces(query: String) {
        if (!adult()) return
        val generation = ++placeSearchGeneration
        placeSearch?.cancel()
        placeSearch = null
        val searchQuery = query.trim()
        if (searchQuery.length < 2) {
            mutable.update { it.copy(searchingPlaces = false, places = emptyList()) }
            return
        }
        placeSearch = task {
            mutable.update { it.copy(searchingPlaces = true, places = emptyList()) }
            try {
                val results = weather.search(searchQuery)
                if (generation == placeSearchGeneration) mutable.update { it.copy(places = results) }
            } finally {
                if (generation == placeSearchGeneration) mutable.update { it.copy(searchingPlaces = false) }
            }
        }
    }

    fun rotateWallpaper() { if (runtime.profileSession.profile(store.state.value) != null) wallpapers.next() }
    fun saveWallpaperSettings(before: WallpaperSettings, settings: WallpaperSettings,
        onComplete: (Result<Unit>) -> Unit) {
        val completed = AtomicBoolean()
        fun complete(result: Result<Unit>) {
            if (!completed.compareAndSet(false, true)) return
            result.onFailure { message(it.message?.take(160) ?: "Wallpaper settings could not be saved") }
            onComplete(result)
        }
        val job = viewModelScope.launch(Dispatchers.Main.immediate) {
            val owner = currentCoroutineContext().job
            privilegedJobs.add(owner)
            val result = try {
                check(adult() && !switchingProfile) { "Choose an adult profile first" }
                wallpapers.saveChanges(before, settings)
                Result.success(Unit)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Result.failure(error) }
            finally { privilegedJobs.remove(owner) }
            complete(result)
        }
        // A scope may be cancelled before the body runs, so completion also covers that boundary.
        job.invokeOnCompletion { failure ->
            if (failure != null) complete(Result.failure(IllegalStateException("Saving was interrupted. Check your photo selection.")))
        }
    }
    fun selectWallpaperFolder(uri: String) { privilegedTask { wallpapers.selectFolder(uri) } }
    fun addWallpaperPhotos(uris: List<String>) { privilegedTask { wallpapers.addSelectedPhotos(uris) } }
    fun configureHomeAssistant(url: String, token: String) { haTask {
        mutable.update { it.copy(haDiscoveryLoaded = false, haEntities = emptyList()) }
        homeAssistant.configure(url, token)
    } }
    suspend fun discoverDisplayPlayers() = runtime.withAdultSession { homeAssistant.discoverDisplayPlayers() }
    suspend fun saveDisplayPowerEntity(value: HaControlSpec?) = runtime.withAdultSession { homeAssistant.saveDisplayPowerEntity(value) }
    fun retryHomeAssistant() { haTask { homeAssistant.retry() } }
    fun pairHomeAssistant() { privilegedTask { runtime.bridge.beginPairing(); runtime.notifications.enableBackground(true) } }
    fun forgetIntegration() { privilegedTask {
        runtime.bridge.forgetPairing()
        runtime.notifications.enableBackground(false)
        runtime.notifications.dismissAll()
    } }
    fun setIntegrationEnabled(enabled: Boolean) { privilegedTask {
        runtime.bridge.setEnabled(enabled)
        runtime.notifications.enableBackground(enabled)
    } }
    fun setHomeTextEnabled(enabled: Boolean) { privilegedTask { runtime.bridge.setHomeTextEnabled(enabled) } }
    fun setNotificationsEnabled(enabled: Boolean) { privilegedTask { runtime.bridge.setNotificationsEnabled(enabled) } }
    fun setLauncherManagement(enabled: Boolean) { privilegedTask { runtime.bridge.setAllowManagement(enabled) } }
    fun clearProfileError() { mutable.update { it.copy(profileError = null, profileErrorTarget = null) } }
    fun discoverHomeEntities() { haTask {
        mutable.update { it.copy(haDiscoveryLoaded = false, haEntities = emptyList()) }
        val entities = homeAssistant.discover()
        mutable.update { it.copy(haEntities = entities, haDiscoveryLoaded = true) }
    } }
    fun setHomeControl(control: HaControlSpec, enabled: Boolean, onComplete: (Result<Unit>) -> Unit) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (!adult() || switchingProfile) {
                onComplete(Result.failure(IllegalStateException("Choose an adult profile first")))
                return@launch
            }
            if (state.value.haBusy) {
                onComplete(Result.failure(IllegalStateException("Wait for the current Home Assistant action to finish")))
                return@launch
            }
            val job = currentCoroutineContext().job
            privilegedJobs.add(job)
            val result = try {
                homeAssistant.setControlEnabled(control, enabled)
                mutable.update { it.copy(haConfiguration = homeAssistant.configuration.value) }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                onComplete(Result.failure(IllegalStateException("Saving was interrupted. Check your selected controls.")))
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                privilegedJobs.remove(job)
            }
            onComplete(result)
        }
    }
    fun setHomePower(control: HaControl, on: Boolean) { privilegedTask { homeAssistant.setPower(control.id, on) } }
    fun runHomeScene(control: HaControl) { privilegedTask { homeAssistant.runScene(control.id) } }
    fun canManage() = adult()

    fun checkUpdates() { if (adult()) runtime.updates.check() }
    fun downloadUpdate() { if (adult()) runtime.updates.download() }
    fun cancelUpdate() { runtime.updates.cancel() }
    fun requestHome() { mutable.update { it.copy(homeRequestVersion = it.homeRequestVersion + 1) } }
    fun setContinueAccess(granted: Boolean) {
        val changed = state.value.continueAccess != granted
        mutable.update { it.copy(continueAccess = granted) }
        if (changed) { refreshContinue(); refreshRows() }
    }
    fun canUninstall(app: AppEntry) = adult() && catalogue.canUninstall(app)
    fun dismissMessage() { mutable.update { it.copy(message = null) } }
    fun message(value: String) { mutable.update { it.copy(message = value) } }
    fun editProfile(profileId: String, change: (Profile) -> Profile) {
        editSettings { settings -> settings.copy(profiles = settings.profiles.map { if (it.id == profileId) change(it) else it }) }
    }
    fun learnRemoteButton(active: Boolean) { if (!active || adult()) runtime.remoteButtons.learn(active) }
    fun setRemoteButton(id: String, target: String?) { editSettings { settings ->
        settings.copy(remoteButtons = if (target == null) settings.remoteButtons - id else settings.remoteButtons + (id to target))
    } }
    suspend fun immichAlbums(): List<ImmichAlbum> = runtime.withAdultSession {
        val credentials = withContext(Dispatchers.IO) { runtime.immich.credentials() } ?: error("Connect Immich first")
        runtime.photoSources.albums(credentials)
    }
    /** The connection is stored only after the server has accepted it. */
    suspend fun connectImmich(address: String, key: String): Int = runtime.withAdultSession {
        val credentials = ImmichStore.parse(address, key)
        val albums = runtime.photoSources.albums(credentials)
        withContext(Dispatchers.IO) { runtime.immich.save(credentials) }
        albums.size
    }
    fun forgetImmich() { privilegedTask { withContext(Dispatchers.IO) { runtime.immich.clear() } } }
    fun saveProfilePhoto(profile: Profile, uri: String?) {
        editSettings { settings -> settings.copy(profiles = settings.profiles.map { if (it.id == profile.id) it.copy(avatar = uri) else it }) }
    }
    fun saveProfileWallpaper(profile: Profile, uri: String?) {
        editSettings { settings -> settings.copy(profiles = settings.profiles.map { if (it.id == profile.id) it.copy(wallpaperUri = uri) else it }) }
    }

    fun setProfileApp(profile: Profile, app: String, allowed: Boolean, onComplete: (Result<Unit>) -> Unit) {
        val job = privilegedTask {
            val result = try {
                profileLock.withLock {
                    store.update { current ->
                        check(adult() && !switchingProfile) { "Choose an adult profile first" }
                        current.withChildApp(profile.id, app, allowed)
                    }
                }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                message("App access change was interrupted. Check the saved switches.")
                onComplete(Result.failure(IllegalStateException("The app change was cancelled. Check its saved state.")))
                throw cancelled
            } catch (error: Exception) { Result.failure(error) }
            result.onFailure { message("App access could not be saved. Check the saved switches.") }
            onComplete(result)
        }
        if (job == null) onComplete(Result.failure(IllegalStateException("Choose an adult profile first")))
    }

    fun saveProfile(profile: Profile, pin: String, onComplete: (Result<Unit>) -> Unit) {
        profileEdit(onComplete) { settings ->
            val previous = settings.profiles.firstOrNull { it.id == profile.id }
            // A lock belongs to one role: an adult PIN never silently becomes a child's PIN.
            val keepPin = previous != null && previous.child == profile.child && pin != ProfileSecurity.REMOVE_PIN
            require(pin != ProfileSecurity.REMOVE_PIN || profile.child) { "An adult profile keeps its PIN" }
            val candidate = profile.copy(pinSalt = previous?.pinSalt.takeIf { keepPin }, pinHash = previous?.pinHash.takeIf { keepPin },
                guest = profile.child && profile.guest,
                continueApps = (previous ?: profile).continueApps, screensaver = (previous ?: profile).screensaver,
                rows = (previous ?: profile).rows, appProfiles = (previous ?: profile).appProfiles,
                allowedApps = previous?.allowedApps ?: profile.allowedApps,
                avatar = if (previous != null) previous.avatar else profile.avatar,
                wallpaperUri = if (previous != null) previous.wallpaperUri else profile.wallpaperUri,
                appOrder = previous?.appOrder ?: profile.appOrder)
            val protected = if (pin.isNotEmpty() && pin != ProfileSecurity.REMOVE_PIN) withContext(Dispatchers.Default) {
                ProfileSecurity.protect(candidate, pin)
            } else candidate
            val people = if (previous == null) settings.profiles + protected else settings.profiles.map { if (it.id == profile.id) protected else it }
            require(people.any { !it.child }) { "Keep at least one adult profile" }
            settings.copy(profiles = people)
        }
    }

    fun deleteProfile(profile: Profile, onComplete: (Result<Unit>) -> Unit) {
        profileEdit(onComplete) { it.withoutProfile(profile.id) }
    }

    private fun profileEdit(onComplete: (Result<Unit>) -> Unit, edit: suspend (LauncherSettings) -> LauncherSettings) {
        val job = privilegedTask {
            val owner = currentCoroutineContext().job
            val generation = runtime.profileSession.state.value.generation
            switchingProfile = true
            val result = try {
                privilegedJobs.toList().filterNot { it === owner }.forEach { it.cancelAndJoin() }
                profileLock.withLock {
                    check(adult()) { "Choose an adult profile first" }
                    val updated = edit(store.state.value)
                    currentCoroutineContext().ensureActive()
                    check(adult() && generation == runtime.profileSession.state.value.generation) { "Choose an adult profile first" }
                    store.save(updated)
                    check(runtime.profileSession.renewAfterEdit(store.state.value, generation)) { "Choose a profile again" }
                }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                onComplete(Result.failure(IllegalStateException("Saving was cancelled. Try again.")))
                throw cancelled
            }
            catch (error: Exception) { Result.failure(error) }
            finally {
                privilegedJobs.remove(owner)
                switchingProfile = false
                runtime.reconcileProfileSession()
            }
            onComplete(result)
        }
        if (job == null) onComplete(Result.failure(IllegalStateException("Choose an adult profile first")))
    }

    fun selectTheme(id: String) { editSettings { it.copy(appearance = ThemeCatalog.select(it.appearance, id)) } }
    fun removeTheme(id: String) { editSettings { it.copy(appearance = ThemeCatalog.remove(it.appearance, id)) } }
    fun importTheme(uri: Uri) { privilegedTask {
        val theme = themeDocuments.read(uri)
        profileLock.withLock {
            store.update { check(adult()) { "Choose an adult profile first" }; it.copy(appearance = ThemeCatalog.addImported(it.appearance, theme)) }
        }
        message("Theme imported")
    } }
    fun exportTheme(theme: ThemeDefinition, uri: Uri) { privilegedTask {
        themeDocuments.write(theme, uri)
        message("Theme saved")
    } }
    fun prepareBackup() { task { backups.prepareExport() } }
    fun saveBackup(uri: Uri?) { task { backups.write(uri) } }
    fun readBackup(uri: Uri) { task { backups.read(uri) } }
    fun discardBackup() { task { backups.discard() } }
    fun restoreBackup(pin: String?, complete: (Result<Unit>) -> Unit) { task {
        try { backups.restore(pin); complete(Result.success(Unit)) }
        catch (cancelled: CancellationException) { complete(Result.failure(IllegalStateException("Restore was interrupted. Check the current profiles."))); throw cancelled }
        catch (failure: Exception) { complete(Result.failure(failure)) }
    } }

    private fun editSettings(transform: (LauncherSettings) -> LauncherSettings) = privilegedTask {
        profileLock.withLock {
            store.update { current ->
                check(adult()) { "Choose an adult profile first" }
                transform(current)
            }
        }
    }

    private fun adult() = runtime.canManage()
    private fun task(start: CoroutineStart = CoroutineStart.DEFAULT, block: suspend () -> Unit): Job = viewModelScope.launch(start = start) {
        try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { message(error.message?.take(160) ?: "This action could not be completed") }
    }
    private fun privilegedTask(block: suspend () -> Unit): Job? {
        if (!adult() || switchingProfile) return null
        val job = task(start = CoroutineStart.LAZY) {
            check(adult() && !switchingProfile) { "Choose an adult profile first" }
            block()
        }
        privilegedJobs.add(job)
        job.invokeOnCompletion { privilegedJobs.remove(job) }
        job.start()
        return job
    }
    private fun haTask(block: suspend () -> Unit) {
        if (state.value.haBusy) return
        privilegedTask {
            mutable.update { it.copy(haBusy = true) }
            try { block() } finally { mutable.update { it.copy(haBusy = false) } }
        }
    }
    private fun Set<String>.takeLastBounded(limit: Int) = toList().takeLast(limit).toSet()

    override fun onCleared() {
        weather.close()
        super.onCleared()
    }
}
