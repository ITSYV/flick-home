package app.flick.tv.home

import androidx.compose.runtime.Composable
import app.flick.tv.profiles.Profile
import app.flick.tv.profiles.ProfileSession
import app.flick.tv.weather.WeatherLocationPanel
import app.flick.tv.wallpaper.WallpaperSettingsPanel
import app.flick.tv.profiles.ProfileManagementPanel
import app.flick.tv.profiles.ProfileStartupPanel
import app.flick.tv.homeassistant.HomeDisplayPowerPicker
import app.flick.tv.ui.components.TvPanel
import androidx.tv.material3.Text
import app.flick.tv.profiles.ProfileEditor
import app.flick.tv.homeassistant.HomeAssistantSetupPanel
import app.flick.tv.homeassistant.HomeEntityPicker
import app.flick.tv.homeassistant.HomeAssistantControlsPanel
import app.flick.tv.integration.IntegrationPanel
import app.flick.tv.updates.UpdatePanel
import app.flick.tv.hometext.HomeTextPanel

@Composable
internal fun HomePanels(panel: HomePanel?, state: HomeState, actions: HomeActions,
    onClose: () -> Unit, onPanel: (HomePanel) -> Unit) {
    when (panel) {
        HomePanel.Theme -> app.flick.tv.themes.ThemePanel(state.settings.appearance, actions.selectTheme,
            actions.importTheme, actions.exportTheme, actions.removeTheme, onBack = { onPanel(HomePanel.Settings) })
        HomePanel.Backup -> app.flick.tv.backup.BackupPanel(state.backup, actions.prepareBackup, actions.saveBackup,
            actions.chooseBackup, actions.restoreBackup, actions.discardBackup, onBack = { onPanel(HomePanel.Settings) })
        HomePanel.ManageProfiles -> ProfileManagementPanel(state.settings.profiles, state.settings.activeProfileId,
            onEdit = { onPanel(HomePanel.EditProfile(it)) },
            onAdd = { onPanel(HomePanel.EditProfile(Profile(java.util.UUID.randomUUID().toString(), ""))) },
            onBack = { onPanel(HomePanel.Settings) }, startup = ProfileSession.startup(state.settings),
            onStartup = { onPanel(HomePanel.ProfileStartup) })
        HomePanel.ProfileStartup -> ProfileStartupPanel(ProfileSession.startup(state.settings),
            onStartupChange = { actions.updateSettings(state.settings, state.settings.copy(profileStartup = it)) },
            standbySource = state.haConfiguration.displayPowerEntity?.name, homeAssistantConfigured = state.haConfiguration.configured,
            onStandby = { onPanel(HomePanel.TvStandby) }, onBack = { onPanel(HomePanel.ManageProfiles) })
        HomePanel.TvStandby -> if (state.haConfiguration.configured) HomeDisplayPowerPicker(
            state.haConfiguration.displayPowerEntity, actions.discoverDisplayPlayers, actions.saveDisplayPowerEntity,
            onBack = { onPanel(HomePanel.ProfileStartup) })
        else TvPanel("TV standby detection", onBack = { onPanel(HomePanel.ProfileStartup) }) {
            Text("Connect Home Assistant before changing the optional TV source. Android screen-off detection still works.")
        }
        is HomePanel.EditProfile -> ProfileEditor(panel.profile, state.settings.profiles, state.apps, ProfileSession.startup(state.settings),
            actions.saveProfile, actions.deleteProfile, actions.setProfileApp, actions.chooseProfilePhoto, actions.removeProfilePhoto,
            actions.chooseProfileWallpaper, actions.removeProfileWallpaper,
            actions.setProfileWallpaper,
            onContinue = { onPanel(HomePanel.ProfileContinue(it.id)) },
            onAppProfiles = { onPanel(HomePanel.ProfileAppProfiles(it.id)) },
            onRows = { onPanel(HomePanel.ProfileRows(it.id)) },
            onAvatar = { edited, uri -> actions.editProfile(edited.id) { it.copy(avatar = uri) } }, onScreensaver = { onPanel(HomePanel.ProfileScreensaver(it.id)) },
            onBack = { onPanel(HomePanel.ManageProfiles) })
        is HomePanel.ProfileContinue -> state.settings.profiles.find { it.id == panel.profileId }?.let { profile ->
            app.flick.tv.profiles.ProfileContinuePanel(profile, state.allApps, state.continueAccess && state.settings.showContinue,
                onChange = { app, mode -> actions.editProfile(profile.id) {
                    it.copy(continueApps = it.continueApps.orEmpty() + (app to mode))
                } }, onBack = { onPanel(HomePanel.EditProfile(profile)) })
        }
        is HomePanel.ProfileAppProfiles -> state.settings.profiles.find { it.id == panel.profileId }?.let { profile ->
            app.flick.tv.profiles.ProfileAppProfilesPanel(profile, state.allApps, state.appProfileNames, state.remoteButtons.enabled,
                onChange = { app, name -> actions.editProfile(profile.id) {
                    it.copy(appProfiles = if (name == null) it.appProfiles - app else it.appProfiles + (app to name))
                } }, onOpen = actions.launchApp, onBack = { onPanel(HomePanel.EditProfile(profile)) })
        }
        is HomePanel.ProfileRows -> state.settings.profiles.find { it.id == panel.profileId }?.let { profile ->
            app.flick.tv.profiles.ProfileRowsPanel(profile, state.allApps, actions.loadChannels, actions.loadCatalogues,
                onChange = { rows -> actions.editProfile(profile.id) { it.copy(rows = rows) } },
                onBack = { onPanel(HomePanel.EditProfile(profile)) })
        }
        is HomePanel.ProfileScreensaver -> state.settings.profiles.find { it.id == panel.profileId }?.let { profile ->
            app.flick.tv.screensaver.ProfileScreensaverPanel(profile, state.immichUrl.isNotEmpty(), actions.loadImmichAlbums,
                onChange = { choice -> actions.editProfile(profile.id) { it.copy(screensaver = choice) } },
                onBack = { onPanel(HomePanel.EditProfile(profile)) })
        }
        HomePanel.Immich -> app.flick.tv.screensaver.ImmichPanel(state.immichUrl, actions.connectImmich, actions.forgetImmich,
            onBack = { onPanel(HomePanel.Settings) })
        HomePanel.RemoteButtons -> app.flick.tv.remote.RemoteButtonsPanel(state.remoteButtons, state.settings.remoteButtons, state.allApps,
            actions.learnRemoteButton, actions.setRemoteButton, actions.openAccessibilitySettings,
            onBack = { actions.learnRemoteButton(false); onPanel(HomePanel.Settings) })
        HomePanel.HomeAssistantControls -> HomeAssistantControlsPanel(state.homeControls, state.haConnectionState,
            actions.setHomePower, actions.runHomeScene, actions.openHomeCamera, actions.retryHomeAssistant,
            onChooseControls = { actions.discoverHomeEntities(); onPanel(HomePanel.HomeEntities(fromControls = true)) },
            onBack = onClose)
        HomePanel.Weather -> WeatherLocationPanel(state.settings.weatherLocation, state.places, state.searchingPlaces,
            actions.searchPlaces, { actions.updateSettings(state.settings, state.settings.copy(weatherLocation = it)) }, onBack = { onPanel(HomePanel.Settings) })
        HomePanel.Wallpaper -> WallpaperSettingsPanel(state.wallpaperSettings,
            { requested, complete -> actions.saveWallpaperSettings(state.wallpaperSettings, requested, complete) }, actions.rotateWallpaper,
            actions.chooseWallpaperFolder, actions.chooseWallpaperPhotos, onBack = { onPanel(HomePanel.Settings) })
        HomePanel.HomeAssistantSetup -> HomeAssistantSetupPanel(state.haConfiguration, state.haConnectionState, state.haBusy, actions.configureHomeAssistant, actions.retryHomeAssistant, onBack = { onPanel(HomePanel.Settings) },
            onChooseControls = { actions.discoverHomeEntities(); onPanel(HomePanel.HomeEntities()) },
            onIntegration = { onPanel(HomePanel.Integration) }, onHomeText = { onPanel(HomePanel.HomeText) },
            connectionDetail = when {
                !state.bridge.paired -> "Not paired"
                !state.bridge.enabled -> "Paused. Pairing is saved."
                else -> state.bridge.connection.label
            })
        HomePanel.HomeText -> HomeTextPanel(state, actions,
            onIntegration = { onPanel(HomePanel.Integration) }, onBack = { onPanel(HomePanel.HomeAssistantSetup) })
        HomePanel.Integration -> IntegrationPanel(state, actions, onBack = { onPanel(HomePanel.HomeAssistantSetup) })
        HomePanel.Updates -> UpdatePanel(state.update, actions.checkUpdates, actions.downloadUpdate,
            actions.installUpdate, actions.cancelUpdate, onClose = { actions.cancelUpdate(); onPanel(HomePanel.Settings) })
        is HomePanel.HomeEntities -> HomeEntityPicker(state.haEntities, state.haConfiguration.controls, state.haBusy,
            state.haDiscoveryLoaded, actions.setHomeControl, actions.discoverHomeEntities, actions.showMessage,
            onBack = { onPanel(if (panel.fromControls) HomePanel.HomeAssistantControls else HomePanel.HomeAssistantSetup) })
        else -> Unit
    }
}
