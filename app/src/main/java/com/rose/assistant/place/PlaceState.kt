package com.rose.assistant.place

import android.content.Context
import com.rose.assistant.data.SettingsStore
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.PI

/**
 * Где Rose сейчас и что это за место. Только человеческие слова и координаты
 * на этом телефоне: в память и в GitHub координаты не уходят.
 *
 * Дом и работа отмечаются один раз (кнопкой или ответом на вопрос) и дальше
 * перебивают названия магазинов: дома это «дома», а не «в магазине», даже
 * если рядом продуктовый.
 */
object PlaceState {

    private const val PREFS = "rose_place"
    private const val KEY_LABEL = "label"
    private const val KEY_CATEGORY = "category"
    private const val KEY_LAT = "lat"
    private const val KEY_LON = "lon"
    private const val KEY_AT = "at"
    private const val KEY_HOME_LAT = "home_lat"
    private const val KEY_HOME_LON = "home_lon"
    private const val KEY_WORK_LAT = "work_lat"
    private const val KEY_WORK_LON = "work_lon"

    /** Метка живёт сутки: телефон мог сутки пролежать на столе. */
    private const val FRESH_MS = 24 * 60 * 60_000L
    private const val HOME_RADIUS_M = 150.0

    @Volatile
    var label: String = ""
        private set

    @Volatile
    var category: String = ""
        private set

    @Volatile
    var latitude: Double = 0.0
        private set

    @Volatile
    var longitude: Double = 0.0
        private set

    @Volatile
    var updatedAt: Long = 0L
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        label = prefs.getString(KEY_LABEL, "").orEmpty()
        category = prefs.getString(KEY_CATEGORY, "").orEmpty()
        latitude = Double.fromBits(prefs.getLong(KEY_LAT, 0L))
        longitude = Double.fromBits(prefs.getLong(KEY_LON, 0L))
        updatedAt = prefs.getLong(KEY_AT, 0L)
    }

    fun save(context: Context, label: String, category: String, lat: Double, lon: Double) {
        this.label = label
        this.category = category
        latitude = lat
        longitude = lon
        updatedAt = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LABEL, label)
            .putString(KEY_CATEGORY, category)
            .putLong(KEY_LAT, lat.toBits())
            .putLong(KEY_LON, lon.toBits())
            .putLong(KEY_AT, updatedAt)
            .apply()
    }

    /** Человеческая фраза для обстановки: «дома», «в аптеке», «в центре». */
    fun phrase(context: Context, now: Long = System.currentTimeMillis()): String? {
        if (updatedAt <= 0L || now - updatedAt > FRESH_MS) return null
        val home = home(context)
        if (home != null && distance(latitude, longitude, home.first, home.second) < HOME_RADIUS_M) {
            return "дома"
        }
        val work = work(context)
        if (work != null && distance(latitude, longitude, work.first, work.second) < HOME_RADIUS_M) {
            return "на работе"
        }
        return label.takeIf { it.isNotBlank() }
    }

    fun markHome(context: Context) {
        if (updatedAt <= 0L) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_HOME_LAT, latitude.toBits())
            .putLong(KEY_HOME_LON, longitude.toBits())
            .apply()
    }

    fun markWork(context: Context) {
        if (updatedAt <= 0L) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_WORK_LAT, latitude.toBits())
            .putLong(KEY_WORK_LON, longitude.toBits())
            .apply()
    }

    fun home(context: Context): Pair<Double, Double>? = stored(context, KEY_HOME_LAT, KEY_HOME_LON)

    fun work(context: Context): Pair<Double, Double>? = stored(context, KEY_WORK_LAT, KEY_WORK_LON)

    fun hasFix(): Boolean = updatedAt > 0L

    /** Служба места запускается только если человек её включил. */
    fun enabled(context: Context): Boolean = SettingsStore(context).load().placeEnabled

    private fun stored(context: Context, latKey: String, lonKey: String): Pair<Double, Double>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(latKey) || !prefs.contains(lonKey)) return null
        val lat = Double.fromBits(prefs.getLong(latKey, 0L))
        val lon = Double.fromBits(prefs.getLong(lonKey, 0L))
        if (lat == 0.0 && lon == 0.0) return null
        return lat to lon
    }

    /** Расстояние по земле, метры. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLon = (lon2 - lon1) * PI / 180.0
        val a = sin(dLat / 2).pow(2) +
            cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
