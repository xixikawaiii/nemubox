package io.nekohasekai.sagernet.ui

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.util.AttributeSet
import android.view.View
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.utils.Theme
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

internal object PageWallpapers {
    private fun file(context: Context, page: GlassPage) =
        File(context.noBackupFilesDir, "wallpaper-" + page.key)

    fun exists(context: Context, page: GlassPage) = file(context, page).isFile

    fun reset(context: Context, page: GlassPage): Boolean {
        val target = file(context, page)
        return !target.exists() || target.delete()
    }

    // Store the original stream privately. A decode or storage error leaves the old file intact.
    suspend fun install(context: Context, page: GlassPage, uri: Uri) =
        storeOriginal(context, file(context, page), uri)

    suspend fun storeOriginal(context: Context, target: File, uri: Uri) = withContext(Dispatchers.IO) {
        val pending = File.createTempFile("pending-", ".photo", context.noBackupFilesDir)
        try {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
            stream.use { source ->
                pending.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        ensureActive()
                        val n = source.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                    }
                    output.fd.sync()
                }
            }
            val probe = decode(pending, 256, 384) ?: throw IOException()
            probe.recycle()
            ensureActive()
            android.system.Os.rename(pending.absolutePath, target.absolutePath)
        } finally {
            pending.delete()
        }
    }

    fun load(context: Context, page: GlassPage, width: Int, height: Int): Bitmap? {
        return preview(file(context, page), width, height)
    }

    fun preview(f: File, width: Int, height: Int): Bitmap? {
        if (!f.isFile) return null
        return try { decode(f, width, height) } catch (_: IOException) { null }
        catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
    }

    /** Only the view is sampled. Center-crop enormous panoramas before allocating a bitmap. */
    @Suppress("DEPRECATION")
    private fun decode(f: File, w: Int, h: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { decoder, info, _ ->
                val crop = wallpaperCrop(info.size.width, info.size.height, w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(crop.width, crop.height)
                decoder.setCrop(Rect(crop.left, crop.top, crop.right, crop.bottom))
            }
        }
        val orientation = runCatching {
            android.media.ExifInterface(f.path).getAttributeInt("Orientation", 1)
        }.getOrDefault(1)
        val tw = if (orientation in 5..8) h else w
        val th = if (orientation in 5..8) w else h
        val region = BitmapRegionDecoder.newInstance(f.path, false) ?: return null
        val image = try {
            val scale = min(region.width.toDouble() / tw, region.height.toDouble() / th)
            val x = ((region.width - tw * scale) / 2).toInt().coerceAtLeast(0)
            val y = ((region.height - th * scale) / 2).toInt().coerceAtLeast(0)
            val opts = BitmapFactory.Options()
            while (opts.inSampleSize.coerceAtLeast(1) * 2 <= scale) {
                opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
            }
            region.decodeRegion(Rect(x, y, region.width - x, region.height - y), opts)
        } finally { region.recycle() } ?: return null
        if (orientation !in 2..8) return image
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
        }
        return Bitmap.createBitmap(image, 0, 0, image.width, image.height, matrix, true)
    }
}

/** Home and wallpaper previews use the same crop and page palette. */
class PageBackdrop @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val dark = Theme.isBlackTheme(context) || Theme.usingNightMode(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destination = Rect()
    private var page = GlassPage.NODES
    private var owner: LifecycleOwner? = null
    private var loading: Job? = null
    private var image: Bitmap? = null
    private var colors = emptyList<Shader>()
    private val contours = android.graphics.Path()
    private val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * .8f
        color = if (dark) 0x1579F8D0 else 0x58FFFFFF
    }
    internal var frost: Bitmap? = null
        private set
    internal var onSampleChanged: (() -> Unit)? = null
    internal var onLoadFailed: (() -> Unit)? = null

    internal fun show(next: GlassPage, scope: LifecycleOwner) {
        owner = scope
        page = next
        reload()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        destination.set(0, 0, w, h)
        reload()
    }
    private fun reload() {
        loading?.cancel()
        image = null
        if (width == 0 || height == 0) return
        val w = width
        val h = height
        val index = page.ordinal
        val hues = if (dark) intArrayOf(0xFF194E49.toInt(), 0xFF253850.toInt(), 0xFF1C4242.toInt(), 0xFF3A3648.toInt())
            else intArrayOf(0xFFB6EADB.toInt(), 0xFFCEE4F6.toInt(), 0xFFD1EFE9.toInt(), 0xFFFAE0CD.toInt())
        colors = if (page == GlassPage.GLOBE) listOf(
            LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF020408.toInt(), 0xFF080B11.toInt(), Shader.TileMode.CLAMP),
            RadialGradient(w * .4f, h * .44f, h * .49f, 0xFF122036.toInt(), Color.TRANSPARENT, Shader.TileMode.CLAMP),
            RadialGradient(w * .88f, h * .68f, h * .43f, 0x302A2520, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        ) else listOf(
            LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
                if (dark) 0xFF132129.toInt() else 0xFFEFF7F5.toInt(),
                if (dark) 0xFF171B27.toInt() else 0xFFF3F6F6.toInt(), Shader.TileMode.CLAMP),
            RadialGradient(w * .04f, h * .12f, h * .55f, hues[index], Color.TRANSPARENT, Shader.TileMode.CLAMP),
            RadialGradient(w * .93f, h * .48f, h * .58f, hues[(index + 3) % 4], Color.TRANSPARENT, Shader.TileMode.CLAMP),
            RadialGradient(w * .21f, h * 1.02f, h * .52f, hues[(index + 2) % 4], Color.TRANSPARENT, Shader.TileMode.CLAMP)
        )
        // A quiet topographic motif on the default background. Never draw over personal images.
        contours.rewind()
        if (page != GlassPage.GLOBE) {
            val baseline = .57f + .055f * index
            for (i in 0 until 11) {
                val shift = i * .012f
                contours.moveTo(-.15f * w, (baseline + shift) * h)
                contours.cubicTo(.29f * w, (.12f + shift * 2) * h,
                    .58f * w, (1.05f - shift * .6f) * h, 1.14f * w, (.54f + shift) * h)
            }
        }
        sample()
        val wanted = page
        val scope = owner ?: return
        val app = context.applicationContext
        loading = scope.lifecycleScope.launch {
            if (!withContext(Dispatchers.IO) { PageWallpapers.exists(app, wanted) }) return@launch
            image = withContext(Dispatchers.IO) {
                PageWallpapers.load(app, wanted, w, h)
            }
            if (image == null) onLoadFailed?.invoke()
            sample()
        }
    }
    private fun sample() {
        if (onSampleChanged != null) {
            val low = Bitmap.createBitmap(max(1, width / 18), max(1, height / 18), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(low)
            canvas.scale(low.width.toFloat() / width, low.height.toFloat() / height)
            render(canvas)
            frost = low
            onSampleChanged?.invoke()
        }
        invalidate()
    }
    override fun onDraw(canvas: Canvas) = render(canvas)
    private fun render(canvas: Canvas) {
        if (image != null) {
            canvas.drawBitmap(requireNotNull(image), null, destination, paint)
            return
        }
        colors.forEach {
            paint.shader = it
            canvas.drawRect(destination, paint)
        }
        paint.shader = null
        if (!contours.isEmpty) canvas.drawPath(contours, contourPaint)
    }
    override fun onDetachedFromWindow() {
        loading?.cancel()
        super.onDetachedFromWindow()
    }
}
