package com.nozomilaq.savepoint.net

import com.nozomilaq.savepoint.data.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CatalogGame(
    val id: String,
    val title: String,
    val cover: String,
    val released: String,
    val description: String,
    val genres: String,
    val platforms: String,
    val source: String = "rawg",
    val headerImage: String = "",
    val screenshotsJson: String = "[]",
    val moviesJson: String = "[]",
    val minimumRequirements: String = "",
    val recommendedRequirements: String = "",
    val developers: String = "",
    val publishers: String = "",
    val metacritic: Int = 0,
    val website: String = ""
)

object GameServices {
    private val client = OkHttpClient.Builder()
        .callTimeout(25, TimeUnit.SECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .build()

    private suspend fun get(url: String): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "SAVEPOINT Android/1.5.1").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}: сервис игры не ответил")
            JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun names(array: JSONArray?): String =
        (0 until (array?.length() ?: 0)).mapNotNull { i ->
            val item = array?.optJSONObject(i)
            item?.optString("description")?.takeIf { !it.isNullOrBlank() }
                ?: item?.optString("name")?.takeIf { !it.isNullOrBlank() }
        }.distinct().joinToString(", ")

    private fun cleanHtml(value: String): String = value
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p\\s*>"), "\n\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&quot;", "\"").replace("&#39;", "'")
        .replace(Regex("[\\t ]+"), " ")
        .replace(Regex("\\n[ ]+"), "\n")
        .trim()

    suspend fun searchRawg(query: String, apiKey: String): List<CatalogGame> {
        require(apiKey.isNotBlank()) { "Добавь RAWG API key в настройках." }
        val q = URLEncoder.encode(query, "UTF-8")
        val json = get("https://api.rawg.io/api/games?key=${URLEncoder.encode(apiKey, "UTF-8")}&search=$q&page_size=30")
        val arr = json.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val platforms = o.optJSONArray("platforms")
            CatalogGame(
                o.optString("id"), o.optString("name"), o.optString("background_image"),
                o.optString("released"), "", names(o.optJSONArray("genres")),
                (0 until (platforms?.length() ?: 0)).mapNotNull { platforms?.optJSONObject(it)?.optJSONObject("platform")?.optString("name") }.joinToString(", ")
            )
        }
    }

    suspend fun searchSteamStore(query: String): List<CatalogGame> {
        require(query.isNotBlank()) { "Введи название игры для поиска." }
        val q = URLEncoder.encode(query, "UTF-8")
        val json = get("https://store.steampowered.com/api/storesearch/?term=$q&l=russian&cc=fi")
        val arr = json.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val title = o.optString("name")
            if (id.isBlank() || title.isBlank()) null else CatalogGame(
                id = id, title = title,
                cover = "https://cdn.cloudflare.steamstatic.com/steam/apps/$id/library_600x900.jpg",
                released = "", description = "", genres = "", platforms = "Steam", source = "steamstore"
            )
        }
    }

    suspend fun steamDetails(appId: String): CatalogGame {
        require(appId.matches(Regex("\\d+"))) { "Некорректный Steam AppID." }
        val root = get("https://store.steampowered.com/api/appdetails/?appids=$appId&cc=fi&l=russian")
        val entry = root.optJSONObject(appId) ?: error("Steam не вернул карточку игры.")
        if (!entry.optBoolean("success")) error("Страница игры недоступна в Steam Store.")
        val data = entry.optJSONObject("data") ?: error("В карточке Steam отсутствуют данные.")
        val screenshots = JSONArray()
        val shotArray = data.optJSONArray("screenshots")
        for (i in 0 until minOf(shotArray?.length() ?: 0, 30)) {
            val url = shotArray?.optJSONObject(i)?.optString("path_full").orEmpty()
            if (url.startsWith("http")) screenshots.put(url)
        }
        val movies = JSONArray()
        val movieArray = data.optJSONArray("movies")
        for (i in 0 until minOf(movieArray?.length() ?: 0, 12)) {
            val movie = movieArray?.optJSONObject(i) ?: continue
            val mp4 = movie.optJSONObject("mp4")
            val webm = movie.optJSONObject("webm")
            val url = mp4?.optString("max")?.takeIf { it.startsWith("http") }
                ?: mp4?.optString("480")?.takeIf { it.startsWith("http") }
                ?: webm?.optString("max")?.takeIf { it.startsWith("http") }
                ?: continue
            movies.put(JSONObject().put("url", url).put("thumbnail", movie.optString("thumbnail"))
                .put("name", movie.optString("name")))
        }
        val requirements = data.optJSONObject("pc_requirements")
        val minimum = cleanHtml(requirements?.optString("minimum").orEmpty())
        val recommended = cleanHtml(requirements?.optString("recommended").orEmpty())
        val release = data.optJSONObject("release_date")?.optString("date").orEmpty()
        val developers = data.optJSONArray("developers")
        val publishers = data.optJSONArray("publishers")
        val genres = data.optJSONArray("genres")
        val category = data.optJSONArray("categories")
        val genreText = (0 until (genres?.length() ?: 0)).mapNotNull { genres?.optJSONObject(it)?.optString("description") }
            .filter { it.isNotBlank() }.joinToString(", ")
        val platformObject = data.optJSONObject("platforms")
        val platforms = platformObject?.let { p ->
            listOf("windows", "mac", "linux").filter { p.optBoolean(it) }
                .joinToString(", ") { it.replaceFirstChar(Char::uppercase) }
        }.orEmpty().ifBlank { "Steam" }
        return CatalogGame(
            id = appId,
            title = data.optString("name", "Steam game"),
            cover = data.optString("capsule_image").ifBlank { "https://cdn.cloudflare.steamstatic.com/steam/apps/$appId/library_600x900.jpg" },
            released = release,
            description = cleanHtml(data.optString("detailed_description").ifBlank { data.optString("about_the_game") }),
            genres = genreText.ifBlank { names(category) },
            platforms = platforms,
            source = "steamstore",
            headerImage = data.optString("header_image"),
            screenshotsJson = screenshots.toString(),
            moviesJson = movies.toString(),
            minimumRequirements = minimum,
            recommendedRequirements = recommended,
            developers = developers?.let { array -> (0 until array.length()).map { index -> array.optString(index) }.filter { it.isNotBlank() }.joinToString(", ") }.orEmpty(),
            publishers = publishers?.let { array -> (0 until array.length()).map { index -> array.optString(index) }.filter { it.isNotBlank() }.joinToString(", ") }.orEmpty(),
            metacritic = data.optJSONObject("metacritic")?.optInt("score") ?: 0,
            website = data.optString("website")
        )
    }

    suspend fun rawgDetails(id: String, apiKey: String): CatalogGame {
        val o = get("https://api.rawg.io/api/games/$id?key=${URLEncoder.encode(apiKey, "UTF-8")}")
        val platforms = o.optJSONArray("platforms")
        return CatalogGame(
            id, o.optString("name"), o.optString("background_image"), o.optString("released"),
            cleanHtml(o.optString("description_raw")), names(o.optJSONArray("genres")),
            (0 until (platforms?.length() ?: 0)).mapNotNull { platforms?.optJSONObject(it)?.optJSONObject("platform")?.optString("name") }.joinToString(", ")
        )
    }

    suspend fun importSteam(profile: String, apiKey: String): List<Game> {
        require(apiKey.isNotBlank()) { "Добавь Steam Web API key в настройках." }
        val raw = profile.trim()
        val steamId = when {
            raw.matches(Regex("\\d{17}")) -> raw
            raw.contains("/profiles/") -> raw.substringAfter("/profiles/").substringBefore("/")
                .takeIf { it.matches(Regex("\\d{17}")) } ?: error("Не удалось прочитать SteamID64 из ссылки.")
            raw.contains("/id/") -> {
                val vanity = raw.substringAfter("/id/").substringBefore("/")
                get("https://api.steampowered.com/ISteamUser/ResolveVanityURL/v1/?key=${URLEncoder.encode(apiKey, "UTF-8")}&vanityurl=${URLEncoder.encode(vanity, "UTF-8")}")
                    .getJSONObject("response").let {
                        if (it.optInt("success") != 1) error("Профиль Steam не найден.")
                        it.getString("steamid")
                    }
            }
            else -> error("Вставь ссылку на профиль Steam или SteamID64.")
        }
        val json = get("https://api.steampowered.com/IPlayerService/GetOwnedGames/v1/?key=${URLEncoder.encode(apiKey, "UTF-8")}&steamid=$steamId&include_appinfo=true&include_played_free_games=true")
        val games = json.optJSONObject("response")?.optJSONArray("games")
            ?: error("Steam не вернул игры. Проверь публичность библиотеки.")
        return (0 until games.length()).mapNotNull { i ->
            val g = games.optJSONObject(i) ?: return@mapNotNull null
            val appid = g.optString("appid")
            Game(title = g.optString("name", "Unknown game"), hours = g.optInt("playtime_forever") / 60,
                source = "steam", externalId = "steam:$appid",
                coverUrl = "https://cdn.cloudflare.steamstatic.com/steam/apps/$appid/library_600x900.jpg")
        }
    }
}
