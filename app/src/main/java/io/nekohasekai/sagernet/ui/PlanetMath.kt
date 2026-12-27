package io.nekohasekai.sagernet.ui

import kotlin.math.*

internal data class GeoPoint(val lat: Double, val lon: Double) {
    val unit: Vec3 by lazy {
        val a = Math.toRadians(lat)
        val b = Math.toRadians(lon)
        Vec3(cos(a) * sin(b), sin(a), cos(a) * cos(b))
    }
    fun isValid() = lat in -90.0..90.0 && lon in -180.0..180.0
}

internal data class Vec3(val x: Double, val y: Double, val z: Double) {
    fun dot(b: Vec3) = x * b.x + y * b.y + z * b.z
    operator fun plus(b: Vec3) = Vec3(x + b.x, y + b.y, z + b.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun normalized() = this * (1.0 / sqrt(dot(this)).coerceAtLeast(1e-12))
    fun angles() = GeoPoint(Math.toDegrees(asin(y.coerceIn(-1.0, 1.0))), Math.toDegrees(atan2(x, z)))
}

internal class PlanetCamera(center: GeoPoint) {
    private val east = GeoPoint(0.0, center.lon + 90.0).unit
    private val north = GeoPoint(center.lat + 90.0, center.lon).unit
    private val forward = center.unit
    fun unproject(x: Double, y: Double, z: Double) = east * x + north * y + forward * z
    fun project(v: Vec3) = Vec3(east.dot(v), north.dot(v), forward.dot(v))
}

/** Shortest great-circle arc, including date-line crossings and antipodes. */
internal class FlightArc(val origin: GeoPoint, val exit: GeoPoint) {
    private val a = origin.unit
    private val b = exit.unit
    private val cosine = a.dot(b).coerceIn(-1.0, 1.0)
    private val angle = acos(cosine)
    val distanceKm = 6371.0 * angle
    private val tangent = if (abs(cosine) > 1.0 - 1e-12) GeoPoint(0.0, origin.lon + 90.0).unit
        else (b + a * -cosine).normalized()
    fun surface(t: Double): Vec3 = when {
        t <= 0.0 -> a
        t >= 1.0 -> b
        else -> a * cos(angle * t) + tangent * sin(angle * t)
    }
    fun route(t: Double) = surface(t) * (1.0 + .18 * sin(PI * t))
    fun midPoint() = surface(.5).angles()
}

internal fun boundedPlanetZoom(value: Float) = if (value.isFinite()) value.coerceIn(.82f, 1.32f) else 1f
