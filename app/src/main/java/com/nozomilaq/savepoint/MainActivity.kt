package com.nozomilaq.savepoint

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nozomilaq.savepoint.data.*
import kotlinx.coroutines.launch

private val Bg = Color(0xFF100B20)
private val Violet = Color(0xFFAD6BFF)
private val Muted = Color(0xFFB8A9CE)
private val Ink = Color(0xFFF9F4FF)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  setContent { SavepointApp(SavepointDatabase.get(this).games()) }
 }
}

@Composable private fun SavepointApp(dao: GameDao) {
 val games by dao.observeAll().collectAsState(initial = emptyList())
 val scope = rememberCoroutineScope()
 var tab by remember { mutableStateOf("Главная") }
 var adding by remember { mutableStateOf(false) }
 var selected by remember { mutableStateOf<Game?>(null) }
 val done = games.count { it.status == "Пройдена" }
 val hours = games.sumOf { it.hours }
 Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Bg, Color(0xFF21143A), Bg)))) {
  Box(Modifier.size(260.dp).offset((-100).dp, (-90).dp).blur(90.dp).background(Color(0x665F269B), CircleShape))
  Box(Modifier.size(240.dp).align(Alignment.BottomEnd).offset(90.dp, 80.dp).blur(90.dp).background(Color(0x554E2A8D), CircleShape))
  Column(Modifier.fillMaxSize()) {
   Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
     Text("SAVEPOINT ✦", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
     Text("ТВОЯ ИГРОВАЯ ИСТОРИЯ", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    }
    IconButton(onClick = { tab = "Настройки" }) { Icon(Icons.Default.Settings, null, tint = Muted) }
   }
   AnimatedContent(tab, label = "main screen") { page ->
    when (page) {
     "Главная" -> HomePage(games, done, hours, { adding = true }, { selected = it })
     "Игры" -> GamesPage(games, { adding = true }, { selected = it })
     "Желаемое" -> GamesPage(games.filter { it.status == "Хочу пройти" }, { adding = true }, { selected = it }, "Желаемое")
     "Герои" -> EmptyPage("Любимые персонажи", "Собирай героев, которые остались с тобой после титров.", Icons.Default.Favorite)
     "Статистика" -> StatsPage(games, done, hours)
     else -> EmptyPage("Настройки", "SAVEPOINT 0.0.1 · Данные хранятся на устройстве.", Icons.Default.Settings)
    }
   }
   Spacer(Modifier.weight(1f))
   NavigationBar(containerColor = Color(0xDD170F29), tonalElevation = 0.dp) {
    listOf("Главная" to Icons.Default.Home, "Игры" to Icons.Default.SportsEsports, "Желаемое" to Icons.Default.FavoriteBorder, "Герои" to Icons.Default.Person, "Статистика" to Icons.Default.BarChart).forEach { (name, icon) ->
     NavigationBarItem(selected = tab == name, onClick = { tab = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 9.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Ink, selectedTextColor = Color(0xFFD8B8FF), indicatorColor = Violet.copy(alpha = .35f), unselectedIconColor = Muted, unselectedTextColor = Muted))
    }
   }
  }
  if (adding) AddGameDialog({ adding = false }) { game -> scope.launch { dao.insert(game) }; adding = false }
  selected?.let { game ->
   AlertDialog(onDismissRequest = { selected = null }, containerColor = Color(0xFF2A2042), title = { Text(game.title, color = Ink) },
    text = { Text("${game.status} · ${game.hours} ч · ${if (game.rating > 0) "★ ${game.rating}" else "без оценки"}", color = Muted) },
    confirmButton = { TextButton(onClick = { selected = null }) { Text("Закрыть", color = Violet) } },
    dismissButton = { TextButton(onClick = { scope.launch { dao.delete(game.id) }; selected = null }) { Text("Удалить", color = Color(0xFFFF8B9B)) } })
  }
 }
}

@Composable private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
 Surface(modifier = modifier, shape = RoundedCornerShape(23.dp), color = Color(0xB52B2045), border = BorderStroke(1.dp, Color.White.copy(alpha = .13f)), shadowElevation = 7.dp) {
  Column(content = content)
 }
}
@Composable private fun HomePage(games: List<Game>, done: Int, hours: Int, add: () -> Unit, open: (Game) -> Unit) {
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
  GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
   Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Violet, Color(0xFF542B9A)))), contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, tint = Ink) }
   Spacer(Modifier.width(13.dp)); Column { Text("Твоя игровая вселенная", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("Каждая история имеет значение ✦", color = Muted, fontSize = 11.sp) }
  } }
  Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
   Metric("ИГРЫ", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f))
   Metric("ПРОЙДЕНО", done.toString(), Icons.Default.CheckCircle, Modifier.weight(1f))
   Metric("ВРЕМЯ", "$hours ч", Icons.Default.Schedule, Modifier.weight(1f))
  }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
   Text("ТВОЯ ИСТОРИЯ · 2027", color = Color(0xFFD8B8FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
   Text("Каждая игра —\nотдельная глава.", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
   Text("${games.count { it.status == "Играю" }} в процессе  ·  ${games.count { it.status == "Хочу пройти" }} в желаемом", color = Muted, fontSize = 12.sp)
   Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
    listOf(18,30,24,42,34,52,39,61,48,70,56,83,65,92).forEach { h -> Box(Modifier.weight(1f).height(h.dp).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(Brush.verticalGradient(listOf(Violet, Color(0x335C2C9B))))) }
   }
  } }
  Row(verticalAlignment = Alignment.CenterVertically) { Text("Недавно в библиотеке", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.weight(1f)); Text("МОИ ИГРЫ", color = Muted, fontSize = 9.sp) }
  games.take(4).forEach { GameRow(it) { open(it) } }
  Button(onClick = add, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8747D7))) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Добавить игру") }
  Spacer(Modifier.height(8.dp))
 }
}
@Composable private fun Metric(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
 GlassCard(modifier) { Column(Modifier.padding(vertical = 14.dp, horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
  Icon(icon, null, tint = Color(0xFFD8B8FF)); Spacer(Modifier.height(7.dp)); Text(value, color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold); Text(label, color = Muted, fontSize = 8.sp)
 } }
}
@Composable private fun GamesPage(games: List<Game>, add: () -> Unit, open: (Game) -> Unit, title: String = "Мои игры") {
 Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
  Row(verticalAlignment = Alignment.CenterVertically) { Text(title, color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.weight(1f)); IconButton(onClick = add) { Icon(Icons.Default.Add, null, tint = Violet) } }
  Text("${games.size} игр в коллекции", color = Muted, fontSize = 12.sp); Spacer(Modifier.height(12.dp))
  LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 14.dp)) { items(games) { GameRow(it) { open(it) } } }
 }
}
@Composable private fun GameRow(game: Game, click: () -> Unit) {
 Surface(onClick = click, shape = RoundedCornerShape(17.dp), color = Color(0x99271D40), border = BorderStroke(1.dp, Color.White.copy(alpha = .08f))) {
  Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
   Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF8A5CC1), Color(0xFF30234E)))), contentAlignment = Alignment.Center) { Icon(Icons.Default.SportsEsports, null, tint = Ink) }
   Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(game.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text("${game.status} · ${game.hours} ч", color = Muted, fontSize = 10.sp) }
   if (game.rating > 0) Text("★ ${game.rating}", color = Color(0xFFD8B8FF), fontWeight = FontWeight.Bold, fontSize = 11.sp) else Icon(Icons.Default.ChevronRight, null, tint = Muted)
  }
 }
}
@Composable private fun StatsPage(games: List<Game>, done: Int, hours: Int) {
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
  Text("Твоя статистика", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Metric("ИГРЫ", games.size.toString(), Icons.Default.SportsEsports, Modifier.weight(1f)); Metric("ЧАСЫ", hours.toString(), Icons.Default.Schedule, Modifier.weight(1f)); Metric("ПРОЙДЕНО", done.toString(), Icons.Default.EmojiEvents, Modifier.weight(1f)) }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp)) {
   Text("Статусы игр", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
   listOf("Пройдена" to done, "Играю" to games.count { it.status == "Играю" }, "Хочу пройти" to games.count { it.status == "Хочу пройти" }).forEach { (label, count) ->
    Spacer(Modifier.height(14.dp)); Row { Text(label, color = Muted); Spacer(Modifier.weight(1f)); Text(count.toString(), color = Ink) }
    Spacer(Modifier.height(6.dp)); Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = .08f))) { Box(Modifier.fillMaxWidth(if (games.isEmpty()) 0f else count.toFloat() / games.size).fillMaxHeight().clip(CircleShape).background(Violet)) }
   }
  } }
 }
}
@Composable private fun EmptyPage(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
 Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(icon, null, tint = Violet, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(14.dp)); Text(title, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(8.dp)); Text(subtitle, color = Muted, fontSize = 12.sp) } } }
}
@Composable private fun AddGameDialog(close: () -> Unit, save: (Game) -> Unit) {
 var title by remember { mutableStateOf("") }; var status by remember { mutableStateOf("Играю") }; var hours by remember { mutableStateOf("0") }; var rating by remember { mutableStateOf("0") }
 AlertDialog(onDismissRequest = close, containerColor = Color(0xFF2A2042), title = { Text("Новая игра", color = Ink) },
  text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
   OutlinedTextField(title, { title = it }, label = { Text("Название игры") }, singleLine = true)
   OutlinedTextField(hours, { hours = it.filter(Char::isDigit) }, label = { Text("Часы") }, singleLine = true)
   OutlinedTextField(rating, { rating = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Оценка 0–10") }, singleLine = true)
   listOf("Играю", "Пройдена", "Хочу пройти").forEach { FilterChip(selected = status == it, onClick = { status = it }, label = { Text(it) }) }
  } },
  confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { save(Game(title = title.trim(), status = status, hours = hours.toIntOrNull() ?: 0, rating = (rating.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 10.0))) }) { Text("Добавить", color = Violet) } },
  dismissButton = { TextButton(onClick = close) { Text("Отмена", color = Muted) } })
}
