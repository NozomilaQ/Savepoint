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

private val Night = Color(0xFF10091E)
private val Night2 = Color(0xFF1A1030)
private val SurfaceGlass = Color(0xD9271B40)
private val Violet = Color(0xFF9B55F5)
private val Lilac = Color(0xFFD8B5FF)
private val White = Color(0xFFFFF9FF)
private val Subtle = Color(0xFFB8A9CC)
private val Gold = Color(0xFFFFD18B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = SavepointDatabase.get(this)
        window.statusBarColor = android.graphics.Color.rgb(16, 9, 30)
        window.navigationBarColor = android.graphics.Color.rgb(16, 9, 30)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Lilac, onPrimary = Night, secondary = Violet, background = Night,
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

    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Night, Color(0xFF21133A), Night)))) {
        Box(Modifier.size(300.dp).offset((-150).dp, (-120).dp).blur(100.dp).background(Color(0x665E2498), CircleShape))
        Box(Modifier.size(260.dp).align(Alignment.BottomEnd).offset(120.dp, 80.dp).blur(100.dp).background(Color(0x554D2588), CircleShape))
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = 13.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("SAVEPOINT ✦", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = (-.8).sp)
                    Text("ТВОЯ ИГРОВАЯ ИСТОРИЯ", color = Subtle, fontSize = 9.sp, letterSpacing = 2.8.sp)
                }
                IconButton(onClick = { tab = "Настройки" }) {
                    Icon(Icons.Default.Settings, null, tint = Lilac, modifier = Modifier.size(25.dp))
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
                                try {
                                    catalogResults = if (rawgKey.isNotBlank()) GameServices.searchRawg(catalogQuery, rawgKey)
                                    else GameServices.searchSteamStore(catalogQuery)
                                } catch (e: Exception) { notice = e.message ?: "Не удалось выполнить поиск" }
                                finally { catalogBusy = false }
                            }
                        },
                        add = { item -> scope.launch {
                            runCatching {
                                val game = if (item.source == "steamstore") {
                                    Game(title = item.title, coverUrl = item.cover, platforms = "Steam", source = "steamstore", externalId = "steamstore:${item.id}")
                                } else {
                                    val detail = GameServices.rawgDetails(item.id, rawgKey)
                                    Game(title = detail.title, coverUrl = detail.cover, description = detail.description,
                                        genres = detail.genres, platforms = detail.platforms, releaseDate = detail.released,
                                        source = "rawg", externalId = "rawg:${item.id}")
                                }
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
                                        else {
                                            db.games().update(existing.copy(
                                                hours = incoming.hours,
                                                coverUrl = existing.coverUrl.ifBlank { incoming.coverUrl },
                                                title = existing.title.ifBlank { incoming.title }
                                            ))
                                            updated++
                                        }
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
            NavigationBar(containerColor = Color(0xF0140D24), tonalElevation = 0.dp) {
                val items = listOf("Главная" to Icons.Default.Home, "Игры" to Icons.Default.SportsEsports,
                    "Каталог" to Icons.Default.Search, "Персонажи" to Icons.Default.Favorite, "Статистика" to Icons.Default.BarChart)
                items.forEach { (label, icon) ->
                    NavigationBarItem(selected = tab == label, onClick = { tab = label },
                        icon = { Icon(icon, null) }, label = { Text(label, fontSize = 9.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = White, selectedTextColor = Lilac,
                            indicatorColor = Violet.copy(alpha = .35f),
                            unselectedIconColor = Subtle, unselectedTextColor = Subtle
                        ))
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
    playtimeMinutes = optInt("playtimeMinutes")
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
    val recent = games.take(5)
    val currentYear = LocalDate.now().year
    val months = (1..12).map { m -> games.count { it.completedAt.startsWith("%04d-%02d".format(currentYear, m)) } }
    val maxMonth = (months.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)) {
        GlassPanel(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(19.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(62.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFD7A5FF), Color(0xFF7135C7)))),
                    contentAlignment = Alignment.Center) { Icon(Icons.Default.SportsEsports, null, tint = White, modifier = Modifier.size(31.dp)) }
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Твоя игровая вселенная", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Каждая игра — часть твоей истории.", color = Subtle, fontSize = 11.sp)
                }
                Icon(Icons.Default.AutoAwesome, null, tint = Lilac)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            StatTile("ИГР В БИБЛИОТЕКЕ", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f))
            StatTile("ПРОЙДЕНО", done.toString(), Icons.Default.CheckCircle, Modifier.weight(1f))
            StatTile("ЧАСОВ", hours.toString(), Icons.Default.Schedule, Modifier.weight(1f))
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("ТВОЯ ИСТОРИЯ · $currentYear", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Каждая игра —\nотдельная глава.", color = White, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
                Text("${yearGames.size} игр завершено в этом году", color = Subtle, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth().height(104.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    months.forEach { count ->
                        val height = if (count == 0) 5.dp else (14f + 82f * count / maxMonth).dp
                        Box(Modifier.weight(1f).height(height).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFD49AFF), Color(0xFF7435C4), Color(0x66552A91)))))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ЯНВ", color = Subtle, fontSize = 9.sp); Text("ИЮН", color = Subtle, fontSize = 9.sp); Text("ДЕК", color = Subtle, fontSize = 9.sp)
                }
                TextButton(onClick = onStats) { Text("Открыть годовой отчёт  →", color = Lilac, fontWeight = FontWeight.Bold) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Быстрый доступ", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickTile("Мои игры", Icons.Default.SportsEsports, onLibrary, Modifier.weight(1f))
                QuickTile("Каталог", Icons.Default.Search, onCatalog, Modifier.weight(1f))
                QuickTile("Желаемое", Icons.Default.Favorite, onWishlist, Modifier.weight(1f))
                QuickTile("Отчёт", Icons.Default.BarChart, onStats, Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Недавно в библиотеке", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onLibrary, contentPadding = PaddingValues(0.dp)) { Text("ВСЕ ИГРЫ →", color = Lilac, fontSize = 10.sp) }
        }
        if (recent.isEmpty()) EmptyPanel("Твоя история начинается здесь", "Найди игру в каталоге или добавь её вручную.", "Добавить игру", onAdd)
        else recent.forEach { GameListCard(it, onClick = { onOpen(it) }) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LibraryScreen(games: List<Game>, title: String, onAdd: () -> Unit, onOpen: (Game) -> Unit) {
    var filter by remember(title) { mutableStateOf("Все") }
    var query by remember(title) { mutableStateOf("") }
    var sort by remember(title) { mutableStateOf("Недавние") }
    val filtered = games.filter { (filter == "Все" || it.status == filter) && (query.isBlank() || it.title.contains(query, true)) }
        .let { list -> if (sort == "По оценке") list.sortedByDescending { it.rating } else if (sort == "По времени") list.sortedByDescending { it.hours * 60 + it.playtimeMinutes } else list }
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Row(Modifier.padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("${games.size} игр в коллекции", color = Subtle, fontSize = 11.sp)
            }
            IconButton(onClick = onAdd) { Icon(Icons.Default.Add, null, tint = Lilac, modifier = Modifier.size(29.dp)) }
        }
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Найти игру в библиотеке…", color = Subtle) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Lilac) }, shape = RoundedCornerShape(17.dp),
            colors = fieldColors())
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Все", "Играю", "Пройдена", "Брошена", "Хочу пройти").forEach { label ->
                FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label, fontSize = 11.sp) },
                    shape = RoundedCornerShape(13.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Violet, selectedLabelColor = White))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${filtered.size} результатов", color = Subtle, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { sort = when (sort) { "Недавние" -> "По оценке"; "По оценке" -> "По времени"; else -> "Недавние" } }) {
                Icon(Icons.Default.Sort, null, tint = Lilac, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                Text(sort, color = Lilac, fontSize = 10.sp)
            }
        }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                EmptyPanel(if (games.isEmpty()) "Библиотека пока пуста" else "Ничего не найдено",
                    "Добавь игру вручную или найди её в онлайн-каталоге.", "Добавить игру", onAdd)
            }
        } else LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(11.dp), horizontalArrangement = Arrangement.spacedBy(11.dp),
            contentPadding = PaddingValues(top = 5.dp, bottom = 18.dp)) {
            items(filtered, key = { it.id }) { game -> GamePosterCard(game) { onOpen(game) } }
        }
    }
}

@Composable
private fun GamePosterCard(game: Game, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(19.dp), color = SurfaceGlass,
        border = BorderStroke(1.dp, Color.White.copy(alpha = .12f)), shadowElevation = 5.dp) {
        Column {
            Box(Modifier.fillMaxWidth().height(166.dp).background(Brush.linearGradient(listOf(Color(0xFF56377B), Color(0xFF211630))))) {
                if (game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SportsEsports, null, tint = Lilac.copy(alpha = .8f), modifier = Modifier.size(44.dp))
                }
                Box(Modifier.fillMaxWidth().height(78.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE810091E)))))
                if (game.isFavorite) Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF83B8), modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
                Surface(Modifier.align(Alignment.BottomStart).padding(9.dp), color = Violet.copy(alpha = .85f), shape = RoundedCornerShape(8.dp)) {
                    Text(game.status, color = White, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), maxLines = 1)
                }
            }
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(game.title, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${game.hours + game.playtimeMinutes / 60} ч", color = Subtle, fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    if (game.rating > 0) Text("★ ${"%.1f".format(game.rating)}", color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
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
            Box(Modifier.size(76.dp, 82.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF392650))) {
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
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Text("Открой следующую историю", color = White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp))
        Text("Поиск по Steam Store или расширенному каталогу RAWG", color = Subtle, fontSize = 11.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, onQuery, modifier = Modifier.weight(1f), singleLine = true,
                placeholder = { Text("Название игры…", color = Subtle) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Lilac) },
                shape = RoundedCornerShape(17.dp), colors = fieldColors())
            Button(onClick = search, enabled = !busy && query.isNotBlank(), shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Violet), modifier = Modifier.height(55.dp)) {
                Icon(Icons.Default.Search, null)
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Lilac, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Lilac, trackColor = Color.White.copy(alpha = .08f))
        if (results.isEmpty() && !busy) {
            Spacer(Modifier.height(18.dp))
            EmptyPanel("Библиотека игр начинается здесь", "Ищи игру по названию. Добавляй её в коллекцию вместе с обложкой и метаданными.", "Найти игры", search)
        } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(results, key = { it.source + it.id }) { item ->
                Surface(shape = RoundedCornerShape(17.dp), color = SurfaceGlass, border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(item.cover, item.title, Modifier.size(86.dp, 68.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, color = White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOf(item.released.take(4), item.genres, item.platforms).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Steam Store" },
                                color = Subtle, fontSize = 9.sp, maxLines = 2)
                        }
                        IconButton(onClick = { add(item) }) { Icon(Icons.Default.AddCircle, null, tint = Lilac, modifier = Modifier.size(27.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CharacterScreen(characters: List<FavoriteCharacter>, onAdd: () -> Unit,
                            onEdit: (FavoriteCharacter) -> Unit, onDelete: (FavoriteCharacter) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Row(Modifier.padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Любимые персонажи", color = White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("Герои, которых не забыть · ${characters.size}", color = Subtle, fontSize = 11.sp)
            }
            IconButton(onClick = onAdd) { Icon(Icons.Default.Add, null, tint = Lilac, modifier = Modifier.size(28.dp)) }
        }
        if (characters.isEmpty()) EmptyPanel("Здесь будут твои герои", "Собирай персонажей из любимых игр, добавляй арты и личные заметки.", "Добавить персонажа", onAdd)
        else LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(11.dp), horizontalArrangement = Arrangement.spacedBy(11.dp),
            contentPadding = PaddingValues(bottom = 18.dp)) {
            items(characters, key = { it.id }) { c ->
                Surface(shape = RoundedCornerShape(18.dp), color = SurfaceGlass, border = BorderStroke(1.dp, Color.White.copy(alpha = .1f))) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(174.dp).background(Color(0xFF33234B))) {
                            if (c.imageUrl.isNotBlank()) AsyncImage(c.imageUrl, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Default.Person, null, tint = Lilac, modifier = Modifier.align(Alignment.Center).size(58.dp))
                        }
                        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(c.name, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(c.gameTitle.ifBlank { "Игра не указана" }, color = Lilac, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (c.note.isNotBlank()) Text(c.note, color = Subtle, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row {
                                TextButton(onClick = { onEdit(c) }, contentPadding = PaddingValues(0.dp)) { Text("Изменить", color = Lilac, fontSize = 10.sp) }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { onDelete(c) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.DeleteOutline, null, tint = Subtle, modifier = Modifier.size(17.dp)) }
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 17.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Text("Твой год в играх", color = White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text("SAVEPOINT WRAPPED · $year", color = Lilac, fontSize = 10.sp, letterSpacing = 2.5.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Месяц", "Год", "Всё время").forEach { item ->
                FilterChip(selected = period == item, onClick = { period = item }, label = { Text(item, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Violet, selectedLabelColor = White))
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(if (period == "Всё время") "ВСЯ ТВОЯ ИСТОРИЯ" else "ТВОЙ ИГРОВОЙ $period".uppercase(), color = Subtle, fontSize = 10.sp, letterSpacing = 2.sp)
                Text("${scoped.size}", color = White, fontSize = 68.sp, fontWeight = FontWeight.Black, lineHeight = 72.sp)
                Text("игр в твоей истории", color = Subtle, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    StatTile("ЧАСОВ", totalHours.toString(), Icons.Default.Schedule, Modifier.weight(1f))
                    StatTile("СРЕДНЯЯ ОЦЕНКА", "%.1f".format(average), Icons.Default.Star, Modifier.weight(1f))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            StatTile("ВСЕГО ИГР", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f))
            StatTile("ПРОЙДЕНО", games.count { it.status == "Пройдена" }.toString(), Icons.Default.EmojiEvents, Modifier.weight(1f))
            StatTile("СЕССИЙ", sessions.size.toString(), Icons.Default.History, Modifier.weight(1f))
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Игровая активность", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Завершённые игры по месяцам", color = Subtle, fontSize = 10.sp)
                Row(Modifier.fillMaxWidth().height(122.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    monthCounts.forEach { count ->
                        val height = if (count == 0) 5.dp else (12f + 100f * count / maxMonth).dp
                        Box(Modifier.weight(1f).height(height).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFD7A1FF), Color(0xFF7135BB)))))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ЯНВ", color = Subtle, fontSize = 9.sp); Text("ИЮН", color = Subtle, fontSize = 9.sp); Text("ДЕК", color = Subtle, fontSize = 9.sp)
                }
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("Топ твоих игр", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (top.isEmpty()) Text("Добавляй оценки — здесь появится твой личный рейтинг.", color = Subtle, fontSize = 11.sp)
                top.forEachIndexed { i, g ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${i + 1}", color = Lilac, fontSize = 15.sp, fontWeight = FontWeight.Black)
                        AsyncImage(g.coverUrl, g.title, Modifier.size(42.dp, 49.dp).clip(RoundedCornerShape(7.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Text(g.title, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${g.hours + g.playtimeMinutes / 60} ч · ${g.status}", color = Subtle, fontSize = 9.sp)
                        }
                        Text("★ ${"%.1f".format(g.rating)}", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        Button(onClick = onShare, modifier = Modifier.fillMaxWidth().height(53.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
            Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("Поделиться игровым годом", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsScreen(rawg: String, onRawg: (String) -> Unit, steam: String, onSteam: (String) -> Unit,
                           profile: String, onProfile: (String) -> Unit, importing: Boolean, notice: String,
                           onImport: () -> Unit, onOpenSteam: () -> Unit, onExport: () -> Unit,
                           onImportBackup: () -> Unit, onOpenSteamKey: () -> Unit, gamesCount: Int) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text("Настройки", color = White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text("Аккаунты, каталог и сохранность данных", color = Subtle, fontSize = 11.sp)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SportsEsports, null, tint = Lilac); Spacer(Modifier.width(9.dp))
                    Text("Подключение Steam", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Text("Укажи ссылку на профиль или vanity-имя. Для импорта библиотеки Steam требуется Web API key и открытый список игр.", color = Subtle, fontSize = 11.sp, lineHeight = 16.sp)
                OutlinedTextField(profile, onProfile, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Ссылка или имя профиля Steam") }, placeholder = { Text("steamcommunity.com/id/...") }, colors = fieldColors())
                OutlinedTextField(steam, onSteam, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Steam Web API key") }, colors = fieldColors())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenSteam, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                        Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(5.dp)); Text("Профиль")
                    }
                    Button(onClick = onImport, enabled = !importing && steam.isNotBlank() && profile.isNotBlank(),
                        modifier = Modifier.weight(1.3f), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                        if (importing) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = White)
                        else Icon(Icons.Default.Sync, null)
                        Spacer(Modifier.width(6.dp)); Text(if (importing) "Синхронизация" else "Синхронизировать")
                    }
                }
                Text("SAVEPOINT не запрашивает пароль Steam. Вход через Steam OpenID требует серверного callback; сейчас используется безопасная привязка публичного профиля и официальный Web API.", color = Subtle, fontSize = 10.sp, lineHeight = 15.sp)
                TextButton(onClick = onOpenSteamKey) { Text("Получить Steam Web API key ↗", color = Lilac, fontSize = 10.sp) }
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Каталог RAWG", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Расширенные метаданные, жанры и описания. Поиск Steam Store доступен и без ключа.", color = Subtle, fontSize = 11.sp)
                OutlinedTextField(rawg, onRawg, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("RAWG API key (необязательно)") }, colors = fieldColors())
                Text("Ключ: rawg.io/apidocs · На экранах с данными RAWG показывается источник.", color = Lilac, fontSize = 10.sp)
            }
        }
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Backup, null, tint = Lilac); Spacer(Modifier.width(9.dp))
                    Text("Резервное копирование", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Text("Сохраняет игры, оценки, отзывы, любимых персонажей и журнал игровых сессий в один JSON-файл.", color = Subtle, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExport, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                        Icon(Icons.Default.FileDownload, null); Spacer(Modifier.width(5.dp)); Text("Создать копию")
                    }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                        Icon(Icons.Default.Restore, null); Spacer(Modifier.width(5.dp)); Text("Восстановить")
                    }
                }
                Text("Восстановление заменяет текущую локальную библиотеку данными из выбранной копии.", color = Color(0xFFFFC58A), fontSize = 10.sp)
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Lilac, fontSize = 12.sp)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("SAVEPOINT 1.0.0", color = White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("$gamesCount игр · Локальная база · Steam · RAWG · Wrapped", color = Subtle, fontSize = 10.sp)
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
        Surface(Modifier.fillMaxWidth(.94f).fillMaxHeight(.9f), shape = RoundedCornerShape(28.dp),
            color = Color(0xFF241938), border = BorderStroke(1.dp, Color.White.copy(alpha = .16f))) {
            Column {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (game == null) "Добавить игру" else "Редактировать игру", color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, null, tint = Subtle) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Название игры") }, colors = fieldColors())
                    OutlinedTextField(cover, { cover = it }, modifier = Modifier.fillMaxWidth(), label = { Text("URL обложки") }, colors = fieldColors())
                    OutlinedTextField(platform, { platform = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Платформа") }, colors = fieldColors())
                    Text("Статус", color = White, fontWeight = FontWeight.SemiBold)
                    FlowRowCompat {
                        listOf("Играю", "Пройдена", "Брошена", "Хочу пройти").forEach {
                            FilterChip(selected = status == it, onClick = { status = it }, label = { Text(it, fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(hours, { hours = it.filter(Char::isDigit) }, modifier = Modifier.fillMaxWidth(), label = { Text("Часы") }, colors = fieldColors())
                    OutlinedTextField(rating, { rating = it.filter { c -> c.isDigit() || c == '.' || c == ',' } }, modifier = Modifier.fillMaxWidth(), label = { Text("Оценка 0–10") }, colors = fieldColors())
                    OutlinedTextField(review, { review = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Личный отзыв") }, minLines = 3, colors = fieldColors())
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) { Text("Отмена") }
                    Button(onClick = {
                        val completed = if (status == "Пройдена" && game?.completedAt.isNullOrBlank()) LocalDate.now().toString() else game?.completedAt.orEmpty()
                        onSave((game ?: Game(title = title.trim())).copy(
                            title = title.trim(), status = status, hours = hours.toIntOrNull() ?: 0,
                            rating = (rating.replace(',', '.').toDoubleOrNull() ?: 0.0).coerceIn(0.0, 10.0),
                            review = review, coverUrl = cover.trim(), platforms = platform.trim(),
                            completedAt = completed,
                            startedAt = if (status == "Играю" && game?.startedAt.isNullOrBlank()) LocalDate.now().toString() else game?.startedAt.orEmpty()
                        ))
                    }, enabled = title.isNotBlank(), modifier = Modifier.weight(1.2f), shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text("Сохранить") }
                }
            }
        }
    }
}

@Composable
private fun GameDetailDialog(game: Game, sessions: List<GameSession>, onClose: () -> Unit,
                             onEdit: (Game) -> Unit, onDelete: () -> Unit, onToggleFavorite: () -> Unit,
                             onAddSession: (Int, String) -> Unit, onDeleteSession: (Long, Int) -> Unit) {
    var edit by remember(game.id) { mutableStateOf(false) }
    var addSession by remember(game.id) { mutableStateOf(false) }
    val totalMinutes = game.hours * 60 + game.playtimeMinutes
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.94f), shape = RoundedCornerShape(28.dp),
            color = Color(0xFF211633), border = BorderStroke(1.dp, Color.White.copy(alpha = .16f))) {
            Column {
                Box(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF39264F))) {
                    if (game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xFF211633)))))
                    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                        Icon(Icons.Default.ArrowBack, null, tint = White)
                    }
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        Icon(if (game.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                            tint = if (game.isFavorite) Color(0xFFFF83B8) else White)
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                        Text(game.title, color = White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 27.sp)
                        Text(listOf(game.releaseDate.take(4), game.genres, game.platforms).filter { it.isNotBlank() }.joinToString(" · "),
                            color = Color(0xFFE0D2EE), fontSize = 10.sp)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoPill(game.status, Icons.Default.Bookmark)
                        InfoPill("${totalMinutes / 60} ч ${totalMinutes % 60} мин", Icons.Default.Schedule)
                        if (game.rating > 0) InfoPill("★ ${"%.1f".format(game.rating)}", Icons.Default.Star)
                    }
                    if (game.description.isNotBlank()) Text(game.description.take(1200), color = Subtle, fontSize = 12.sp, lineHeight = 18.sp)
                    if (game.review.isNotBlank()) {
                        Text("ТВОЙ ОТЗЫВ", color = Lilac, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        GlassPanel(Modifier.fillMaxWidth()) { Text(game.review, color = White, fontSize = 12.sp, modifier = Modifier.padding(14.dp)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Игровые сессии", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { addSession = true }) { Icon(Icons.Default.Add, null, tint = Lilac); Text("Записать", color = Lilac) }
                    }
                    if (sessions.isEmpty()) Text("Пока нет записей. Добавляй сессии — они сохранятся в истории.", color = Subtle, fontSize = 11.sp)
                    sessions.forEach { session ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${session.date} · ${session.minutes} мин", color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                if (session.note.isNotBlank()) Text(session.note, color = Subtle, fontSize = 10.sp)
                            }
                            IconButton(onClick = { onDeleteSession(session.id, session.minutes) }) { Icon(Icons.Default.DeleteOutline, null, tint = Subtle) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFFF8299)) }
                    TextButton(onClick = { edit = true }) { Text("Изменить", color = Lilac) }
                    TextButton(onClick = onClose) { Text("Закрыть", color = Subtle) }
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
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF2A2042),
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
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF2A2042),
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
    Surface(modifier = modifier, shape = RoundedCornerShape(25.dp), color = SurfaceGlass,
        border = BorderStroke(1.dp, Color.White.copy(alpha = .13f)), shadowElevation = 9.dp) {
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
        color = Color(0xB52A1D43), border = BorderStroke(1.dp, Color.White.copy(alpha = .11f))) {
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
            Box(Modifier.size(65.dp).clip(CircleShape).background(Color(0xFF6F3AA0).copy(alpha = .3f)), contentAlignment = Alignment.Center) {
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
