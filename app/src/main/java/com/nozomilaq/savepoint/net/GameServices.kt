package com.nozomilaq.savepoint.net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import com.nozomilaq.savepoint.data.Game

data class CatalogGame(val id: String, val title: String, val cover: String, val released: String, val description: String, val genres: String, val platforms: String, val source: String = "rawg")
object GameServices {
 private val client = OkHttpClient()
 private suspend fun get(url: String): JSONObject = withContext(Dispatchers.IO) {
  val request = Request.Builder().url(url).header("User-Agent","SAVEPOINT Android").build()
  client.newCall(request).execute().use { response ->
   if (!response.isSuccessful) error("HTTP ${response.code}: запрос не выполнен")
   JSONObject(response.body?.string().orEmpty())
  }
 }
 suspend fun searchRawg(query: String, apiKey: String): List<CatalogGame> {
  require(apiKey.isNotBlank()) { "Добавь RAWG API key в настройках." }
  val q = URLEncoder.encode(query, "UTF-8")
  val json = get("https://api.rawg.io/api/games?key=${URLEncoder.encode(apiKey,"UTF-8")}&search=$q&page_size=30")
  val arr = json.optJSONArray("results") ?: return emptyList()
  return (0 until arr.length()).mapNotNull { i ->
   val o = arr.optJSONObject(i) ?: return@mapNotNull null
   val genres = o.optJSONArray("genres"); val platforms = o.optJSONArray("platforms")
   CatalogGame(o.optString("id"), o.optString("name"), o.optString("background_image"), o.optString("released"), "",
    (0 until (genres?.length() ?: 0)).mapNotNull { genres?.optJSONObject(it)?.optString("name") }.joinToString(", "),
    (0 until (platforms?.length() ?: 0)).mapNotNull { platforms?.optJSONObject(it)?.optJSONObject("platform")?.optString("name") }.joinToString(", "))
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
    id=id, title=title, cover="https://cdn.cloudflare.steamstatic.com/steam/apps/$id/library_600x900.jpg", released="",
    description="", genres="", platforms="Steam", source="steamstore"
   )
  }
 }
 suspend fun rawgDetails(id: String, apiKey: String): CatalogGame {
  val o = get("https://api.rawg.io/api/games/$id?key=${URLEncoder.encode(apiKey,"UTF-8")}")
  val genres=o.optJSONArray("genres"); val platforms=o.optJSONArray("platforms")
  return CatalogGame(id,o.optString("name"),o.optString("background_image"),o.optString("released"),o.optString("description_raw"),
   (0 until (genres?.length() ?: 0)).mapNotNull { genres?.optJSONObject(it)?.optString("name") }.joinToString(", "),
   (0 until (platforms?.length() ?: 0)).mapNotNull { platforms?.optJSONObject(it)?.optJSONObject("platform")?.optString("name") }.joinToString(", "))
 }
 suspend fun importSteam(profile: String, apiKey: String): List<Game> {
  require(apiKey.isNotBlank()) { "Добавь Steam Web API key в настройках." }
  val raw = profile.trim()
  val steamId = when {
   raw.matches(Regex("\\d{17}")) -> raw
   raw.contains("/profiles/") -> raw.substringAfter("/profiles/").substringBefore("/").takeIf { it.matches(Regex("\\d{17}")) } ?: error("Не удалось прочитать SteamID64 из ссылки.")
   raw.contains("/id/") -> {
    val vanity=raw.substringAfter("/id/").substringBefore("/")
    get("https://api.steampowered.com/ISteamUser/ResolveVanityURL/v1/?key=${URLEncoder.encode(apiKey,"UTF-8")}&vanityurl=${URLEncoder.encode(vanity,"UTF-8")}").getJSONObject("response").let {
     if (it.optInt("success") != 1) error("Профиль Steam не найден.")
     it.getString("steamid")
    }
   }
   else -> error("Вставь ссылку на профиль Steam или SteamID64.")
  }
  val json=get("https://api.steampowered.com/IPlayerService/GetOwnedGames/v1/?key=${URLEncoder.encode(apiKey,"UTF-8")}&steamid=$steamId&include_appinfo=true&include_played_free_games=true")
  val response=json.optJSONObject("response") ?: error("Steam не вернул библиотеку.")
  val games=response.optJSONArray("games") ?: error("Steam не вернул игры. Проверь публичность библиотеки.")
  return (0 until games.length()).mapNotNull { i ->
   val g=games.optJSONObject(i) ?: return@mapNotNull null
   val appid=g.optString("appid")
   Game(title=g.optString("name","Unknown game"),hours=g.optInt("playtime_forever")/60,source="steam",externalId="steam:$appid",coverUrl="https://cdn.cloudflare.steamstatic.com/steam/apps/$appid/library_600x900.jpg")
  }
 }
}
