package com.jjas.tools.wear.places

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONObject

/** Saved places (SharedPreferences as JSON). */
object PlacesRepo {
    private lateinit var prefs: SharedPreferences

    var places by mutableStateOf(defaultPlaces())
        private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("places", Context.MODE_PRIVATE)
        prefs.getString("places", null)?.let { s ->
            runCatching {
                val a = JSONArray(s)
                val loaded = List(a.length()) { i ->
                    a.getJSONObject(i).let {
                        Place(it.getString("id"), it.getString("name"), it.optDouble("lat"),
                            it.optDouble("lon"), it.optBoolean("saved"), it.optLong("savedTs"))
                    }
                }
                if (loaded.isNotEmpty()) places = loaded
            }
        }
    }

    fun saveHere(idx: Int, loc: Location) {
        places = places.mapIndexed { i, p ->
            if (i == idx) p.copy(lat = loc.latitude, lon = loc.longitude, saved = true,
                savedTs = System.currentTimeMillis()) else p
        }
        val a = JSONArray()
        places.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("lat", it.lat)
                .put("lon", it.lon).put("saved", it.saved).put("savedTs", it.savedTs))
        }
        prefs.edit().putString("places", a.toString()).apply()
    }
}

/**
 * Live location while the screen is shown (fused: uses the phone's GPS when it's
 * nearby, the watch's own GPS otherwise). Null until the first fix.
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberLocation(enabled: Boolean, precise: Boolean = true): Location? {
    val ctx = LocalContext.current
    var loc by remember { mutableStateOf<Location?>(null) }
    // Resume/Pause: GPS stops when the screen turns off (rule S2), not only on leaving.
    LifecycleResumeEffect(enabled, precise) {
        if (!enabled) return@LifecycleResumeEffect onPauseOrDispose {}
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val cb = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) {
                r.lastLocation?.let { loc = it }
            }
        }
        client.lastLocation.addOnSuccessListener { last -> if (loc == null && last != null) loc = last }
        // The arrow needs precise, quick fixes; the list only shows rounded distances.
        val req = if (precise) LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000)
            .setMinUpdateDistanceMeters(2f).build()
        else LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10_000)
            .setMinUpdateDistanceMeters(10f).build()
        client.requestLocationUpdates(req, cb, Looper.getMainLooper())
        onPauseOrDispose { client.removeLocationUpdates(cb) }
    }
    return loc
}

/**
 * Compass heading in degrees (0 = north, toward where the watch's 12 o'clock points),
 * corrected to true north when the location is known. -1 if there's no compass.
 */
@Composable
fun rememberHeading(loc: Location?, enabled: Boolean = true): Float {
    val ctx = LocalContext.current
    var heading by remember { mutableFloatStateOf(-1f) }
    val declination = remember(loc?.latitude?.toInt(), loc?.longitude?.toInt()) {
        loc?.let {
            GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(),
                System.currentTimeMillis()).declination
        } ?: 0f
    }
    LifecycleResumeEffect(declination, enabled) {
        if (!enabled) return@LifecycleResumeEffect onPauseOrDispose {}
        val sm = ctx.getSystemService(SensorManager::class.java)
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val rot = FloatArray(9)
        val orient = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, orient)
                val deg = (Math.toDegrees(orient[0].toDouble()).toFloat() + declination + 360f) % 360f
                // Smoothing (avoids a jittery arrow), going the short way around 0/360.
                heading = if (heading < 0) deg else (heading + angleDelta(heading, deg) * 0.2f + 360f) % 360f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { sm.unregisterListener(listener) }
    }
    return heading
}
