package com.jjas.tools.wear.koala

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** Koala state saved on the watch (SharedPreferences as JSON). */
object KoalaRepo {
    private lateinit var prefs: SharedPreferences

    var koala by mutableStateOf(Koala())
        private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("koala", Context.MODE_PRIVATE)
        val saved = prefs.getString("koala", null)?.let { runCatching { fromJson(JSONObject(it)) }.getOrNull() }
        koala = saved ?: Koala(lastTs = System.currentTimeMillis())
    }

    fun update(f: (Koala) -> Koala) {
        koala = f(koala)
        prefs.edit().putString("koala", toJson(koala).toString()).apply()
    }

    private fun toJson(k: Koala) = JSONObject()
        .put("food", k.food).put("mood", k.mood).put("energy", k.energy)
        .put("sleeping", k.sleeping).put("lastTs", k.lastTs).put("lastSteps", k.lastSteps)
        .put("lastBikeTrips", k.lastBikeTrips).put("leaves", k.leaves)

    private fun fromJson(o: JSONObject) = Koala(
        food = o.optInt("food", 80),
        mood = o.optInt("mood", 80),
        energy = o.optInt("energy", 80),
        sleeping = o.optBoolean("sleeping", false),
        lastTs = o.optLong("lastTs", 0),
        lastSteps = o.optLong("lastSteps", 0),
        lastBikeTrips = o.optInt("lastBikeTrips", -1),
        leaves = o.optInt("leaves", 3),
    )
}
