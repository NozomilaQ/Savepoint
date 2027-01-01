package com.nozomilaq.savepoint

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.room.withTransaction
import coil.compose.AsyncImage
import com.nozomilaq.savepoint.data.*
import com.nozomilaq.savepoint.net.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

private val Night = Color(0xFFF5F2F8)
private val Night2 = Color(0xFFFCFAFF)
private val SurfaceGlass = Color(0xDFFFFFFF)
private val Violet = Color(0xFF8968C8)
private val Lilac = Color(0xFF8968C8)
private val White = Color(0xFF292238)
private val Subtle = Color(0xFF81788D)
private val Gold = Color(0xFFB17B35)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = SavepointDatabase.get(this)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.rgb(245, 242, 248)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Violet, onPrimary = Color.White, secondary = Violet, background = Night,
                surface = Night2, onSurface = White, onBackground = White,
                outline = Color(0xFF665578), error = Color(0xFFFF8299)
            )) { SavepointApp(database) }
        }
    }
}

@Composable
private fun SavepointApp(db: SavepointDatabase) {
    val context = LocalContext.current
    val games by db.games().observeAll().collectAsState(initial = emptyList())
    val characters by db.characters().observeAll().collectAsState(initial = emptyList())
    val sessions by db.sessions().observeAll().collectAsState(initial = emptyList())
    val prefs = remember { context.getSharedPreferences("savepoint_settings", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("Главная") }
    var selected by remember { mutableStateOf<Game?>(null) }
    var editingCharacter by remember { mutableStateOf<FavoriteCharacter?>(null) }
    var addingGame by remember { mutableStateOf(false) }
    var addingCharacter by remember { mutableStateOf(false) }
    var steamKey by remember { mutableStateOf(prefs.getString("steam_key", "") ?: "") }
    var steamProfile by remember { mutableStateOf(prefs.getString("steam_profile", "") ?: "") }
    var rawgKey by remember { mutableStateOf(prefs.getString("rawg_key", "") ?: "") }
    var importing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
    var catalogResults by remember { mutableStateOf<List<CatalogGame>>(emptyList()) }
    var catalogBusy by remember { mutableStateOf(false) }

    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val root = JSONObject()
                root.put("format", "savepoint-backup")
                root.put("version", 1)
                root.put("createdAt", java.time.Instant.now().toString())
                root.put("games", JSONArray().apply { db.games().getAll().forEach { put(it.toJson()) } })
                root.put("characters", JSONArray().apply { db.characters().getAll().forEach { put(it.toJson()) } })
                root.put("sessions", JSONArray().apply { db.sessions().getAll().forEach { put(it.toJson()) } })
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(root.toString(2)) }
                    ?: error("Не удалось открыть файл для записи")
            }.onSuccess { notice = "Резервная копия SAVEPOINT создана." }
                .onFailure { notice = "Ошибка резервного копирования: ${it.message}" }
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Не удалось прочитать файл")
                val root = JSONObject(text)
                require(root.optString("format") == "savepoint-backup") { "Это не резервная копия SAVEPOINT." }
                val newGames = root.optJSONArray("games").toModels { it.toGame() }
                val newCharacters = root.optJSONArray("characters").toModels { it.toCharacter() }
                val newSessions = root.optJSONArray("sessions").toModels { it.toSession() }
                db.withTransaction {
                    db.sessions().clear()
                    db.characters().clear()
                    db.games().clear()
                    db.games().insertAll(newGames)
                    db.characters().insertAll(newCharacters)
                    db.sessions().insertAll(newSessions)
                }
                "Восстановлено: ${newGames.size} игр, ${newCharacters.size} персонажей, ${newSessions.size} игровых сессий."
            }.onSuccess { notice = it }.onFailure { notice = "Не удалось восстановить копию: ${it.message}" }
        }
    }

    val done = games.count { it.status == "Пройдена" }
    val totalMinutes = games.sumOf { it.hours * 60 + it.playtimeMinutes }
    val totalHours = totalMinutes / 60
    val year = LocalDate.now().year
    val yearGames = games.filter { it.completedAt.startsWith(year.toString()) }
    val favoriteCount = games.count { it.isFavorite }

        Box(Modifier.fillMaxSize().background(SavepointVisuals.Void)) {
            SavepointAtmosphere(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = 13.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SAVEPOINT", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.1).sp)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.AutoAwesome, null, tint = Lilac, modifier = Modifier.size(19.dp))
                        }
                        Text("ТВОЯ ИГРОВАЯ ИСТОРИЯ", color = Subtle, fontSize = 9.sp, letterSpacing = 2.6.sp)
                    }
                    Surface(onClick = { tab = "Настройки" }, shape = CircleShape,
                        color = Color.White.copy(alpha = .07f), border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
                        Box(Modifier.size(43.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Settings, null, tint = Lilac, modifier = Modifier.size(21.dp))
                        }
                    }
                }
                AnimatedContent(tab, label = "main-navigation", modifier = Modifier.weight(1f)) { page ->
                    when (page) {
                        "Главная" -> HomeScreen(games, yearGames, totalHours, done,
                            onOpen = { selected = it }, onAdd = { addingGame = true },
                            onLibrary = { tab = "Игры" }, onStats = { tab = "Статистика" },
                            onCatalog = { tab = "Каталог" }, onWishlist = { tab = "Желаемое" })
                        "Игры" -> LibraryScreen(games, "Мои игры", { addingGame = true }, { selected = it })
                        "Желаемое" -> LibraryScreen(games.filter { it.status == "Хочу пройти" }, "Список желаемого", { addingGame = true }, { selected = it })
                        "Каталог" -> CatalogScreen(catalogQuery, { catalogQuery = it }, catalogResults, catalogBusy, notice,
                            search = {
                                if (catalogQuery.isNotBlank()) scope.launch {
                                    catalogBusy = true; notice = ""
                                    try { catalogResults = if (rawgKey.isNotBlank()) GameServices.searchRawg(catalogQuery, rawgKey) else GameServices.searchSteamStore(catalogQuery) }
                                    catch (e: Exception) { notice = e.message ?: "Не удалось выполнить поиск" }
                                    finally { catalogBusy = false }
                                }
                            },
                            add = { item -> scope.launch {
                                runCatching {
                                    val detail = if (item.source == "steamstore") GameServices.steamDetails(item.id) else GameServices.rawgDetails(item.id, rawgKey)
                                    val game = Game(
                                        title = detail.title, coverUrl = detail.cover, description = detail.description,
                                        genres = detail.genres, platforms = detail.platforms, releaseDate = detail.released,
                                        source = if (item.source == "steamstore") "steam" else detail.source,
                                        externalId = if (item.source == "steamstore") "steam:${item.id}" else "rawg:${item.id}",
                                        headerImageUrl = detail.headerImage, screenshotsJson = detail.screenshotsJson,
                                        moviesJson = detail.moviesJson, minimumRequirements = detail.minimumRequirements,
                                        recommendedRequirements = detail.recommendedRequirements, developers = detail.developers,
                                        publishers = detail.publishers, metacritic = detail.metacritic, website = detail.website
                                    )
                                    val exists = db.games().findExternal(game.externalId)
                                    if (exists == null) db.games().insert(game)
                                    if (exists == null) "Добавлено в библиотеку" else "Эта игра уже есть в библиотеке"
                                }.onSuccess { notice = it }.onFailure { notice = it.message ?: "Ошибка добавления" }
                            } })
                        "Персонажи" -> CharacterScreen(characters, onAdd = { editingCharacter = null; addingCharacter = true },
                            onEdit = { editingCharacter = it; addingCharacter = true },
                            onDelete = { scope.launch { db.characters().delete(it.id) } })
                        "Статистика" -> StatisticsScreen(games, sessions, year, onShare = { shareWrapped(context, games, sessions, year) })
                        "Настройки" -> SettingsScreen(
                            rawgKey, { rawgKey = it; prefs.edit().putString("rawg_key", it).apply() },
                            steamKey, { steamKey = it; prefs.edit().putString("steam_key", it).apply() },
                            steamProfile, { steamProfile = it; prefs.edit().putString("steam_profile", it).apply() },
                            importing, notice,
                            onImport = {
                                scope.launch {
                                    importing = true; notice = ""
                                    try {
                                        val imported = GameServices.importSteam(steamProfile, steamKey)
                                        var added = 0; var updated = 0
                                        imported.forEach { incoming ->
                                            val existing = db.games().findExternal(incoming.externalId)
                                            if (existing == null) { db.games().insert(incoming); added++ }
                                            else { db.games().update(existing.copy(hours = incoming.hours,
                                                coverUrl = existing.coverUrl.ifBlank { incoming.coverUrl },
                                                title = existing.title.ifBlank { incoming.title })); updated++ }
                                        }
                                        notice = "Steam синхронизирован: добавлено $added, обновлено $updated. Статусы и оценки сохранены."
                                    } catch (e: Exception) { notice = e.message ?: "Ошибка синхронизации Steam" }
                                    finally { importing = false }
                                }
                            },
                            onOpenSteam = {
                                val url = normalizeSteamUrl(steamProfile)
                                if (url != null) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                else notice = "Сначала укажи ссылку на профиль Steam."
                            },
                            onOpenSteamKey = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://steamcommunity.com/dev/apikey"))) },
                            onExport = { exportBackup.launch("SAVEPOINT-backup-${LocalDate.now()}.json") },
                            onImportBackup = { importBackup.launch(arrayOf("application/json", "text/*")) },
                            gamesCount = games.size
                        )
                        else -> HomeScreen(games, yearGames, totalHours, done, { selected = it }, { addingGame = true },
                            { tab = "Игры" }, { tab = "Статистика" }, { tab = "Каталог" }, { tab = "Желаемое" })
                    }
                }
                val navItems = listOf(
                    Triple("Главная", Icons.Default.Home, "Главная"),
                    Triple("Игры", Icons.Default.SportsEsports, "Игры"),
                    Triple("Каталог", Icons.Default.Search, "Каталог"),
                    Triple("Персонажи", Icons.Default.Favorite, "Персонажи"),
                    Triple("Статистика", Icons.Default.BarChart, "Статистика")
                )
                Surface(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
                    shape = RoundedCornerShape(29.dp), color = Color(0xEFFFFFFF),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = .92f)), shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        navItems.forEach { (label, icon, destination) ->
                            val active = tab == destination
                            Surface(onClick = { tab = destination }, shape = RoundedCornerShape(20.dp),
                                color = if (active) Color(0xFFECE5F7) else Color.Transparent) {
                                Column(Modifier.widthIn(min = 55.dp).padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(icon, null, tint = if (active) Violet else Subtle, modifier = Modifier.size(21.dp))
                                    Text(label, color = if (active) Lilac else Subtle, fontSize = 9.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

    if (addingGame) GameEditorDialog(null, onDismiss = { addingGame = false }) { game ->
        scope.launch { db.games().insert(game) }; addingGame = false
    }
    if (addingCharacter) CharacterEditorDialog(editingCharacter, games, onDismiss = { addingCharacter = false }) { character ->
        scope.launch { if (character.id == 0L) db.characters().insert(character) else db.characters().update(character) }
        addingCharacter = false
    }
    selected?.let { game ->
        GameDetailDialog(game, sessions.filter { it.gameId == game.id },
            onMetadata = { updated -> scope.launch { db.games().update(updated) }; selected = updated },
            onClose = { selected = null },
            onEdit = { updated -> scope.launch { db.games().update(updated) }; selected = null },
            onDelete = { scope.launch { db.games().delete(game.id) }; selected = null },
            onToggleFavorite = { scope.launch { db.games().update(game.copy(isFavorite = !game.isFavorite)) }; selected = game.copy(isFavorite = !game.isFavorite) },
            onAddSession = { minutes, note ->
                scope.launch {
                    db.sessions().insert(GameSession(gameId = game.id, date = LocalDate.now().toString(), minutes = minutes, note = note))
                    val current = selected ?: game
                    val updated = current.copy(playtimeMinutes = current.playtimeMinutes + minutes)
                    db.games().update(updated)
                    selected = updated
                }
            },
            onDeleteSession = { id, minutes ->
                scope.launch {
                    db.sessions().delete(id)
                    val current = selected ?: game
                    val updated = current.copy(playtimeMinutes = (current.playtimeMinutes - minutes).coerceAtLeast(0))
                    db.games().update(updated)
                    selected = updated
                }
            }
        )
    }
}

private fun normalizeSteamUrl(raw: String): String? {
    val value = raw.trim()
    if (value.isBlank()) return null
    return when {
        value.matches(Regex("\\d{17}")) -> "https://steamcommunity.com/profiles/$value"
        value.startsWith("http://") || value.startsWith("https://") -> value
        value.contains("steamcommunity.com/") -> "https://$value"
        else -> "https://steamcommunity.com/id/$value"
    }
}

private fun Game.toJson() = JSONObject().apply {
    put("id", id); put("title", title); put("status", status); put("hours", hours); put("rating", rating)
    put("review", review); put("coverUrl", coverUrl); put("description", description); put("genres", genres)
    put("platforms", platforms); put("releaseDate", releaseDate); put("startedAt", startedAt)
    put("completedAt", completedAt); put("source", source); put("externalId", externalId)
    put("isFavorite", isFavorite); put("playtimeMinutes", playtimeMinutes)
    put("headerImageUrl", headerImageUrl); put("screenshotsJson", screenshotsJson); put("moviesJson", moviesJson)
    put("minimumRequirements", minimumRequirements); put("recommendedRequirements", recommendedRequirements)
    put("developers", developers); put("publishers", publishers); put("metacritic", metacritic); put("website", website)
}
private fun FavoriteCharacter.toJson() = JSONObject().apply {
    put("id", id); put("name", name); put("gameTitle", gameTitle); put("imageUrl", imageUrl); put("note", note)
}
private fun GameSession.toJson() = JSONObject().apply {
    put("id", id); put("gameId", gameId); put("date", date); put("minutes", minutes); put("note", note)
}
private fun JSONObject.toGame() = Game(
    id = optLong("id"), title = optString("title"), status = optString("status", "Хочу пройти"),
    hours = optInt("hours"), rating = optDouble("rating"), review = optString("review"),
    coverUrl = optString("coverUrl"), description = optString("description"), genres = optString("genres"),
    platforms = optString("platforms"), releaseDate = optString("releaseDate"), startedAt = optString("startedAt"),
    completedAt = optString("completedAt"), source = optString("source", "manual"),
    externalId = optString("externalId"), isFavorite = optBoolean("isFavorite"),
    playtimeMinutes = optInt("playtimeMinutes"), headerImageUrl = optString("headerImageUrl"),
    screenshotsJson = optString("screenshotsJson", "[]"), moviesJson = optString("moviesJson", "[]"),
    minimumRequirements = optString("minimumRequirements"), recommendedRequirements = optString("recommendedRequirements"),
    developers = optString("developers"), publishers = optString("publishers"), metacritic = optInt("metacritic"),
    website = optString("website")
)
private fun JSONObject.toCharacter() = FavoriteCharacter(
    id = optLong("id"), name = optString("name"), gameTitle = optString("gameTitle"),
    imageUrl = optString("imageUrl"), note = optString("note")
)
private fun JSONObject.toSession() = GameSession(
    id = optLong("id"), gameId = optLong("gameId"), date = optString("date"),
    minutes = optInt("minutes"), note = optString("note")
)
private inline fun <T> JSONArray?.toModels(convert: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(convert) }

private fun shareWrapped(context: Context, games: List<Game>, sessions: List<GameSession>, year: Int) {
    val completed = games.filter { it.completedAt.startsWith(year.toString()) }
    val minutes = completed.sumOf { it.hours * 60 + it.playtimeMinutes }
    val rated = completed.filter { it.rating > 0 }
    val average = rated.map { it.rating }.average().takeIf { it.isFinite() } ?: 0.0
    val top = completed.filter { it.rating > 0 }.sortedByDescending { it.rating }.take(5)
    val body = buildString {
        appendLine("SAVEPOINT WRAPPED · $year")
        appendLine("Пройдено игр: ${completed.size}")
        appendLine("Время: ${minutes / 60} ч")
        appendLine("Средняя оценка: ${"%.1f".format(average)}")
        if (top.isNotEmpty()) { appendLine(); appendLine("ТОП ИГР"); top.forEachIndexed { i, g -> appendLine("${i + 1}. ${g.title} — ${"%.1f".format(g.rating)}") } }
    }
    val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, body) }
    context.startActivity(Intent.createChooser(intent, "Поделиться SAVEPOINT Wrapped"))
}

@Composable
private fun HomeScreen(games: List<Game>, yearGames: List<Game>, hours: Int, done: Int,
                       onOpen: (Game) -> Unit, onAdd: () -> Unit, onLibrary: () -> Unit,
                       onStats: () -> Unit, onCatalog: () -> Unit, onWishlist: () -> Unit) {
    val recent = games.take(6)
    val featured = games.firstOrNull { it.status == "Играю" } ?: games.firstOrNull()
    val currentYear = LocalDate.now().year
    val months = (1..12).map { m -> games.count { it.completedAt.startsWith("%04d-%02d".format(currentYear, m)) } }
    val maxMonth = (months.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ТВОЯ ИГРОВАЯ ВСЕЛЕННАЯ", color = Lilac, fontSize = 10.sp, letterSpacing = 2.8.sp, fontWeight = FontWeight.Bold)
            Text("Каждая игра\nоставляет след.", color = White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)
            Text("Собирай впечатления. Возвращайся к историям.", color = Subtle, fontSize = 13.sp)
        }
        if (featured != null) {
            Surface(onClick = { onOpen(featured) }, shape = RoundedCornerShape(30.dp), color = Night2,
                border = BorderStroke(1.dp, Color.White.copy(alpha = .12f)), shadowElevation = 16.dp) {
                Box(Modifier.fillMaxWidth().height(260.dp)) {
                    if (featured.coverUrl.isNotBlank()) AsyncImage(featured.coverUrl, featured.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x11000000), Color(0x66100819), Color(0xF00D0817)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Surface(color = Violet.copy(alpha = .9f), shape = RoundedCornerShape(50.dp)) {
                            Text(if (featured.status == "Играю") "ПРОДОЛЖИТЬ ИСТОРИЮ" else featured.status.uppercase(),
                                color = White, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                        }
                        Text(featured.title, color = White, fontSize = 25.sp, lineHeight = 29.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                        Text("${featured.platforms.ifBlank { "ТВОЯ КОЛЛЕКЦИЯ" }} · ${featured.hours + featured.playtimeMinutes / 60} ЧАСОВ",
                            color = Color(0xFFE5D9F0), fontSize = 10.sp, letterSpacing = 1.1.sp)
                    }
                    Icon(Icons.Default.ArrowForward, null, tint = White, modifier = Modifier.align(Alignment.TopEnd).padding(18.dp).size(23.dp))
                }
            }
        } else {
            Surface(onClick = onCatalog, shape = RoundedCornerShape(28.dp), color = Color(0xFFF9F7FC),
                border = BorderStroke(1.dp, Color.White.copy(alpha = .12f))) {
                Column(Modifier.fillMaxWidth().padding(23.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.SportsEsports, null, tint = Lilac, modifier = Modifier.size(35.dp))
                    Text("Твоя следующая большая история ждёт.", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("Открой каталог и добавь первую игру в свою вселенную.", color = Subtle, fontSize = 12.sp)
                    Text("ОТКРЫТЬ КАТАЛОГ  →", color = Lilac, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            EditorialStat("ИГРЫ", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f))
            EditorialStat("ПРОЙДЕНО", done.toString(), Icons.Default.CheckCircle, Modifier.weight(1f))
            EditorialStat("ЧАСЫ", hours.toString(), Icons.Default.Schedule, Modifier.weight(1f))
        }
        Surface(shape = RoundedCornerShape(28.dp), color = Color(0xDFFFFFFF),
            border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text("SAVEPOINT RECAP · $currentYear", color = Lilac, fontSize = 10.sp, letterSpacing = 2.1.sp, fontWeight = FontWeight.Bold)
                Text("Твой год.\nТвои правила.", color = White, fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold)
                Text("${yearGames.size} игр завершено за этот год", color = Subtle, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth().height(85.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                    months.forEach { count ->
                        Box(Modifier.weight(1f).height(if (count == 0) 4.dp else (12f + 70f * count / maxMonth).dp)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFE3B7FF), Color(0xFF8138D2), Color(0x334D247F)))))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ЯНВ", color = Subtle, fontSize = 9.sp); Text("ИЮН", color = Subtle, fontSize = 9.sp); Text("ДЕК", color = Subtle, fontSize = 9.sp)
                }
                TextButton(onClick = onStats, contentPadding = PaddingValues(0.dp)) {
                    Text("ОТКРЫТЬ ГОДОВОЙ ОТЧЁТ  →", color = Lilac, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ТВОЯ КОЛЛЕКЦИЯ", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onLibrary) { Text("ВСЕ ИГРЫ  →", color = Lilac, fontSize = 10.sp) }
        }
        if (recent.isEmpty()) EmptyPanel("Здесь начнётся твоя история", "Добавь игру из каталога или создай запись вручную.", "Открыть каталог", onCatalog)
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 6.dp)) {
            items(recent, key = { it.id }) { game -> MiniGameCard(game) { onOpen(game) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile("Каталог", Icons.Default.Search, onCatalog, Modifier.weight(1f))
            QuickTile("Желаемое", Icons.Default.Favorite, onWishlist, Modifier.weight(1f))
            QuickTile("Добавить", Icons.Default.Add, onAdd, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EditorialStat(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(22.dp), color = Color(0xDFFFFFFF),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = Lilac, modifier = Modifier.size(19.dp))
            Text(value, color = White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = Subtle, fontSize = 8.sp, letterSpacing = .7.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MiniGameCard(game: Game, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(19.dp), color = Color(0xDFFFFFFF),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
        Column(Modifier.width(132.dp)) {
            Box(Modifier.fillMaxWidth().height(155.dp).background(Color(0xFFE9E3F0))) {
                if (game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Default.SportsEsports, null, tint = Lilac, modifier = Modifier.align(Alignment.Center).size(34.dp))
                Box(Modifier.fillMaxWidth().height(55.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE810091E)))))
                if (game.isFavorite) Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF8DB9), modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(17.dp))
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(game.title, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                Text(game.status, color = Lilac, fontSize = 9.sp, maxLines = 1)
            }
        }
    }
}
@Composable
private fun LibraryScreen(games: List<Game>, title: String, onAdd: () -> Unit, onOpen: (Game) -> Unit) {
    var filter by remember(title) { mutableStateOf("Все") }
    var query by remember(title) { mutableStateOf("") }
    var sort by remember(title) { mutableStateOf("Недавние") }
    val filtered = games.filter { (filter == "Все" || it.status == filter) && (query.isBlank() || it.title.contains(query, true)) }
        .let { list -> when (sort) { "По оценке" -> list.sortedByDescending { it.rating }; "По времени" -> list.sortedByDescending { it.hours * 60 + it.playtimeMinutes }; else -> list } }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("ТВОЯ КОЛЛЕКЦИЯ", color = Lilac, fontSize = 9.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
                Text(title, color = White, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold)
                Text("${games.size} историй в библиотеке", color = Subtle, fontSize = 12.sp)
            }
            Surface(onClick = onAdd, shape = CircleShape, color = Violet) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = White, modifier = Modifier.size(25.dp)) }
            }
        }
        Surface(shape = RoundedCornerShape(18.dp), color = Color(0xA51E142F), border = BorderStroke(1.dp, Color.White.copy(alpha = .12f))) {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Найти игру…", color = Subtle) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Lilac) },
                shape = RoundedCornerShape(18.dp), colors = fieldColors())
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Все", "Играю", "Пройдена", "Брошена", "Хочу пройти").forEach { label ->
                val active = filter == label
                Surface(onClick = { filter = label }, shape = RoundedCornerShape(50.dp),
                    color = if (active) Violet else Color(0x99FFFFFF),
                    border = BorderStroke(1.dp, if (active) Lilac.copy(alpha = .5f) else Color.White.copy(alpha = .1f))) {
                    Text(label, color = if (active) White else Subtle, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${filtered.size} ИГР", color = Subtle, fontSize = 9.sp, letterSpacing = 1.4.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { sort = when (sort) { "Недавние" -> "По оценке"; "По оценке" -> "По времени"; else -> "Недавние" } }) {
                Icon(Icons.Default.Sort, null, tint = Lilac, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp)); Text(sort, color = Lilac, fontSize = 10.sp)
            }
        }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                EmptyPanel(if (games.isEmpty()) "Твоя библиотека ждёт первую игру" else "Ничего не найдено",
                    "Открой каталог, найди игру и добавь её в свою коллекцию.", "Добавить игру", onAdd)
            }
        } else LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 3.dp, bottom = 18.dp)) {
            items(filtered, key = { it.id }) { game -> GamePosterCard(game) { onOpen(game) } }
        }
    }
}
@Composable
private fun GamePosterCard(game: Game, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(27.dp), color = Color(0xDFFFFFFF),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .96f)), shadowElevation = 5.dp) {
        Column {
            Box(Modifier.fillMaxWidth().height(205.dp).background(Color(0xFFE9E3F0))) {
                if (game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SportsEsports, null, tint = Violet, modifier = Modifier.size(42.dp))
                }
                Box(Modifier.fillMaxWidth().height(64.dp).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x55000000)))))
                if (game.isFavorite) Surface(Modifier.align(Alignment.TopEnd).padding(10.dp), shape = CircleShape, color = Color(0xDFFFFFFF)) {
                    Icon(Icons.Default.Favorite, null, tint = Color(0xFFE17B9C), modifier = Modifier.padding(7.dp).size(15.dp))
                }
                Surface(Modifier.align(Alignment.BottomStart).padding(10.dp), color = Color(0xEFFFFFFF), shape = RoundedCornerShape(50.dp)) {
                    Text(game.status, color = Color(0xFF5C477B), fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), maxLines = 1)
                }
            }
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(game.title, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(game.platforms.ifBlank { "Моя библиотека" }, color = Subtle, fontSize = 9.sp, maxLines = 1, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                    if (game.rating > 0) Text("★ " + "%.1f".format(game.rating), color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
    }
}
@Composable
private fun GameListCard(game: Game, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = SurfaceGlass, border = BorderStroke(1.dp, Color.White.copy(alpha = .11f))) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(76.dp, 82.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFE9E3F0))) {
                if (game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Default.SportsEsports, null, tint = Lilac, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(game.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(game.releaseDate.take(4), game.genres, game.platforms).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Игровая история" },
                    color = Subtle, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${game.status} · ${game.hours + game.playtimeMinutes / 60} ч", color = Lilac, fontSize = 10.sp)
            }
            if (game.rating > 0) Text("★ ${"%.1f".format(game.rating)}", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            else Icon(Icons.Default.ChevronRight, null, tint = Subtle)
        }
    }
}

@Composable
private fun CatalogScreen(query: String, onQuery: (String) -> Unit, results: List<CatalogGame>, busy: Boolean,
                          notice: String, search: () -> Unit, add: (CatalogGame) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Column(Modifier.padding(top = 9.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("DISCOVER SOMETHING NEW", color = Lilac, fontSize = 9.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Bold)
            Text("Найди свою\nследующую игру.", color = White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Миллионы игр из Steam Store и RAWG.", color = Subtle, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlinedTextField(query, onQuery, modifier = Modifier.weight(1f), singleLine = true,
                placeholder = { Text("Название игры…", color = Subtle) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Lilac) },
                shape = RoundedCornerShape(18.dp), colors = fieldColors())
            Surface(onClick = search, shape = RoundedCornerShape(17.dp), color = Violet) {
                Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(Modifier.size(21.dp), color = White, strokeWidth = 2.dp)
                    else Icon(Icons.Default.Search, null, tint = White, modifier = Modifier.size(23.dp))
                }
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Lilac, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Lilac, trackColor = Color.White.copy(alpha = .08f))
        if (results.isEmpty() && !busy) {
            Spacer(Modifier.height(18.dp))
            EmptyPanel("Мир игр огромен", "Введи название и найди игру, которую захочется сохранить в своей истории.", "Искать игры", search)
        } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 0.dp, top = 14.dp, end = 0.dp, bottom = 15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            items(results, key = { it.source + it.id }) { item ->
                Surface(shape = RoundedCornerShape(23.dp), color = Color(0xDFFFFFFF),
                    border = BorderStroke(1.dp, Color(0x99FFFFFF)), shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(item.cover, item.title, Modifier.size(82.dp, 108.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(item.title, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(listOf(item.released.take(4), item.genres, item.platforms).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "STEAM STORE" },
                                color = Subtle, fontSize = 10.sp, maxLines = 2)
                        }
                        Surface(onClick = { add(item) }, shape = CircleShape, color = Color(0xFF8968C8)) {
                            Box(Modifier.size(37.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = White) }
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun CharacterScreen(characters: List<FavoriteCharacter>, onAdd: () -> Unit,
                            onEdit: (FavoriteCharacter) -> Unit, onDelete: (FavoriteCharacter) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.padding(top = 14.dp, bottom = 17.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("CHARACTER ARCHIVE", color = Violet, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text("Твои персонажи", color = White, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
            Text("Любимые герои из игровых миров.", color = Subtle, fontSize = 12.sp)
        }
        if (characters.isEmpty()) {
            EmptyPanel("Галерея пока пуста", "Добавляй героев из своих игр, сохраняй арты и личные заметки.", "Добавить персонажа", onAdd)
        } else {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(characters.size.toString() + " персонажей", color = Subtle, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onAdd) { Icon(Icons.Default.Add, null, tint = Violet); Text("Добавить", color = Violet) }
            }
            LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(13.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
                contentPadding = PaddingValues(bottom = 18.dp)) {
                items(characters, key = { it.id }) { c ->
                    Surface(shape = RoundedCornerShape(25.dp), color = Color(0xDFFFFFFF),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = .96f)), shadowElevation = 5.dp) {
                        Column {
                            Box(Modifier.fillMaxWidth().height(190.dp).background(Color(0xFFE9E2F0))) {
                                if (c.imageUrl.isNotBlank()) AsyncImage(c.imageUrl, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Icon(Icons.Default.Person, null, tint = Violet, modifier = Modifier.align(Alignment.Center).size(52.dp))
                                IconButton(onClick = { onDelete(c) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                    Surface(shape = CircleShape, color = Color(0xDFFFFFFF)) {
                                        Icon(Icons.Default.DeleteOutline, null, tint = Color(0xFFB85E76), modifier = Modifier.padding(7.dp).size(17.dp))
                                    }
                                }
                            }
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(c.name, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.gameTitle.ifBlank { "Игра не указана" }, color = Violet, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (c.note.isNotBlank()) Text(c.note, color = Subtle, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { onEdit(c) }, contentPadding = PaddingValues(0.dp)) { Text("Изменить", color = Violet, fontSize = 10.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun StatisticsScreen(games: List<Game>, sessions: List<GameSession>, year: Int, onShare: () -> Unit) {
    var period by remember { mutableStateOf("Год") }
    val start = if (period == "Год") "$year" else if (period == "Месяц") LocalDate.now().toString().take(7) else ""
    val scoped = if (start.isBlank()) games else games.filter { it.completedAt.startsWith(start) }
    val rated = scoped.filter { it.rating > 0 }
    val average = rated.map { it.rating }.average().takeIf { it.isFinite() } ?: 0.0
    val totalHours = scoped.sumOf { it.hours * 60 + it.playtimeMinutes } / 60
    val top = scoped.filter { it.rating > 0 }.sortedByDescending { it.rating }.take(5)
    val monthCounts = (1..12).map { m -> games.count { it.completedAt.startsWith("%04d-%02d".format(year, m)) } }
    val maxMonth = (monthCounts.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("YOUR YEAR IN GAMES", color = Lilac, fontSize = 9.sp, letterSpacing = 2.6.sp, fontWeight = FontWeight.Bold)
        Text("Твой год.\nТвоя история.", color = White, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Месяц", "Год", "Всё время").forEach { item ->
                val active = period == item
                Surface(onClick = { period = item }, shape = RoundedCornerShape(50.dp),
                    color = if (active) Violet else Color(0x99FFFFFF), border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
                    Text(item, color = if (active) White else Subtle, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
        }
        Surface(shape = RoundedCornerShape(30.dp), color = Color(0xDFFFFFFF),
            border = BorderStroke(1.dp, Color.White.copy(alpha = .13f))) {
            Column(Modifier.fillMaxWidth().padding(21.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("SAVEPOINT RECAP · $year", color = Lilac, fontSize = 9.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text(scoped.size.toString(), color = White, fontSize = 76.sp, lineHeight = 78.sp, fontWeight = FontWeight.Black)
                Text("ИГР В ТВОЕЙ ИСТОРИИ", color = Subtle, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    EditorialStat("ЧАСОВ", totalHours.toString(), Icons.Default.Schedule, Modifier.weight(1f))
                    EditorialStat("СРЕДНЯЯ ОЦЕНКА", "%.1f".format(average), Icons.Default.Star, Modifier.weight(1f))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            EditorialStat("ВСЕГО ИГР", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f))
            EditorialStat("ПРОЙДЕНО", games.count { it.status == "Пройдена" }.toString(), Icons.Default.EmojiEvents, Modifier.weight(1f))
            EditorialStat("СЕССИЙ", sessions.size.toString(), Icons.Default.History, Modifier.weight(1f))
        }
        Surface(shape = RoundedCornerShape(26.dp), color = Color(0xDFFFFFFF), border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Игровая активность", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Завершённые игры по месяцам", color = Subtle, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    monthCounts.forEach { count ->
                        Box(Modifier.weight(1f).height(if (count == 0) 4.dp else (12f + 98f * count / maxMonth).dp)
                            .clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFE3B7FF), Color(0xFF8138D2)))))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ЯНВ", color = Subtle, fontSize = 9.sp); Text("ИЮН", color = Subtle, fontSize = 9.sp); Text("ДЕК", color = Subtle, fontSize = 9.sp)
                }
            }
        }
        Surface(shape = RoundedCornerShape(26.dp), color = Color(0xDFFFFFFF), border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Твои лучшие игры", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (top.isEmpty()) Text("Добавляй оценки — здесь появится твой личный рейтинг.", color = Subtle, fontSize = 11.sp)
                top.forEachIndexed { i, g ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("%02d".format(i + 1), color = Lilac, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        AsyncImage(g.coverUrl, g.title, Modifier.size(45.dp, 52.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Text(g.title, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${g.hours + g.playtimeMinutes / 60} ч · ${g.status}", color = Subtle, fontSize = 9.sp)
                        }
                        Text("★ ${"%.1f".format(g.rating)}", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        Button(onClick = onShare, modifier = Modifier.fillMaxWidth().height(55.dp), shape = RoundedCornerShape(17.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
            Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("Поделиться игровым годом", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
    }
}
@Composable
private fun SettingsScreen(rawg: String, onRawg: (String) -> Unit, steam: String, onSteam: (String) -> Unit,
                           profile: String, onProfile: (String) -> Unit, importing: Boolean, notice: String,
                           onImport: () -> Unit, onOpenSteam: () -> Unit, onExport: () -> Unit,
                           onImportBackup: () -> Unit, onOpenSteamKey: () -> Unit, gamesCount: Int) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Text("YOUR SPACE", color = Lilac, fontSize = 9.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
        Text("Настройки", color = White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Text("Аккаунты, источники данных и безопасность коллекции.", color = Subtle, fontSize = 12.sp)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SportsEsports, null, tint = Lilac, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Steam", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Синхронизация игровой библиотеки", color = Subtle, fontSize = 10.sp)
                    }
                    Surface(color = Color(0xFF3A2853), shape = RoundedCornerShape(50.dp)) {
                        Text("API", color = Lilac, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                OutlinedTextField(profile, onProfile, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Ссылка или имя профиля Steam") }, placeholder = { Text("steamcommunity.com/id/...") }, colors = fieldColors())
                OutlinedTextField(steam, onSteam, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Steam Web API key") }, colors = fieldColors())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenSteam, modifier = Modifier.weight(1f).height(49.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(5.dp)); Text("Профиль")
                    }
                    Button(onClick = onImport, enabled = !importing && steam.isNotBlank() && profile.isNotBlank(),
                        modifier = Modifier.weight(1.35f).height(49.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                        if (importing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = White)
                        else Icon(Icons.Default.Sync, null)
                        Spacer(Modifier.width(6.dp)); Text(if (importing) "Синхронизация" else "Синхронизировать", fontSize = 11.sp)
                    }
                }
                Text("Пароль Steam не запрашивается. Импорт использует официальный Web API и публичный список игр.", color = Subtle, fontSize = 10.sp, lineHeight = 15.sp)
                TextButton(onClick = onOpenSteamKey, contentPadding = PaddingValues(0.dp)) { Text("Получить Steam Web API key  ↗", color = Lilac, fontSize = 10.sp) }
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Explore, null, tint = Lilac)
                    Spacer(Modifier.width(9.dp)); Text("Каталог RAWG", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Text("Расширенные описания, жанры и метаданные. Steam Store работает без ключа.", color = Subtle, fontSize = 11.sp)
                OutlinedTextField(rawg, onRawg, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("RAWG API key (необязательно)") }, colors = fieldColors())
                Text("rawg.io/apidocs", color = Lilac, fontSize = 10.sp)
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Backup, null, tint = Lilac)
                    Spacer(Modifier.width(9.dp)); Text("Резервная копия", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Text("Сохраняет игры, оценки, отзывы, персонажей и игровые сессии в один JSON-файл.", color = Subtle, fontSize = 11.sp, lineHeight = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExport, modifier = Modifier.weight(1f).height(49.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                        Icon(Icons.Default.FileDownload, null); Spacer(Modifier.width(5.dp)); Text("Экспорт", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f).height(49.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Restore, null); Spacer(Modifier.width(5.dp)); Text("Импорт", fontSize = 11.sp)
                    }
                }
                Text("Восстановление заменяет текущую локальную библиотеку содержимым файла.", color = Color(0xFFFFC58A), fontSize = 10.sp)
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Lilac, fontSize = 11.sp, lineHeight = 16.sp)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("SAVEPOINT 1.5.2", color = White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("$gamesCount игр · Android 12+ · Steam · RAWG · Wrapped", color = Subtle, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
@Composable
private fun GameEditorDialog(game: Game?, onDismiss: () -> Unit, onSave: (Game) -> Unit) {
    var title by remember(game?.id) { mutableStateOf(game?.title.orEmpty()) }
    var status by remember(game?.id) { mutableStateOf(game?.status ?: "Хочу пройти") }
    var hours by remember(game?.id) { mutableStateOf(game?.hours?.toString() ?: "0") }
    var rating by remember(game?.id) { mutableStateOf(game?.rating?.toString() ?: "0") }
    var review by remember(game?.id) { mutableStateOf(game?.review.orEmpty()) }
    var cover by remember(game?.id) { mutableStateOf(game?.coverUrl.orEmpty()) }
    var platform by remember(game?.id) { mutableStateOf(game?.platforms.orEmpty()) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.94f).fillMaxHeight(.94f), shape = RoundedCornerShape(29.dp),
            color = Color(0xFFF9F7FC), border = BorderStroke(1.dp, Color.White.copy(alpha = .14f)), shadowElevation = 24.dp) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 19.dp, end = 12.dp, top = 14.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (game == null) "НОВАЯ ГЛАВА" else "ИЗМЕНИТЬ ЗАПИСЬ", color = Lilac, fontSize = 9.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                        Text(if (game == null) "Добавить игру" else "Твоя игра", color = White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, null, tint = Subtle) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    if (cover.isNotBlank()) {
                        AsyncImage(cover, title, Modifier.fillMaxWidth().height(145.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
                    }
                    OutlinedTextField(title, { title = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Название игры") }, colors = fieldColors(), shape = RoundedCornerShape(15.dp))
                    OutlinedTextField(cover, { cover = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("URL обложки") }, colors = fieldColors(), shape = RoundedCornerShape(15.dp))
                    OutlinedTextField(platform, { platform = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Платформа") }, colors = fieldColors(), shape = RoundedCornerShape(15.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("СТАТУС ИГРЫ", color = Lilac, fontSize = 9.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf("Играю", "Пройдена", "Брошена", "Хочу пройти").chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    pair.forEach { label ->
                                        val active = status == label
                                        Surface(onClick = { status = label }, modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(13.dp), color = if (active) Color(0xFF8968C8) else Color(0xFF241A35),
                                            border = BorderStroke(1.dp, if (active) Lilac.copy(alpha = .55f) else Color.White.copy(alpha = .1f))) {
                                            Text(label, color = if (active) White else Subtle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        OutlinedTextField(hours, { hours = it.filter(Char::isDigit) }, modifier = Modifier.weight(1f),
                            label = { Text("Часы") }, colors = fieldColors(), shape = RoundedCornerShape(15.dp), singleLine = true)
                        OutlinedTextField(rating, { rating = it.filter { c -> c.isDigit() || c == '.' || c == ',' } }, modifier = Modifier.weight(1f),
                            label = { Text("Оценка 0–10") }, colors = fieldColors(), shape = RoundedCornerShape(15.dp), singleLine = true)
                    }
                    OutlinedTextField(review, { review = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Личный отзыв") }, minLines = 4, colors = fieldColors(), shape = RoundedCornerShape(15.dp))
                    Spacer(Modifier.height(6.dp))
                }
                Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(15.dp)) { Text("Отмена", color = Subtle) }
                    Button(onClick = {
                        val completed = if (status == "Пройдена" && game?.completedAt.isNullOrBlank()) LocalDate.now().toString() else game?.completedAt.orEmpty()
                        onSave((game ?: Game(title = title.trim())).copy(
                            title = title.trim(), status = status, hours = hours.toIntOrNull() ?: 0,
                            rating = (rating.replace(',', '.').toDoubleOrNull() ?: 0.0).coerceIn(0.0, 10.0),
                            review = review, coverUrl = cover.trim(), platforms = platform.trim(),
                            completedAt = completed,
                            startedAt = if (status == "Играю" && game?.startedAt.isNullOrBlank()) LocalDate.now().toString() else game?.startedAt.orEmpty()
                        ))
                    }, enabled = title.isNotBlank(), modifier = Modifier.weight(1.2f).height(50.dp),
                        shape = RoundedCornerShape(15.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                        Text("Сохранить", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
@Composable
private fun GameDetailDialog(game: Game, sessions: List<GameSession>, onMetadata: (Game) -> Unit, onClose: () -> Unit,
                             onEdit: (Game) -> Unit, onDelete: () -> Unit, onToggleFavorite: () -> Unit,
                             onAddSession: (Int, String) -> Unit, onDeleteSession: (Long, Int) -> Unit) {
    var edit by remember(game.id) { mutableStateOf(false) }
    var addSession by remember(game.id) { mutableStateOf(false) }
    var loadingStore by remember(game.id) { mutableStateOf(false) }
    var storeAttempted by remember(game.id) { mutableStateOf(false) }
    var storeError by remember(game.id) { mutableStateOf("") }
    val context = LocalContext.current
    val totalMinutes = game.hours * 60 + game.playtimeMinutes
    LaunchedEffect(game.externalId, game.screenshotsJson) {
        val appId = game.externalId.substringAfter(":")
        if ((game.source == "steam" || game.source == "steamstore") &&
            appId.matches(Regex("\\d+")) && game.screenshotsJson == "[]" && !storeAttempted) {
            storeAttempted = true
            loadingStore = true
            runCatching { GameServices.steamDetails(appId) }
                .onSuccess { detail ->
                    onMetadata(game.copy(
                        coverUrl = detail.cover.ifBlank { game.coverUrl }, headerImageUrl = detail.headerImage,
                        description = detail.description, genres = detail.genres, platforms = detail.platforms,
                        releaseDate = detail.released, screenshotsJson = detail.screenshotsJson, moviesJson = detail.moviesJson,
                        minimumRequirements = detail.minimumRequirements, recommendedRequirements = detail.recommendedRequirements,
                        developers = detail.developers, publishers = detail.publishers, metacritic = detail.metacritic, website = detail.website
                    ))
                }
                .onFailure { storeError = it.message ?: "Не удалось загрузить данные Steam" }
            loadingStore = false
        }
    }
    val screenshots = remember(game.screenshotsJson) {
        runCatching {
            val array = JSONArray(game.screenshotsJson)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }
    val movies = remember(game.moviesJson) {
        runCatching {
            val array = JSONArray(game.moviesJson)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { it.optString("url") to it.optString("thumbnail") }
                    ?.takeIf { it.first.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.97f), shape = RoundedCornerShape(30.dp),
            color = Color(0xFF100D1C), border = BorderStroke(1.dp, Color(0x667F68A8)), shadowElevation = 28.dp) {
            Column {
                Box(Modifier.fillMaxWidth().height(300.dp).background(Color(0xFF211735))) {
                    val hero = game.headerImageUrl.ifBlank { game.coverUrl }
                    if (hero.isNotBlank()) AsyncImage(hero, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x2205000B), Color(0x55080012), Color(0xFF100D1C)))))
                    Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Surface(onClick = onClose, shape = CircleShape, color = Color(0x990A0813), border = BorderStroke(1.dp, Color.White.copy(alpha = .16f))) {
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.ArrowBack, null, tint = White) }
                        }
                        Surface(onClick = onToggleFavorite, shape = CircleShape, color = Color(0x990A0813), border = BorderStroke(1.dp, Color.White.copy(alpha = .16f))) {
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                Icon(if (game.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                                    tint = if (game.isFavorite) Color(0xFFFF8DB9) else White)
                            }
                        }
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(game.platforms.ifBlank { "SAVEPOINT LIBRARY" }.uppercase(), color = Lilac, fontSize = 9.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                        Text(game.title, color = White, fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold)
                        Text(listOf(game.releaseDate, game.genres).filter { it.isNotBlank() }.joinToString("  ·  "),
                            color = Color(0xFFE0D2EE), fontSize = 11.sp, maxLines = 2)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 17.dp),
                    verticalArrangement = Arrangement.spacedBy(19.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        InfoPill(game.status, Icons.Default.Bookmark)
                        InfoPill("${totalMinutes / 60} ч ${totalMinutes % 60} мин", Icons.Default.Schedule)
                        if (game.rating > 0) InfoPill("★ ${"%.1f".format(game.rating)}", Icons.Default.Star)
                        if (game.metacritic > 0) InfoPill("METASCORE ${game.metacritic}", Icons.Default.Grade)
                    }
                    if (loadingStore) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Lilac, strokeWidth = 2.dp)
                        Text("Загружаем описание, галерею и характеристики Steam…", color = Subtle, fontSize = 11.sp)
                    }
                    if (storeError.isNotBlank()) Text(storeError, color = Color(0xFFFFA9B7), fontSize = 11.sp)
                    if (game.description.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("ОБ ИГРЕ", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                            Text(game.description.take(6000), color = Color(0xFFE1D9ED), fontSize = 13.sp, lineHeight = 20.sp)
                        }
                    }
                    if (game.developers.isNotBlank() || game.publishers.isNotBlank() || game.website.isNotBlank()) {
                        GlassPanel(Modifier.fillMaxWidth()) {
                            Text("ИЗДАТЕЛЬ И РАЗРАБОТЧИК", color = Lilac, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                            if (game.developers.isNotBlank()) Text("Разработчик  ·  ${game.developers}", color = White, fontSize = 12.sp)
                            if (game.publishers.isNotBlank()) Text("Издатель  ·  ${game.publishers}", color = Subtle, fontSize = 12.sp)
                            if (game.website.isNotBlank()) TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(game.website))) } }) {
                                Text("Официальный сайт  ↗", color = Lilac)
                            }
                        }
                    }
                    if (screenshots.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("СКРИНШОТЫ", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                                Spacer(Modifier.weight(1f))
                                Text("${screenshots.size} кадров", color = Subtle, fontSize = 10.sp)
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(screenshots) { url ->
                                    Surface(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                                        shape = RoundedCornerShape(15.dp), color = Color(0xFF211A30)) {
                                        AsyncImage(url, "Скриншот ${game.title}", Modifier.size(230.dp, 130.dp), contentScale = ContentScale.Crop)
                                    }
                                }
                            }
                        }
                    }
                    if (movies.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("ТРЕЙЛЕРЫ И ВИДЕО", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(movies) { movie ->
                                    Surface(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(movie.first))) } },
                                        shape = RoundedCornerShape(15.dp), color = Color(0xFF211A30)) {
                                        Box(Modifier.size(230.dp, 130.dp)) {
                                            if (movie.second.isNotBlank()) AsyncImage(movie.second, "Трейлер ${game.title}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                            Box(Modifier.fillMaxSize().background(Color(0x55070010)))
                                            Icon(Icons.Default.PlayCircleFilled, null, tint = White, modifier = Modifier.align(Alignment.Center).size(48.dp))
                                        }
                                    }
                                }
                            }
                            Text("Видео открывается во внешнем проигрывателе.", color = Subtle, fontSize = 9.sp)
                        }
                    }
                    if (game.minimumRequirements.isNotBlank() || game.recommendedRequirements.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("СИСТЕМНЫЕ ТРЕБОВАНИЯ · PC", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            if (game.minimumRequirements.isNotBlank()) GlassPanel(Modifier.fillMaxWidth()) {
                                Text("МИНИМАЛЬНЫЕ", color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(game.minimumRequirements.take(2200), color = Subtle, fontSize = 11.sp, lineHeight = 17.sp)
                            }
                            if (game.recommendedRequirements.isNotBlank()) GlassPanel(Modifier.fillMaxWidth()) {
                                Text("РЕКОМЕНДУЕМЫЕ", color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(game.recommendedRequirements.take(2200), color = Subtle, fontSize = 11.sp, lineHeight = 17.sp)
                            }
                        }
                    }
                    if (game.review.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("ТВОИ ВПЕЧАТЛЕНИЯ", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                            GlassPanel(Modifier.fillMaxWidth()) { Text(game.review, color = White, fontSize = 12.sp, lineHeight = 18.sp) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Игровые сессии", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${sessions.size} записей в дневнике", color = Subtle, fontSize = 10.sp)
                        }
                        Button(onClick = { addSession = true }, shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Violet), contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp)) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text("Записать", fontSize = 11.sp)
                        }
                    }
                    if (sessions.isEmpty()) Text("Пока нет записей. Добавляй игровые сессии — они сохранятся в истории.", color = Subtle, fontSize = 11.sp, lineHeight = 17.sp)
                    else sessions.forEach { session ->
                        GlassPanel(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(session.date, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${session.minutes} минут${if (session.note.isNotBlank()) " · ${session.note}" else ""}", color = Subtle, fontSize = 10.sp)
                                }
                                IconButton(onClick = { onDeleteSession(session.id, session.minutes) }) {
                                    Icon(Icons.Default.DeleteOutline, null, tint = Subtle)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFFF8B9F), fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = { edit = true }) { Text("Изменить", color = Lilac, fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = onClose) { Text("Закрыть", color = Subtle, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
    if (edit) GameEditorDialog(game, { edit = false }) { onEdit(it); edit = false }
    if (addSession) SessionEditorDialog({ addSession = false }) { mins, note -> onAddSession(mins, note); addSession = false }
}
@Composable
private fun SessionEditorDialog(onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var minutes by remember { mutableStateOf("60") }
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFFF9F7FC),
        title = { Text("Новая игровая сессия", color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit) }, label = { Text("Длительность, минут") }, colors = fieldColors())
                OutlinedTextField(note, { note = it }, label = { Text("Заметка о сессии") }, minLines = 2, colors = fieldColors())
            }
        },
        confirmButton = { TextButton(enabled = (minutes.toIntOrNull() ?: 0) > 0, onClick = { onSave(minutes.toInt(), note) }) { Text("Добавить", color = Lilac) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Subtle) } })
}

@Composable
private fun CharacterEditorDialog(character: FavoriteCharacter?, games: List<Game>, onDismiss: () -> Unit,
                                  onSave: (FavoriteCharacter) -> Unit) {
    var name by remember(character?.id) { mutableStateOf(character?.name.orEmpty()) }
    var game by remember(character?.id) { mutableStateOf(character?.gameTitle.orEmpty()) }
    var image by remember(character?.id) { mutableStateOf(character?.imageUrl.orEmpty()) }
    var note by remember(character?.id) { mutableStateOf(character?.note.orEmpty()) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFFF9F7FC),
        title = { Text(if (character == null) "Любимый персонаж" else "Изменить персонажа", color = White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Имя персонажа") }, colors = fieldColors())
                OutlinedTextField(game, { game = it }, label = { Text("Игра") }, colors = fieldColors())
                if (games.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    games.take(8).forEach { FilterChip(selected = game == it.title, onClick = { game = it.title }, label = { Text(it.title, fontSize = 10.sp) }) }
                }
                OutlinedTextField(image, { image = it }, label = { Text("URL изображения") }, colors = fieldColors())
                OutlinedTextField(note, { note = it }, label = { Text("Личная заметка") }, minLines = 2, colors = fieldColors())
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
            onSave(FavoriteCharacter(id = character?.id ?: 0, name = name.trim(), gameTitle = game.trim(), imageUrl = image.trim(), note = note.trim()))
        }) { Text("Сохранить", color = Lilac) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Subtle) } })
}

@Composable
private fun GlassPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier, shape = RoundedCornerShape(26.dp), color = Color(0xDFFFFFFF),
        border = BorderStroke(1.dp, Color(0x99FFFFFF)), shadowElevation = 12.dp) {
        Column(content = content)
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    GlassPanel(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, tint = Lilac, modifier = Modifier.size(22.dp))
            Text(value, color = White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = Subtle, fontSize = 8.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier.height(91.dp), shape = RoundedCornerShape(17.dp),
        color = Color(0xDFFFFFFF), border = BorderStroke(1.dp, Color.White.copy(alpha = .11f))) {
        Column(Modifier.fillMaxSize().padding(7.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = Lilac, modifier = Modifier.size(23.dp))
            Spacer(Modifier.height(7.dp))
            Text(label, color = White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyPanel(title: String, description: String, action: String, onClick: () -> Unit) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 27.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(65.dp).clip(CircleShape).background(Color(0xFFECE5F7).copy(alpha = .3f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AutoAwesome, null, tint = Lilac, modifier = Modifier.size(30.dp))
            }
            Text(title, color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(description, color = Subtle, fontSize = 11.sp, lineHeight = 16.sp)
            Button(onClick = onClick, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                Text(action, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun InfoPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(color = Color(0xFF39264F), shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Lilac, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(text, color = White, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Lilac, unfocusedBorderColor = Color.White.copy(alpha = .2f),
    focusedTextColor = White, unfocusedTextColor = White, cursorColor = Lilac,
    focusedLabelColor = Lilac, unfocusedLabelColor = Subtle,
    focusedPlaceholderColor = Subtle, unfocusedPlaceholderColor = Subtle
)

@Composable
private fun FlowRowCompat(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
}
