package com.rose.assistant.place

import android.content.Context
import android.location.Address
import android.location.Geocoder
import com.rose.assistant.CrashLog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Что за место вокруг: аптека, магазин, кафе, банк, почта, транспорт, парк,
 * учёба, спорт. Ищем через OpenStreetMap (Overpass), потому что это открытые
 * данные без ключа. Если место не размечено, честно уходим на город из
 * обратного геокодирования, а не выдумываем.
 *
 * Ответы кэшируем на десять минут по квадрату ~100 м: батарея и лимиты
 * Overpass не любят частые запросы.
 */
object PlacesClient {

    data class Place(val label: String, val category: String)

    private const val RADIUS_M = 130
    private const val CACHE_MS = 10 * 60_000L

    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )

    private val cache = LinkedHashMap<String, Pair<Place?, Long>>()

    fun resolve(context: Context, lat: Double, lon: Double): Place? {
        val key = gridKey(lat, lon)
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null && System.currentTimeMillis() - hit.second < CACHE_MS) {
                return hit.first
            }
        }
        // Сначала быстрый Nominatim: он почти всегда отвечает за секунду.
        // Overpass пробуем только если тот ничего не дал: его очереди сейчас
        // часто лежат, и ждать по 13 секунд на каждое место нельзя.
        val place = nominatim(lat, lon) ?: overpass(lat, lon) ?: geocoder(context, lat, lon)
        synchronized(cache) {
            if (cache.size > 60) cache.clear()
            cache[key] = place to System.currentTimeMillis()
        }
        return place
    }

    private fun overpass(lat: Double, lon: Double): Place? {
        val query = """
            [out:json][timeout:12];
            (
              nwr(around:$RADIUS_M,$lat,$lon)["amenity"~"^(pharmacy|cafe|restaurant|fast_food|bar|bank|atm|post_office|university|college|school|bus_station|hospital|clinic|doctors|fuel)$"];
              nwr(around:$RADIUS_M,$lat,$lon)["shop"];
              nwr(around:$RADIUS_M,$lat,$lon)["leisure"~"^(park|garden|fitness_centre|sports_centre)$"];
              nwr(around:$RADIUS_M,$lat,$lon)["highway"="bus_stop"];
              nwr(around:$RADIUS_M,$lat,$lon)["railway"="station"];
            );
            out center tags 40;
        """.trimIndent()
        val body = "data=" + URLEncoder.encode(query, "UTF-8")
        for (endpoint in endpoints) {
            val json = post(endpoint, body) ?: continue
            val best = parse(json, lat, lon)
            if (best != null) return best
        }
        return null
    }

    private fun post(endpoint: String, body: String): String? {
        return try {
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "RoseAssistant/2.0 (personal assistant)")
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code != 200) {
                CrashLog.write("place", "overpass $code @ ${URL(endpoint).host}")
                connection.disconnect()
                return null
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                .also { connection.disconnect() }
        } catch (error: Throwable) {
            CrashLog.write("place", "overpass failed: $error")
            null
        }
    }

    private fun parse(raw: String, lat: Double, lon: Double): Place? {
        val elements = runCatching {
            JSONObject(raw).optJSONArray("elements")
        }.getOrNull() ?: return null
        var best: Place? = null
        var bestScore = Int.MAX_VALUE
        for (index in 0 until elements.length()) {
            val element = elements.optJSONObject(index) ?: continue
            val point = element.optJSONObject("center") ?: element
            val pLat = point.optDouble("lat", Double.NaN)
            val pLon = point.optDouble("lon", Double.NaN)
            if (pLat.isNaN() || pLon.isNaN()) continue
            val tags = element.optJSONObject("tags") ?: continue
            val place = classify(tags) ?: continue
            val meters = PlaceState.distance(lat, lon, pLat, pLon)
            if (meters > RADIUS_M) continue
            // Сначала важность места, потом близость: аптека в двадцати
            // метрах важнее кафе в пяти.
            val score = priority(place.category) * 1000 + meters.toInt()
            if (score < bestScore) {
                bestScore = score
                best = place
            }
        }
        return best
    }

    private fun classify(tags: JSONObject): Place? {
        val amenity = tags.optString("amenity")
        val shop = tags.optString("shop")
        val leisure = tags.optString("leisure")
        val highway = tags.optString("highway")
        val railway = tags.optString("railway")
        val label = when {
            amenity == "pharmacy" -> Place("в аптеке", "pharmacy")
            amenity == "bank" || amenity == "atm" -> Place("в банке", "bank")
            amenity == "post_office" -> Place("на почте", "post")
            amenity == "university" || amenity == "college" -> Place("в универе", "study")
            amenity == "school" -> Place("в школе", "study")
            amenity == "bus_station" || highway == "bus_stop" || railway == "station" ->
                Place("на транспорте", "transport")
            amenity == "hospital" || amenity == "clinic" || amenity == "doctors" ->
                Place("в больнице", "health")
            amenity == "fuel" -> Place("на заправке", "fuel")
            amenity == "cafe" || amenity == "restaurant" || amenity == "fast_food" ||
                amenity == "bar" -> Place("в кафе", "cafe")
            leisure == "park" || leisure == "garden" -> Place("в парке", "park")
            leisure == "fitness_centre" || leisure == "sports_centre" ->
                Place("в спортзале", "sport")
            shop == "supermarket" || shop == "convenience" || shop == "greengrocer" ||
                shop == "butcher" || shop == "bakery" -> Place("в магазине", "shop")
            shop.isNotBlank() -> Place("в магазине", "shop")
            else -> null
        } ?: return null
        return label
    }

    private fun priority(category: String): Int = when (category) {
        "pharmacy" -> 1
        "bank" -> 2
        "post" -> 3
        "study" -> 4
        "health" -> 5
        "transport" -> 6
        "shop" -> 7
        "cafe" -> 8
        "sport" -> 9
        "park" -> 10
        else -> 11
    }

    /**
     * Запасной путь через Nominatim. Overpass иногда лежит (502, битая база),
     * а обратное геокодирование у OSM стабильнее и отдаёт тип объекта.
     */
    private fun nominatim(lat: Double, lon: Double): Place? {
        val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2" +
            "&lat=$lat&lon=$lon&zoom=18&addressdetails=1&extratags=1&accept-language=ru"
        val raw = try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "RoseAssistant/2.0 (personal assistant)")
                setRequestProperty("Accept-Language", "ru")
            }
            val code = connection.responseCode
            val text = if (code == 200) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                CrashLog.write("place", "nominatim $code")
                null
            }
            connection.disconnect()
            text
        } catch (error: Throwable) {
            CrashLog.write("place", "nominatim failed: $error")
            null
        } ?: return null

        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val address = json.optJSONObject("address")
        val category = json.optString("category")
        val type = json.optString("type")
        val poi = classifyType(category, type)
        if (poi != null) {
            CrashLog.write("place", "nominatim: ${poi.label} ($type)")
            return poi
        }
        val city = address?.optString("city")
            ?.takeIf { it.isNotBlank() }
            ?: address?.optString("town")?.takeIf { it.isNotBlank() }
            ?: address?.optString("village")?.takeIf { it.isNotBlank() }
            ?: address?.optString("state")?.takeIf { it.isNotBlank() }
        return city?.let { Place(cityPhrase(it), "city") }
    }

    private fun classifyType(category: String, type: String): Place? = when {
        type == "pharmacy" -> Place("в аптеке", "pharmacy")
        type == "bank" || type == "atm" -> Place("в банке", "bank")
        type == "post_office" -> Place("на почте", "post")
        type == "university" || type == "college" -> Place("в универе", "study")
        type == "school" -> Place("в школе", "study")
        type == "bus_station" || type == "bus_stop" || type == "station" ->
            Place("на транспорте", "transport")
        type == "hospital" || type == "clinic" || type == "doctors" ->
            Place("в больнице", "health")
        type == "fuel" -> Place("на заправке", "fuel")
        type == "cafe" || type == "restaurant" || type == "fast_food" || type == "bar" ->
            Place("в кафе", "cafe")
        type == "park" || type == "garden" -> Place("в парке", "park")
        type == "fitness_centre" || type == "sports_centre" -> Place("в спортзале", "sport")
        category == "shop" -> Place("в магазине", "shop")
        else -> null
    }

    /**
     * «в Йошкар-Оле», а не «в Йошкар-Ола». Простое склонение для городов:
     * -а/-я → -е, -ь → -и, согласная → -е. Этого хватает для живой фразы.
     */
    private fun cityPhrase(city: String): String {
        val known = mapOf(
            "Йошкар-Ола" to "Йошкар-Оле",
            "Москва" to "Москве",
            "Казань" to "Казани",
            "Санкт-Петербург" to "Санкт-Петербурге",
        )
        val locative = known[city] ?: when {
            city.endsWith("а") || city.endsWith("я") -> city.dropLast(1) + "е"
            city.endsWith("ь") -> city.dropLast(1) + "и"
            else -> city + "е"
        }
        return "в $locative"
    }

    private fun geocoder(context: Context, lat: Double, lon: Double): Place? {
        return try {
            @Suppress("DEPRECATION")
            val list: List<Address>? = Geocoder(context, Locale("ru", "RU"))
                .getFromLocation(lat, lon, 1)
            val address = list?.firstOrNull() ?: return null
            val city = address.locality ?: address.subAdminArea ?: address.adminArea
            if (!city.isNullOrBlank()) Place("в $city", "city") else null
        } catch (error: Throwable) {
            CrashLog.write("place", "geocoder failed: $error")
            null
        }
    }

    private fun gridKey(lat: Double, lon: Double): String {
        val latKey = (lat * 1000).toInt()
        val lonKey = (lon * 1000).toInt()
        return "$latKey,$lonKey"
    }
}
