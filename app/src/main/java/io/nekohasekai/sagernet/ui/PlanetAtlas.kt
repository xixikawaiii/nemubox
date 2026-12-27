package io.nekohasekai.sagernet.ui

import android.content.res.AssetManager
import android.graphics.*

internal object PlanetAtlas {
    @Volatile var cities: List<Place> = emptyList()
        private set
    @Volatile var countries: List<Place> = emptyList()
        private set
    @Volatile private var fallback: Bitmap? = null

    private fun read(assets: AssetManager, name: String): List<Place> =
        assets.open("globe/$name.dat").bufferedReader().useLines { lines ->
            lines.map { line ->
                val f = line.split('\t')
                Place(f[0], f[1], f[2], GeoPoint(f[3].toDouble(), f[4].toDouble()), f[5].toInt())
            }.filter { it.point.isValid() }.toList()
        }

    @Synchronized fun load(assets: AssetManager) {
        if (cities.isNotEmpty()) return
        countries = read(assets, "countries")
        cities = read(assets, "cities")
    }

    val regions by lazy { NodeRegions(countries, cities) }

    fun texture(assets: AssetManager, maxSide: Int): Bitmap {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            while (3600 / inSampleSize.coerceAtLeast(1) > maxSide.coerceAtLeast(256)) {
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            }
        }
        return assets.open("globe/night.jpg").use {
            requireNotNull(BitmapFactory.decodeStream(it, null, options))
        }
    }

    @Synchronized fun prepareFallback(assets: AssetManager) {
        if (fallback == null) fallback = texture(assets, 900)
    }

    // CPU fallback for devices without a working EGL context. Rebuild only as the camera moves.
    fun softwareDisc(camera: PlanetCamera): Bitmap? {
        val map = fallback ?: return null
        val side = 280
        val pixels = IntArray(side * side)
        for (row in 0 until side) for (col in 0 until side) {
            val u = (col + .5) * 2 / side - 1
            val v = 1 - (row + .5) * 2 / side
            val z2 = 1 - u * u - v * v
            if (z2 <= 0) continue
            val location = camera.unproject(u, v, kotlin.math.sqrt(z2)).angles()
            pixels[row * side + col] = map.getPixel(
                ((location.lon + 180) * map.width / 360).toInt().coerceIn(0, map.width - 1),
                ((90 - location.lat) * map.height / 180).toInt().coerceIn(0, map.height - 1)
            )
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }
}
