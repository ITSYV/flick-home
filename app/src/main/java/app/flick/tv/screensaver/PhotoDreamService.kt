package app.flick.tv.screensaver

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.flick.tv.FlickApplication
import app.flick.tv.R
import app.flick.tv.wallpaper.BuiltInWallpapers
import coil.ImageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*
import okhttp3.OkHttpClient

/** Shows the photos of the profile that is active when the TV goes idle. */
class PhotoDreamService : DreamService() {
    private var scope: CoroutineScope? = null
    private var loader: ImageLoader? = null
    private lateinit var frames: List<ImageView>
    private lateinit var clock: LinearLayout
    private lateinit var time: TextView
    private lateinit var date: TextView
    private var front = 0

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        frames = List(2) { ImageView(this).apply { alpha = 0f; scaleType = ImageView.ScaleType.CENTER_CROP } }
        frames.forEach { root.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        val font = resources.getFont(R.font.google_sans_flex_tv)
        fun label(size: Float) = TextView(this).apply {
            textSize = size; setTextColor(Color.WHITE); typeface = font; includeFontPadding = false
            setShadowLayer(12f, 0f, 1f, 0xB0000000.toInt())
        }
        time = label(52f)
        date = label(18f)
        clock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(time); addView(date) }
        val margin = (48 * resources.displayMetrics.density).toInt()
        root.addView(clock, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
            .apply { setMargins(margin, margin, margin, margin) })
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        val runtime = (application as FlickApplication).runtime
        val choice = ScreensaverPolicy.choice(runtime.unlockedProfile())
        val clock24 = runtime.store.state.value.clock24
        // Photos stay out of the disk cache, so a private album leaves nothing behind on the box.
        loader = ImageLoader.Builder(this).okHttpClient(OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build())
            .diskCache(null).build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { active ->
            active.launch { tick(clock24) }
            active.launch { slideshow(choice, runtime) }
        }
    }

    override fun onDreamingStopped() {
        scope?.cancel(); scope = null
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        scope?.cancel(); scope = null
        loader?.shutdown(); loader = null
        super.onDetachedFromWindow()
    }

    private suspend fun tick(clock24: Boolean) {
        val locale = resources.configuration.locales[0] ?: Locale.getDefault()
        val hours = DateTimeFormatter.ofPattern(if (clock24) "HH:mm" else "h:mm a", locale)
        val days = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
        while (true) {
            val now = LocalDateTime.now()
            time.text = now.format(hours)
            date.text = now.format(days)
            // A few pixels every minute protects OLED panels.
            val step = 4 * resources.displayMetrics.density
            clock.translationX = (now.minute % 5) * step
            clock.translationY = -(now.minute % 7) * step
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }

    private suspend fun slideshow(choice: ScreensaverChoice, runtime: app.flick.tv.FlickRuntime) {
        val artwork = BuiltInWallpapers.items.map { ScreensaverPhoto(it.uri) }
        while (true) {
            val photos = try { load(choice, runtime) } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { emptyList() }
            var shown = 0
            var failures = 0
            for (photo in runtime.photoDeck.order("${choice.source}:${choice.albumId}", photos)) {
                if (show(photo)) { runtime.photoDeck.shown(photo); shown++; failures = 0; delay(SLIDE_MILLIS) }
                else if (++failures >= 5) break
            }
            // Offline or empty: show artwork for a while, then try the chosen source again.
            if (shown == 0) for (photo in artwork.shuffled()) { if (show(photo)) delay(SLIDE_MILLIS) else delay(1_000) }
        }
    }

    private suspend fun load(choice: ScreensaverChoice, runtime: app.flick.tv.FlickRuntime): List<ScreensaverPhoto> = when (choice.source) {
        ScreensaverSource.Scenery -> emptyList()
        ScreensaverSource.Bing -> runtime.photoSources.bing()
        ScreensaverSource.Nasa -> runtime.photoSources.nasa()
        ScreensaverSource.Immich -> {
            val credentials = withContext(Dispatchers.IO) { runtime.immich.credentials() }
            val album = choice.albumId
            if (credentials == null || album == null) emptyList() else runtime.photoSources.immich(credentials, album)
        }
    }

    private suspend fun show(photo: ScreensaverPhoto): Boolean {
        val images = loader ?: return false
        val metrics = resources.displayMetrics
        val request = ImageRequest.Builder(this).data(photo.url).size(metrics.widthPixels, metrics.heightPixels)
            .memoryCachePolicy(CachePolicy.DISABLED).apply { photo.headers.forEach { (name, value) -> addHeader(name, value) } }.build()
        val drawable = (images.execute(request) as? SuccessResult)?.drawable ?: return false
        present(drawable)
        return true
    }

    private fun present(drawable: Drawable) {
        val previous = frames[front]
        front = 1 - front
        val next = frames[front]
        // Portrait photos keep their full height; cropping them to a TV would cut off faces.
        next.scaleType = if (drawable.intrinsicHeight > drawable.intrinsicWidth) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        next.setImageDrawable(drawable)
        next.animate().alpha(1f).setDuration(FADE_MILLIS).start()
        previous.animate().alpha(0f).setDuration(FADE_MILLIS).withEndAction { previous.setImageDrawable(null) }.start()
    }

    private companion object { const val SLIDE_MILLIS = 20_000L; const val FADE_MILLIS = 1_200L }
}
