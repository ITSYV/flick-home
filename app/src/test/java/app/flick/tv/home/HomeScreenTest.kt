package app.flick.tv.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.flick.tv.apps.AppEntry
import app.flick.tv.apps.ContinueItem
import app.flick.tv.profiles.Profile
import app.flick.tv.profiles.ProfileSessionState
import app.flick.tv.settings.LauncherSettings
import app.flick.tv.ui.theme.FlickTheme
import app.flick.tv.wallpaper.BuiltInWallpapers
import app.flick.tv.weather.WeatherLocation
import app.flick.tv.weather.WeatherReading
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real home screen, driven by remote keys at the size of a 1080p TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<Pair<String, List<Any?>>>()

    /** Records every action by name, so a test cannot depend on Android services. */
    private val actions: HomeActions = run {
        val names = HomeActions::class.java.declaredFields.map { it.name }
        val constructor = HomeActions::class.java.declaredConstructors.maxBy { it.parameterCount }.let { found ->
            HomeActions::class.java.declaredConstructors.first { c -> c.parameterTypes.all { it.name.startsWith("kotlin.jvm.functions") } }.also { check(found.parameterCount > 0) }
        }
        val fakes = constructor.parameterTypes.mapIndexed { index, type ->
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
                when (method.name) {
                    "invoke" -> { calls += names[index] to args.orEmpty().toList(); Unit }
                    "hashCode" -> index
                    "equals" -> false
                    else -> names[index]
                }
            }
        }
        constructor.newInstance(*fakes.toTypedArray()) as HomeActions
    }

    private fun art(name: String, from: Int, to: Int, w: Int = 320, h: Int = 180) = BitmapDrawable(RuntimeEnvironment.getApplication().resources,
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), from, to, Shader.TileMode.CLAMP) })
            canvas.drawText(name, w / 2f, h / 2f + h / 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = h / 5f; textAlign = Paint.Align.CENTER; isFakeBoldText = true })
        })
    private fun app(id: String, name: String, a: Long, b: Long) = AppEntry("demo.$id", name, art(name, a.toInt(), b.toInt()), artworkIsBanner = true,
        icon = art(name.take(1), a.toInt(), b.toInt(), 96, 96))
    private val apps by lazy { listOf(app("cinema", "Cinema", 0xff5b4bd6, 0xff2b2170), app("tekenfilm", "Tekenfilm", 0xfff2994a, 0xffd1495b),
        app("muziek", "Muziek", 0xff2d9c7f, 0xff14533f), app("foto", "Foto's", 0xff2f80ed, 0xff173b73), app("sport", "Sport", 0xff556270, 0xff20262e)) }
    private val shows by lazy { listOf(
        ContinueItem(1, "demo.tekenfilm", "De Maankonijnen", null, "", .35f, 420_000, 1_200_000, 5, "1", "4"),
        ContinueItem(2, "demo.cinema", "Onder het ijs", null, "", .7f, 3_800_000, 5_400_000, 4),
        ContinueItem(3, "demo.tekenfilm", "Robotje Roest", null, "", .1f, 60_000, 660_000, 3, "2", "1")) }
    private val adult = Profile("adult", "Ouder", pinSalt = "a".repeat(32), pinHash = "b".repeat(64))
    private val kids = Profile("kids", "Kids", child = true, allowedApps = listOf("demo.tekenfilm", "demo.foto"))
    private fun state(active: Profile = adult) = HomeState(
        settings = LauncherSettings(profiles = listOf(adult, kids, Profile("guest", "Gast", child = true, guest = true)), activeProfileId = active.id,
            favorites = apps.map { it.packageName }, weatherLocation = WeatherLocation(50.85, 4.35, "Brussel")),
        profileSession = ProfileSessionState(active.id), apps = if (active.child) apps.filter { it.packageName in active.allowedApps } else apps,
        allApps = apps, continueItems = if (active.child) shows.filter { it.packageName in active.allowedApps } else shows,
        wallpaperUri = BuiltInWallpapers.items[7].uri, loading = false, continueAccess = true, weather = WeatherReading(6, 2))
    private var shown by mutableStateOf(HomeState())
    private fun start(value: HomeState) {
        shown = value
        rule.setContent { FlickTheme(largeText = false, appearance = shown.settings.appearance) { FlickScreen(shown, actions) } }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
    }
    private fun press(key: Key) { rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }; rule.mainClock.advanceTimeBy(600); rule.waitForIdle() }
    private fun save(name: String) {
        val folder = System.getenv("FLICK_SCREENSHOTS") ?: return
        Thread.sleep(700); rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
        val image = rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
        File(folder).mkdirs(); File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun firstAppHasFocusAndOpensWithOnePress() {
        start(state()); save("home")
        press(Key.DirectionCenter)
        assertEquals("demo.cinema", (calls.last { it.first == "launchApp" }.second[0] as AppEntry).packageName)
    }
    @Test fun appsSitAboveContinueWatching() {
        start(state())
        val app = rule.onNodeWithContentDescription("Cinema").fetchSemanticsNode().boundsInRoot
        val row = rule.onNodeWithText("Continue watching").fetchSemanticsNode().boundsInRoot
        assertTrue(app.bottom < row.top)
        press(Key.DirectionDown); save("continue")
        press(Key.DirectionCenter)
        assertEquals("De Maankonijnen", (calls.last { it.first == "openContinue" }.second[0] as ContinueItem).title)
    }
    @Test fun childSeesOnlyItsRowsAndNoSettings() {
        start(state(kids)); save("kids")
        rule.onNodeWithText("De Maankonijnen").assertDoesNotExist() // the title belongs to the card's description
        rule.onNodeWithContentDescription("Cinema").assertDoesNotExist()
        rule.onNodeWithContentDescription("Settings").assertDoesNotExist()
        press(Key.DirectionCenter)
        assertEquals("demo.tekenfilm", (calls.last { it.first == "launchApp" }.second[0] as AppEntry).packageName)
    }
    @Test fun profileButtonOpensTheChooserAndAnAdultStillNeedsAPin() {
        start(state(kids))
        shown = shown.copy(profileRequestVersion = 1); rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Who’s watching?").assertExists(); save("profiles")
        assertTrue(calls.any { it.first == "profileRequestHandled" })
        rule.onNodeWithContentDescription("Ouder").performClick(); rule.mainClock.advanceTimeBy(1_000)
        assertTrue(calls.none { it.first == "chooseProfile" }); save("pin")
    }
    @Test fun settingsPanelsOpen() {
        start(state().let { it.copy(remoteButtons = app.flick.tv.remote.RemoteButtonState(enabled = true),
            settings = it.settings.copy(remoteButtons = mapOf("k:192" to "profiles", "k:193" to "demo.cinema"))) })
        rule.onNodeWithContentDescription("Settings").performClick(); rule.mainClock.advanceTimeBy(1_000); save("settings")
        rule.onNodeWithText("Updates").assertExists()
        rule.onNodeWithText("Remote buttons").performClick(); rule.mainClock.advanceTimeBy(1_000); save("remote")
        rule.onNodeWithText("Choose profile").assertExists()
    }
}
