package com.jjas.tools.phone.brief

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.jjas.tools.phone.rides.RideSync
import com.jjas.tools.phone.rides.ridesFromJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar

/**
 * Morning and night summary (our own «Now Brief»): weather, sleep, batteries, Tarjeta MI;
 * at night steps, bike, the day's spending and what to charge. A notification (Zepp passes it to
 * the watch) and, with headphones, read aloud — if they aren't on, it's read when you put them
 * on within the next hours. Everything stays on the phone; the weather is asked with the
 * location rounded to ~10 km.
 */
object Brief {
    private const val TAG = "Brief"
    private const val PREFS = "brief"
    private const val CHANNEL = "resumen"

    val healthPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
    )

    data class Ui(val enabled: Boolean = true, val speak: Boolean = true, val morning: Int = 7 * 60, val night: Int = 21 * 60,
                  val last: String = "")

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = prefs(ctx)
        _ui.value = Ui(p.getBoolean("enabled", true), p.getBoolean("speak", true),
            p.getInt("morning", 7 * 60), p.getInt("night", 21 * 60), p.getString("last", "") ?: "")
    }

    fun set(ctx: Context, enabled: Boolean = _ui.value.enabled, speak: Boolean = _ui.value.speak,
            morning: Int = _ui.value.morning, night: Int = _ui.value.night) {
        prefs(ctx).edit().putBoolean("enabled", enabled).putBoolean("speak", speak)
            .putInt("morning", morning).putInt("night", night).apply()
        _ui.value = _ui.value.copy(enabled = enabled, speak = speak, morning = morning, night = night)
        schedule(ctx)
    }

    // ——— Alarms ———

    private fun pi(ctx: Context, night: Boolean): PendingIntent = PendingIntent.getBroadcast(ctx, if (night) 2 else 1,
        Intent(ctx, BriefReceiver::class.java).setAction(ACTION).putExtra("night", night),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Next morning and night alarms (inexact, a few minutes late at most; no special permission). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val p = prefs(ctx)
        for (night in listOf(false, true)) {
            am.cancel(pi(ctx, night))
            if (!p.getBoolean("enabled", true)) continue
            val min = p.getInt(if (night) "night" else "morning", if (night) 21 * 60 else 7 * 60)
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, min / 60); set(Calendar.MINUTE, min % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis() + 30_000) add(Calendar.DAY_OF_YEAR, 1)
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi(ctx, night))
        }
    }

    const val ACTION = "com.jjas.tools.phone.BRIEF"

    // ——— What the watch and the bank tell us ———

    fun setWatchBattery(ctx: Context, lv: Int) {
        if (lv in 0..100) prefs(ctx).edit().putInt("watchBat", lv).putLong("watchBatTs", System.currentTimeMillis()).apply()
    }

    /** Headphones' battery (Bluetooth reports it while connected); kept with its time. */
    fun setEarBattery(ctx: Context, lv: Int) {
        if (lv in 0..100) prefs(ctx).edit().putInt("earBat", lv).putLong("earBatTs", System.currentTimeMillis()).apply()
    }

    /** Asks the connected Bluetooth headphones for their battery (hidden API: may not answer on every phone). */
    fun readEarBattery(ctx: Context) = runCatching {
        if (ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return@runCatching
        val bt = ctx.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter ?: return@runCatching
        for (d in bt.bondedDevices.orEmpty()) {
            val connected = runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
            if (!connected) continue
            val major = d.bluetoothClass?.majorDeviceClass
            if (major != android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO) continue
            val lv = runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1)
            if (lv in 0..100) { setEarBattery(ctx, lv); break }
        }
    }.onFailure { Log.w(TAG, "audífonos: ${it.message}") }

    /** Daily spending limit (0 = none). */
    fun setLimit(ctx: Context, cents: Long) { prefs(ctx).edit().putLong("limitCents", cents.coerceAtLeast(0)).apply() }

    private var lastSpend = ""
    private var lastSpendAt = 0L

    /** A real bank movement (already checked by BankNotes): adds it to today's total if money left. */
    fun onBank(ctx: Context, pkg: String, title: String, text: String, now: Long) {
        val p = prefs(ctx)
        if (!p.getBoolean("enabled", true)) return
        val cents = BriefText.outCents(title, text) ?: return
        val key = "$pkg$cents${text.hashCode()}"
        synchronized(this) {
            if (key == lastSpend && now - lastSpendAt < 180_000) return // banks repost the same notice
            lastSpend = key; lastSpendAt = now
        }
        val today = LocalDate.now().toString()
        val same = p.getString("spendDay", "") == today
        // Per-day totals of the last 2 weeks (only totals: no store, no single amounts)
        val days = runCatching { JSONObject(p.getString("spendDays", "{}") ?: "{}") }.getOrDefault(JSONObject())
        days.put(today, days.optLong(today) + cents)
        val keep = LocalDate.now().minusDays(14).toString()
        days.keys().asSequence().toList().filter { it < keep }.forEach { days.remove(it) }
        p.edit().putString("spendDay", today)
            .putLong("spendCents", (if (same) p.getLong("spendCents", 0) else 0) + cents)
            .putInt("spendN", (if (same) p.getInt("spendN", 0) else 0) + 1)
            .putString("spendDays", days.toString()).apply()
    }

    // ——— Building it ———

    /** Gathers, shows and (with headphones) reads the summary. */
    suspend fun run(ctx: Context, night: Boolean) = withContext(Dispatchers.IO) {
        val d = gather(ctx, night)
        runCatching { HoyWidget.save(ctx, d) }
        val (title, lines) = BriefText.build(d)
        val text = lines.joinToString("\n")
        prefs(ctx).edit().putString("last", "$title\n$text").apply()
        _ui.value = _ui.value.copy(last = "$title\n$text")
        notify(ctx, title, text, night, if (night) d.pendingN else 0)
        if (prefs(ctx).getBoolean("speak", true)) {
            val spoken = BriefText.spoken(title, lines)
            if (com.jjas.tools.phone.voice.VoiceNotes.headphones(ctx)) com.jjas.tools.phone.voice.VoiceNotes.say(ctx, spoken)
            else prefs(ctx).edit().putString("pending", spoken) // read when the headphones come (3 h)
                .putLong("pendingUntil", System.currentTimeMillis() + 3 * 3_600_000L).apply()
        }
    }

    /** Headphones just connected: if a summary is waiting, read it once. */
    fun onHeadphones(ctx: Context) {
        val p = prefs(ctx)
        val s = p.getString("pending", null) ?: return
        val until = p.getLong("pendingUntil", 0)
        p.edit().remove("pending").remove("pendingUntil").apply()
        if (System.currentTimeMillis() < until && p.getBoolean("speak", true))
            com.jjas.tools.phone.voice.VoiceNotes.say(ctx, s)
    }

    /** Everything for the «Hoy» screen (today's weather and the last-night / today numbers). */
    suspend fun today(ctx: Context): BriefData = withContext(Dispatchers.IO) {
        gather(ctx, night = false, screen = true).also { cached = System.currentTimeMillis() to it; HoyWidget.save(ctx, it) }
    }

    /** The last «Hoy» built, so going back to the tab doesn't ask everything again (15 min; ↻ or a money change refresh it). */
    @Volatile private var cached: Pair<Long, BriefData>? = null
    fun cachedToday(): BriefData? = cached?.takeIf { System.currentTimeMillis() - it.first < 15 * 60_000L }?.second
    fun invalidate() { cached = null }

    private suspend fun gather(ctx: Context, night: Boolean, screen: Boolean = false): BriefData {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val midnight = today.atStartOfDay(zone).toInstant()

        // The weather (position + internet) is the slow part: it goes at the same time as the rest, and a recent one is reused
        val wJob = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            lastWeather?.takeIf { it.first == night && now - it.second < 20 * 60_000L }?.let { 0L to it.third }
                ?: withTimeoutOrNull(24_000) { runCatching { weather(ctx, night) }.onFailure { Log.w(TAG, "clima: ${it.message}") }.getOrNull() }
                    ?.also { lastWeather = Triple(night, now, it); keepWeather(ctx, night, it) }?.let { 0L to it }
                ?: keptWeather(ctx, night)   // the service didn't answer: the last one that came, with its age
        }

        // Health Connect (Zepp writes sleep and steps there), only if allowed. Week = the 7 days before today.
        var sleep: Long? = null; var steps: Long? = null; var sleepAvg: Long? = null; var stepsAvg: Long? = null
        runCatching {
            if (RideSync.available(ctx)) {
                val hc = RideSync.client(ctx)
                val granted = hc.permissionController.getGrantedPermissions()
                if (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) {
                    val s = hc.readRecords(ReadRecordsRequest(SleepSessionRecord::class,
                        TimeRangeFilter.after(midnight.minusSeconds(8 * 86_400L)))).records
                    val byDay = s.groupBy { it.endTime.atZone(zone).toLocalDate() }
                        .mapValues { (_, v) -> v.sumOf { (it.endTime.toEpochMilli() - it.startTime.toEpochMilli()) / 60_000 } }
                    sleep = byDay[today]?.takeIf { it > 0 }
                    sleepAvg = byDay.filterKeys { it < today }.values.filter { it >= 120 }.takeIf { it.size >= 3 }?.average()?.toLong()
                }
                if (HealthPermission.getReadPermission(StepsRecord::class) in granted) {
                    steps = hc.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL),
                        TimeRangeFilter.after(midnight)))[StepsRecord.COUNT_TOTAL]
                    val week = hc.aggregateGroupByPeriod(androidx.health.connect.client.request.AggregateGroupByPeriodRequest(
                        setOf(StepsRecord.COUNT_TOTAL),
                        TimeRangeFilter.between(today.minusDays(7).atStartOfDay(), today.atStartOfDay()),
                        java.time.Period.ofDays(1))).mapNotNull { it.result[StepsRecord.COUNT_TOTAL] }.filter { it > 300 }
                    stepsAvg = week.takeIf { it.size >= 3 }?.average()?.toLong()
                }
            }
        }.onFailure { Log.w(TAG, "health: ${it.message}") }
        if (!night && !screen) steps = null      // the morning text doesn't need them
        if (night) sleep = null

        val (weatherAge, w) = wJob.await() ?: (null to null)
        val rides = ridesFromJson(ctx.getSharedPreferences("rides", Context.MODE_PRIVATE).getString("known", "") ?: "")
            .filter { it.start >= midnight.toEpochMilli() }
        val bike = com.jjas.tools.phone.watch.WatchState.bikeLeft(ctx)
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
        val watchTs = p.getLong("watchBatTs", 0)
        readEarBattery(ctx)
        val earTs = p.getLong("earBatTs", 0)
        val card = ctx.getSharedPreferences("micard", Context.MODE_PRIVATE)
        val cardOk = card.contains("cents") && now - card.getLong("ts", 0) < 30 * 86_400_000L
        val spendToday = p.getString("spendDay", "") == today.toString()
        val days = runCatching { JSONObject(p.getString("spendDays", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        var week = days.keys().asSequence().filter { it >= monday.toString() }.sumOf { days.optLong(it) }
        var spendCents = if (spendToday) p.getLong("spendCents", 0) else 0
        var spendN = if (spendToday) p.getInt("spendN", 0) else 0
        // Using Dinero: the same numbers it shows (cash you wrote there + bank notices still to review)
        runCatching {
            val db = com.jjas.tools.phone.money.MoneyDb.get(ctx)
            if (db.accounts().isNotEmpty()) {
                val (d, n, w) = com.jjas.tools.phone.money.Logic.spent(db.txs(from = monday.toString(), to = today.toString()), db.pending(),
                    monday.toString(), today.toString(), ZoneId.systemDefault())
                spendCents = d; spendN = n; week = w
            }
        }.onFailure { Log.w(TAG, "dinero: ${it.message}") }

        return BriefData(
            night = night,
            nowTemp = w?.nowTemp, nowCode = w?.nowCode, code = w?.code, max = w?.max, min = w?.min, rain = w?.rain, uv = w?.uv,
            sleepMin = sleep, steps = steps,
            bikeKmToday = rides.sumOf { it.km }, ridesToday = rides.size,
            watchBat = if (now - watchTs < 12 * 3_600_000L) p.getInt("watchBat", -1).takeIf { it >= 0 } else null,
            watchAgeMin = (now - watchTs) / 60_000,
            phoneBat = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 },
            phoneCharging = com.jjas.tools.phone.metro.BalanceServer.charging(ctx),
            bikePct = bike?.second, bikeKm = bike?.first,
            cardCents = if (cardOk) card.getInt("cents", 0) else null,
            spendCents = spendCents, spendN = spendN,
            agenda = runCatching { agenda(ctx, if (night) today.plusDays(1) else today, upcoming = screen) }
                .onFailure { Log.w(TAG, "agenda: ${it.message}") }.getOrDefault(emptyList()),
            weatherAgeMin = weatherAge?.takeIf { it >= 30 },
            aqi = w?.aqi, sunrise = w?.sunrise, sunset = w?.sunset, hours = w?.hours.orEmpty(),
            sleepAvgMin = sleepAvg, stepsAvg = stepsAvg,
            weekSpendCents = week, limitCents = p.getLong("limitCents", 0),
            earBat = if (screen && earTs > 0 && now - earTs < 3 * 86_400_000L) p.getInt("earBat", -1).takeIf { it >= 0 } else null,
            earAgeMin = (now - earTs) / 60_000,
            pendingN = runCatching { com.jjas.tools.phone.money.MoneyDb.get(ctx).pendingCount() }.getOrDefault(0),
        )
    }

    /**
     * The day's events from the phone's calendar (Google Calendar syncs there even with Samsung's app off).
     * Read only on the phone, only for this text. Declined ones are skipped.
     */
    private fun agenda(ctx: Context, day: LocalDate, upcoming: Boolean = false): List<String> {
        val nowMs = System.currentTimeMillis()
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val zone = ZoneId.systemDefault()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
            .also { android.content.ContentUris.appendId(it, from); android.content.ContentUris.appendId(it, to) }.build()
        val out = mutableListOf<Pair<Long, String>>()
        val seen = mutableSetOf<String>()
        ctx.contentResolver.query(uri, arrayOf("title", "begin", "allDay", "selfAttendeeStatus", "visible", "end"),
            null, null, "allDay DESC, begin ASC")?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(4) == 0) continue                                                   // hidden calendar
                if (c.getInt(3) == android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                val title = c.getString(0)?.trim()?.take(30).orEmpty().ifEmpty { continue }
                val allDay = c.getInt(2) == 1
                val begin = c.getLong(1)
                // All-day events are stored at midnight UTC: tomorrow's starts at 18:00 today here, so check the date in UTC
                if (allDay) {
                    val utc = java.time.ZoneOffset.UTC
                    val first = Instant.ofEpochMilli(begin).atZone(utc).toLocalDate()
                    val last = Instant.ofEpochMilli(c.getLong(5)).atZone(utc).toLocalDate()   // end is exclusive
                    if (first > day || last <= day) continue
                }
                if (upcoming && !allDay && c.getLong(5) < nowMs) continue                         // already over
                if (allDay && out.count { it.first == 0L } >= 2) continue                         // holidays: 2 are enough
                val text = if (allDay) title else {
                    val t = Instant.ofEpochMilli(begin).atZone(zone)
                    if (t.toLocalDate() != day) continue                                         // started the day before
                    "%d:%02d %s".format(t.hour, t.minute, title)
                }
                if (seen.add(text)) out += (if (allDay) 0L else begin) to text                    // same event in two calendars
            }
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    private data class Weather(val nowTemp: Int?, val nowCode: Int?, val code: Int?, val max: Int?, val min: Int?, val rain: Int?, val uv: Double?,
                               val hours: List<Hour>, val sunrise: String?, val sunset: String?, val aqi: Int?)

    /** One retry: sometimes the first connection to the weather service doesn't go through. */
    private fun get(url: String): JSONObject {
        var last: Exception? = null
        repeat(2) {
            try {
                val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 4_000; readTimeout = 6_000 }
                return JSONObject(try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() })
            } catch (e: Exception) { last = e }
        }
        throw last ?: IllegalStateException("sin respuesta")
    }

    /** The last weather that did arrive, kept on the phone (up to 6 h): shown with its age when the service doesn't answer. */
    private fun keepWeather(ctx: Context, night: Boolean, w: Weather) {
        val o = JSONObject().put("ts", System.currentTimeMillis()).put("night", night)
        w.nowTemp?.let { o.put("nowTemp", it) }; w.nowCode?.let { o.put("nowCode", it) }; w.code?.let { o.put("code", it) }
        w.max?.let { o.put("max", it) }; w.min?.let { o.put("min", it) }; w.rain?.let { o.put("rain", it) }; w.uv?.let { o.put("uv", it) }
        w.sunrise?.let { o.put("sunrise", it) }; w.sunset?.let { o.put("sunset", it) }; w.aqi?.let { o.put("aqi", it) }
        o.put("hours", org.json.JSONArray(w.hours.map { org.json.JSONArray(listOf(it.hour, it.temp, it.rain ?: -1)) }))
        prefs(ctx).edit().putString("lastWeather", o.toString()).apply()
    }

    private fun keptWeather(ctx: Context, night: Boolean): Pair<Long, Weather>? = runCatching {
        val o = JSONObject(prefs(ctx).getString("lastWeather", null) ?: return null)
        val age = System.currentTimeMillis() - o.getLong("ts")
        if (age > 6 * 3_600_000L || o.optBoolean("night") != night) return null
        fun i(k: String) = if (o.has(k)) o.getInt(k) else null
        fun s(k: String) = if (o.has(k)) o.getString(k) else null
        val hours = o.optJSONArray("hours")?.let { a -> (0 until a.length()).map { a.getJSONArray(it).let { h -> Hour(h.getInt(0), h.getInt(1), h.getInt(2).takeIf { it >= 0 }) } } }.orEmpty()
            .filter { it.hour > java.time.LocalTime.now().hour || age < 3_600_000L }
        age / 60_000 to Weather(i("nowTemp"), i("nowCode"), i("code"), i("max"), i("min"), i("rain"), if (o.has("uv")) o.getDouble("uv") else null,
            hours, s("sunrise"), s("sunset"), i("aqi"))
    }.getOrNull()

    /** Open-Meteo (free, no account). Only a position rounded to 0.1° (~10 km) leaves the phone. */
    @Volatile private var lastWeather: Triple<Boolean, Long, Weather>? = null

    private fun weather(ctx: Context, night: Boolean): Weather? {
        val (lat, lon) = place(ctx) ?: return null
        // Air quality (its own free service from the same people) at the same time as the forecast; not at night (not shown)
        val aqiF = if (night) null else java.util.concurrent.CompletableFuture.supplyAsync {
            runCatching {
                get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi")
                    .optJSONObject("current")?.optDouble("us_aqi")?.takeIf { !it.isNaN() }?.let { Math.round(it).toInt() }
            }.getOrNull()
        }
        return try {
            openMeteo(lat, lon, night, aqiF)
        } catch (e: Exception) {
            // Open-Meteo didn't answer (or answered nonsense): MET Norway (free, no account) as a backup.
            // Air quality comes from Open-Meteo too: it surely failed as well, so it isn't waited for.
            aqiF?.cancel(true)
            runCatching { metNo(lat, lon, night) }.onFailure { Log.w(TAG, "clima de respaldo: ${it.message}") }.getOrNull() ?: throw e
        }
    }

    private fun openMeteo(lat: Double, lon: Double, night: Boolean, aqiF: java.util.concurrent.CompletableFuture<Int?>?): Weather {
        val o = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min," +
            "precipitation_probability_max,uv_index_max,sunrise,sunset&hourly=temperature_2m,precipitation_probability" +
            "&forecast_hours=16&timezone=auto&forecast_days=2")
        val cur = o.optJSONObject("current")
        val dly = o.getJSONObject("daily")
        val i = if (night) 1 else 0
        fun int(k: String) = dly.optJSONArray(k)?.optDouble(i)?.takeIf { !it.isNaN() }?.let { Math.round(it).toInt() }
        fun hhmm(k: String) = dly.optJSONArray(k)?.optString(i)?.substringAfter('T')?.takeIf { it.length >= 4 }?.trimStart('0')
            ?.let { if (it.startsWith(":")) "0$it" else it }
        val hours = o.optJSONObject("hourly")?.let { h ->
            val t = h.getJSONArray("time"); val tc = h.getJSONArray("temperature_2m"); val pr = h.optJSONArray("precipitation_probability")
            (1 until t.length() step 3).take(5).mapNotNull { k ->   // an hour without data is skipped, not the whole forecast
                val temp = tc.optDouble(k).takeIf { !it.isNaN() } ?: return@mapNotNull null
                Hour(t.getString(k).substringAfter('T').take(2).toInt(), Math.round(temp).toInt(), pr?.optInt(k) ?: 0)
            }
        }.orEmpty()
        val aqi = runCatching { aqiF?.get(10, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()
        return Weather(
            cur?.optDouble("temperature_2m")?.takeIf { !it.isNaN() }?.let { Math.round(it).toInt() },
            cur?.optInt("weather_code", -1)?.takeIf { it >= 0 },
            int("weather_code"), int("temperature_2m_max"), int("temperature_2m_min"),
            int("precipitation_probability_max"),
            dly.optJSONArray("uv_index_max")?.optDouble(i)?.takeIf { !it.isNaN() },
            if (night) emptyList() else hours, hhmm("sunrise"), hhmm("sunset"), if (night) null else aqi,
        )
    }

    /** Backup forecast from MET Norway (the Norwegian weather institute; free, no account, asks for an app name).
     *  It has no rain chance for Mexico nor sunrise: those stay empty. */
    private fun metNo(lat: Double, lon: Double, night: Boolean): Weather {
        val c = (URL("https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=$lat&lon=$lon").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000; readTimeout = 7_000
            // MET asks apps to say who they are (name + where to find it)
            setRequestProperty("User-Agent", "AlDia-android/1.0 github.com/JJAS-029/tools")
        }
        val o = JSONObject(try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() })
        val zone = java.time.ZoneId.systemDefault()
        val now = java.time.ZonedDateTime.now(zone)
        val day = now.toLocalDate().plusDays(if (night) 1 else 0)
        data class P(val t: java.time.ZonedDateTime, val temp: Double?, val uv: Double?, val rain: Int?, val sym: String?)
        val ts = o.getJSONObject("properties").getJSONArray("timeseries")
        val pts = (0 until ts.length()).mapNotNull { k -> runCatching {   // one broken point doesn't spoil the rest
            val e = ts.getJSONObject(k); val d = e.getJSONObject("data")
            val inst = d.optJSONObject("instant")?.optJSONObject("details")
            val n1 = d.optJSONObject("next_1_hours"); val n6 = d.optJSONObject("next_6_hours"); val n12 = d.optJSONObject("next_12_hours")
            fun dbl(j: JSONObject?, key: String) = j?.optDouble(key)?.takeIf { !it.isNaN() }
            P(java.time.OffsetDateTime.parse(e.getString("time")).toInstant().atZone(zone), dbl(inst, "air_temperature"), dbl(inst, "ultraviolet_index_clear_sky"),
                (dbl(n1?.optJSONObject("details"), "probability_of_precipitation") ?: dbl(n6?.optJSONObject("details"), "probability_of_precipitation"))?.let { Math.round(it).toInt() },
                listOf(n1, n6, n12).firstNotNullOfOrNull { it?.optJSONObject("summary")?.optString("symbol_code")?.takeIf { s -> s.isNotBlank() } })
        }.getOrNull() }
        // Late at night there may be almost nothing left of today: then the next 24 h
        val today = pts.filter { it.t.toLocalDate() == day }.takeIf { it.size >= 3 } ?: pts.filter { it.t.isBefore(now.plusHours(24)) }
        val noon = today.minByOrNull { Math.abs(it.t.hour - 13) }
        val temps = today.mapNotNull { it.temp }
        val hours = if (night) emptyList() else pts.filter { it.t.isAfter(now) && it.temp != null }.let { l ->
            generateSequence(now.plusHours(1)) { it.plusHours(3) }.take(5).mapNotNull { at -> l.firstOrNull { !it.t.isBefore(at.withMinute(0).withSecond(0).withNano(0)) } }
                .distinct().map { Hour(it.t.hour, Math.round(it.temp!!).toInt(), it.rain) }.toList()
        }
        // «Now» = the point closest to now (the list may start an hour or two back)
        val first = pts.filter { it.temp != null }.minByOrNull { Math.abs(java.time.Duration.between(it.t, now).toMinutes()) }
        if (first == null || temps.isEmpty()) error("MET sin datos")   // the last one that came is better than an empty card
        return Weather(first?.temp?.let { Math.round(it).toInt() }, wmo(first?.sym), wmo(noon?.sym),
            temps.maxOrNull()?.let { Math.round(it).toInt() }, temps.minOrNull()?.let { Math.round(it).toInt() },
            today.mapNotNull { it.rain }.maxOrNull(), today.mapNotNull { it.uv }.maxOrNull(), hours, null, null, null)
    }

    /** MET Norway's «partlycloudy_day» → the Open-Meteo (WMO) code the screen already knows. Pure. */
    internal fun wmo(sym: String?): Int? {
        val s = sym?.trim()?.lowercase()?.substringBefore('_')?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            s == "clearsky" -> 0; s == "fair" -> 1; s == "partlycloudy" -> 2; s == "cloudy" -> 3; s == "fog" -> 45
            "thunder" in s -> 95
            "snow" in s -> 73
            "sleet" in s -> 66
            "heavyrain" in s -> if ("showers" in s) 82 else 65
            "lightrain" in s -> if ("showers" in s) 80 else 61
            "rain" in s -> if ("showers" in s) 81 else 63
            else -> null
        }
    }

    /** Where you are, roughly: last known position (approximate permission) → else the last one we had → else a watch place. */
    private fun place(ctx: Context): Pair<Double, Double>? {
        val p = prefs(ctx)
        fun r(x: Double) = Math.round(x * 10) / 10.0
        // Without the permission, no position at all (not the saved one, not the watch places)
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) { p.edit().remove("at").apply(); return null }
        run {
            val lm = ctx.getSystemService(LocationManager::class.java)
            var best = runCatching { lm?.getProviders(true).orEmpty().mapNotNull { lm?.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull()
            // Nobody asked for the position lately: ask for one now (approximate, 8 s at most)
            if ((best == null || System.currentTimeMillis() - best.time > 12 * 3_600_000L) && lm != null) runCatching {
                val prov = listOf("fused", LocationManager.NETWORK_PROVIDER).firstOrNull { lm.isProviderEnabled(it) } // ~10 km is enough: no GPS
                if (prov != null && android.os.Build.VERSION.SDK_INT >= 30) {
                    val latch = java.util.concurrent.CountDownLatch(1)
                    val cancel = android.os.CancellationSignal()
                    val ex = java.util.concurrent.Executors.newSingleThreadExecutor()
                    try {
                        lm.getCurrentLocation(prov, cancel, ex) { l -> if (l != null) best = l; latch.countDown() }
                        if (!latch.await(8, java.util.concurrent.TimeUnit.SECONDS)) cancel.cancel()
                    } finally { ex.shutdown() }
                }
            }.onFailure { Log.w(TAG, "ubicación: ${it.message}") }
            best?.let { best ->
                val at = r(best.latitude) to r(best.longitude)
                p.edit().putString("at", "${at.first},${at.second}").apply()
                return at
            }
        }
        p.getString("at", null)?.split(',')?.let { s -> s.getOrNull(1)?.toDoubleOrNull()?.let { lon -> s[0].toDoubleOrNull()?.let { return it to lon } } }
        return com.jjas.tools.phone.watch.WatchState.places.value.firstOrNull()?.let { r(it.lat) to r(it.lon) }
    }

    private fun notify(ctx: Context, title: String, text: String, night: Boolean, pending: Int = 0) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Resumen de la mañana y la noche", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 3, Intent(ctx, TodayActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(if (night) 4702 else 4701, NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(com.jjas.tools.phone.R.mipmap.ic_launcher).setContentTitle(title)
                .setContentText(text.substringBefore('\n')).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true)
                // Locked screen: only the title (money, agenda and sleep stay hidden until unlocked)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(com.jjas.tools.phone.R.mipmap.ic_launcher)
                    .setContentTitle(title).setContentText("Desbloquea para verlo").build())
                .apply {
                    if (pending > 0) addAction(0, "Revisar $pending", PendingIntent.getActivity(ctx, 5,
                        Intent(ctx, com.jjas.tools.phone.MainActivity::class.java).putExtra("review", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }.build())
        }
    }
}

/** The alarm (and phone restart / app update: alarms are lost, set them again). */
class BriefReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Brief.ACTION) {
            WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<BriefWorker>()
                .setInputData(workDataOf("night" to i.getBooleanExtra("night", false))).build())
        }
        Brief.schedule(ctx) // the next one
    }
}

class BriefWorker(ctx: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { Brief.run(applicationContext, inputData.getBoolean("night", false)) }.onFailure { Log.w("Brief", "run", it) }
        return Result.success()
    }
}
