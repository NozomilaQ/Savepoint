package com.nozomilaq.savepoint

import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.nozomilaq.savepoint.data.*
import com.nozomilaq.savepoint.net.*
import kotlinx.coroutines.launch
import java.time.LocalDate

private val Bg = Color(0xFF100B20)
private val Violet = Color(0xFFAD6BFF)
private val Muted = Color(0xFFB8A9CE)
private val Ink = Color(0xFFF9F4FF)
private val Panel = Color(0xE6261B3D)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val db = SavepointDatabase.get(this)
  setContent { SavepointApp(db.games(), db.characters()) }
 }
}

@Composable private fun SavepointApp(dao: GameDao, characterDao: CharacterDao) {
 val context = LocalContext.current
 val prefs = remember { context.getSharedPreferences("savepoint_settings", Context.MODE_PRIVATE) }
 val games by dao.observeAll().collectAsState(initial = emptyList())
 val characters by characterDao.observeAll().collectAsState(initial = emptyList())
 val scope = rememberCoroutineScope()
 var tab by remember { mutableStateOf("Главная") }
 var adding by remember { mutableStateOf(false) }
 var addingCharacter by remember { mutableStateOf(false) }
 var selected by remember { mutableStateOf<Game?>(null) }
 var rawgKey by remember { mutableStateOf(prefs.getString("rawg_key", "") ?: "") }
 var steamKey by remember { mutableStateOf(prefs.getString("steam_key", "") ?: "") }
 var steamProfile by remember { mutableStateOf(prefs.getString("steam_profile", "") ?: "") }
 var catalogQuery by remember { mutableStateOf("") }
 var catalogResults by remember { mutableStateOf<List<CatalogGame>>(emptyList()) }
 var catalogBusy by remember { mutableStateOf(false) }
 var importing by remember { mutableStateOf(false) }
 var message by remember { mutableStateOf("") }
 val done = games.count { it.status == "Пройдена" }
 val hours = games.sumOf { it.hours }
 val year = LocalDate.now().year.toString()
 val yearGames = games.filter { it.completedAt.startsWith(year) || (it.status == "Пройдена" && it.completedAt.isBlank()) }

 Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Bg, Color(0xFF21143A), Bg)))) {
  Box(Modifier.size(270.dp).offset((-110).dp, (-90).dp).blur(95.dp).background(Color(0x665F269B), CircleShape))
  Box(Modifier.size(240.dp).align(Alignment.BottomEnd).offset(90.dp, 80.dp).blur(90.dp).background(Color(0x554E2A8D), CircleShape))
  Column(Modifier.fillMaxSize()) {
   Row(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
     Text("SAVEPOINT ✦", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
     Text("ТВОЯ ИГРОВАЯ ИСТОРИЯ", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
    }
    IconButton(onClick = { tab = "Настройки" }) { Icon(Icons.Default.Settings, null, tint = Muted) }
   }
   AnimatedContent(tab, label = "main screen", modifier = Modifier.weight(1f)) { page ->
    when (page) {
     "Главная" -> HomePage(games, done, hours, yearGames.size, { adding = true }, { selected = it }, { tab = "Статистика" }, { tab = "Игры" }, { tab = "Желаемое" }, { tab = "Персонажи" })
     "Игры" -> GamesPage(games, { adding = true }, { selected = it })
     "Каталог" -> CatalogPage(
      catalogQuery,
      { value -> catalogQuery = value },
      catalogResults,
      catalogBusy,
      rawgKey,
      message,
      {
       if (catalogQuery.isNotBlank()) scope.launch {
        catalogBusy = true
        message = ""
        try { catalogResults = if (rawgKey.isNotBlank()) GameServices.searchRawg(catalogQuery, rawgKey) else GameServices.searchSteamStore(catalogQuery) }
        catch (e: Exception) { message = e.message ?: "Не удалось выполнить поиск" }
        finally { catalogBusy = false }
       }
      },
      { item ->
       scope.launch {
        try {
         val game = if (item.source == "steamstore") {
          Game(title=item.title, coverUrl=item.cover, platforms="Steam", source="steamstore", externalId="steamstore:"+item.id)
         } else {
          val detail = GameServices.rawgDetails(item.id, rawgKey)
          Game(title=detail.title, coverUrl=detail.cover, description=detail.description, genres=detail.genres, platforms=detail.platforms, releaseDate=detail.released, source="rawg", externalId="rawg:"+item.id)
         }
         val exists = dao.findExternal(game.externalId)
         if (exists == null) dao.insert(game)
         message = if (exists == null) "Добавлено в библиотеку" else "Эта игра уже есть в библиотеке"
        } catch (e: Exception) { message = e.message ?: "Ошибка добавления" }
       }
      }
     )
     "Желаемое" -> GamesPage(games.filter { it.status == "Хочу пройти" }, { adding = true }, { selected = it }, "Список желаемого")
     "Персонажи" -> CharactersPage(characters, { addingCharacter = true }, { id -> scope.launch { characterDao.delete(id) } })
     "Статистика" -> StatsPage(games, done, hours, yearGames, year)
     "Настройки" -> SettingsPage(rawgKey, { rawgKey=it; prefs.edit().putString("rawg_key",it).apply() },
       steamKey, { steamKey=it; prefs.edit().putString("steam_key",it).apply() },
       steamProfile, { steamProfile=it; prefs.edit().putString("steam_profile",it).apply() },
       importing, {
        scope.launch {
         importing=true; message=""
         try {
          val imported=GameServices.importSteam(steamProfile,steamKey)
          var count=0
          imported.forEach { g -> if (dao.findExternal(g.externalId)==null) { dao.insert(g); count++ } }
          message="Импорт завершён: добавлено $count из ${imported.size} игр."
         } catch(e: Exception) { message=e.message ?: "Ошибка импорта Steam" }
         importing=false
        }
       }, message)
     else -> HomePage(games, done, hours, yearGames.size, { adding = true }, { selected = it }, { tab = "Статистика" }, { tab = "Игры" }, { tab = "Желаемое" }, { tab = "Персонажи" })
    }
   }
   NavigationBar(containerColor = Color(0xE6171029), tonalElevation = 0.dp) {
    listOf("Главная" to Icons.Default.Home, "Игры" to Icons.Default.SportsEsports, "Каталог" to Icons.Default.Search, "Персонажи" to Icons.Default.Favorite, "Статистика" to Icons.Default.BarChart).forEach { (name, icon) ->
     NavigationBarItem(selected = tab == name, onClick = { tab = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 8.sp, maxLines=1) },
      colors = NavigationBarItemDefaults.colors(selectedIconColor=Ink, selectedTextColor=Color(0xFFD8B8FF), indicatorColor=Violet.copy(alpha=.32f), unselectedIconColor=Muted, unselectedTextColor=Muted))
    }
   }
  }
  if (adding) AddGameDialog({ adding=false }) { game -> scope.launch { dao.insert(game) }; adding=false }
  if (addingCharacter) AddCharacterDialog({ addingCharacter=false }) { c -> scope.launch { characterDao.insert(c) }; addingCharacter=false }
  selected?.let { game -> GameDetailDialog(game, { selected=null }, { updated -> scope.launch { dao.update(updated) }; selected=null }, { scope.launch { dao.delete(game.id) }; selected=null }) }
 }
}

@Composable private fun GlassCard(modifier: Modifier=Modifier, content: @Composable ColumnScope.()->Unit) {
 Surface(modifier=modifier, shape=RoundedCornerShape(23.dp), color=Panel, border=BorderStroke(1.dp,Color.White.copy(alpha=.13f)), shadowElevation=8.dp) { Column(content=content) }
}
@Composable private fun HomePage(games: List<Game>, done: Int, hours: Int, yearCount: Int, add:()->Unit, open:(Game)->Unit, stats:()->Unit) {
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=17.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
  GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(17.dp),verticalAlignment=Alignment.CenterVertically) {
   Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Violet,Color(0xFF542B9A)))),contentAlignment=Alignment.Center) { Icon(Icons.Default.SportsEsports,null,tint=Ink,modifier=Modifier.size(28.dp)) }
   Spacer(Modifier.width(13.dp)); Column { Text("Твоя игровая вселенная",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold); Text("Сохраняй истории, которые важны ✦",color=Muted,fontSize=11.sp) }
  } }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
   Metric("ВСЕГО ИГР",games.size.toString(),Icons.Default.SportsEsports,Modifier.weight(1f))
   Metric("ПРОЙДЕНО",done.toString(),Icons.Default.CheckCircle,Modifier.weight(1f))
   Metric("ЧАСОВ",hours.toString(),Icons.Default.Schedule,Modifier.weight(1f))
  }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
   Text("ТВОЯ ИСТОРИЯ · ${LocalDate.now().year}",color=Color(0xFFD8B8FF),fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
   Text("Каждая игра —\nотдельная глава.",color=Ink,fontSize=25.sp,fontWeight=FontWeight.Bold,lineHeight=29.sp)
   Text("$yearCount игр завершено в этом году",color=Muted,fontSize=12.sp)
   Row(Modifier.fillMaxWidth().height(62.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.Bottom) {
    val bars=listOf(18,30,24,42,34,52,39,61,48,70,56,83,65,92)
    bars.forEach { h -> Box(Modifier.weight(1f).height(h.dp).clip(RoundedCornerShape(topStart=5.dp,topEnd=5.dp)).background(Brush.verticalGradient(listOf(Violet,Color(0x335C2C9B))))) }
   }
   TextButton(onClick=stats) { Text("Открыть годовой отчёт →",color=Color(0xFFD8B8FF)) }
  } }
  Row(verticalAlignment=Alignment.CenterVertically) { Text("Недавно в библиотеке",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold); Spacer(Modifier.weight(1f)); Text("МОИ ИГРЫ",color=Muted,fontSize=9.sp) }
  games.take(4).forEach { GameRow(it) { open(it) } }
  Button(onClick=add,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(17.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8747D7))) { Icon(Icons.Default.Add,null); Spacer(Modifier.width(8.dp)); Text("Добавить игру") }
  Spacer(Modifier.height(8.dp))
 }
}
@Composable private fun Metric(label:String,value:String,icon:androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier) {
 GlassCard(modifier) { Column(Modifier.padding(vertical=13.dp,horizontal=3.dp),horizontalAlignment=Alignment.CenterHorizontally) {
  Icon(icon,null,tint=Color(0xFFD8B8FF)); Spacer(Modifier.height(6.dp)); Text(value,color=Ink,fontSize=19.sp,fontWeight=FontWeight.Bold); Text(label,color=Muted,fontSize=8.sp)
 } }
}
@Composable private fun GamesPage(games:List<Game>,add:()->Unit,open:(Game)->Unit,title:String="Мои игры") {
 var filter by remember { mutableStateOf("Все") }
 val filtered=games.filter { filter=="Все" || it.status==filter }
 Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title,color=Ink,fontSize=23.sp,fontWeight=FontWeight.Bold); Text("${games.size} игр в коллекции",color=Muted,fontSize=11.sp) }; IconButton(onClick=add) { Icon(Icons.Default.Add,null,tint=Violet) } }
  Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf("Все","Играю","Пройдена","Брошена","Хочу пройти").forEach { FilterChip(selected=filter==it,onClick={filter=it},label={Text(it,fontSize=10.sp)}) } }
  LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=10.dp,bottom=15.dp)) { items(filtered,key={it.id}) { GameRow(it) { open(it) } } }
 }
}
@Composable private fun GameRow(game:Game,click:()->Unit) {
 Surface(onClick=click,shape=RoundedCornerShape(17.dp),color=Color(0x99271D40),border=BorderStroke(1.dp,Color.White.copy(alpha=.08f))) {
  Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
   if(game.coverUrl.isNotBlank()) AsyncImage(model=game.coverUrl,contentDescription=game.title,modifier=Modifier.size(53.dp).clip(RoundedCornerShape(11.dp)))
   else Box(Modifier.size(53.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(listOf(Color(0xFF8A5CC1),Color(0xFF30234E)))),contentAlignment=Alignment.Center) { Icon(Icons.Default.SportsEsports,null,tint=Ink) }
   Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { Text(game.title,color=Ink,fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis); Text("${game.status} · ${game.hours} ч",color=Muted,fontSize=10.sp) }
   if(game.rating>0) Text("★ ${game.rating}",color=Color(0xFFD8B8FF),fontWeight=FontWeight.Bold,fontSize=11.sp) else Icon(Icons.Default.ChevronRight,null,tint=Muted)
  }
 }
}
@Composable private fun CatalogPage(query:String,onQuery:(String)->Unit,results:List<CatalogGame>,busy:Boolean,apiKey:String,search:()->Unit,add:(CatalogGame)->Unit) {
 Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
  Text("Каталог игр",color=Ink,fontSize=23.sp,fontWeight=FontWeight.Bold)
  Text("Ищи игры по огромной базе RAWG",color=Muted,fontSize=11.sp)
  Spacer(Modifier.height(10.dp))
  Row(verticalAlignment=Alignment.CenterVertically) {
   OutlinedTextField(query,onQuery,modifier=Modifier.weight(1f),singleLine=true,placeholder={Text("Название игры…")},shape=RoundedCornerShape(15.dp))
   IconButton(onClick=search,enabled=!busy) { Icon(Icons.Default.Search,null,tint=Violet) }
  }
  if(apiKey.isBlank()) Text("Добавь RAWG API key в настройках, чтобы включить каталог.",color=Color(0xFFFFC078),fontSize=12.sp)
  if(busy) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Violet)
  LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(vertical=12.dp)) {
   items(results,key={it.id}) { item ->
    Surface(shape=RoundedCornerShape(17.dp),color=Color(0x99271D40),border=BorderStroke(1.dp,Color.White.copy(alpha=.08f))) {
     Row(Modifier.fillMaxWidth().padding(9.dp),verticalAlignment=Alignment.CenterVertically) {
      if(item.cover.isNotBlank()) AsyncImage(model=item.cover,contentDescription=item.title,modifier=Modifier.size(width=72.dp,height=52.dp).clip(RoundedCornerShape(9.dp)))
      else Box(Modifier.size(72.dp,52.dp).background(Color(0xFF40305D),RoundedCornerShape(9.dp)))
      Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text(item.title,color=Ink,fontWeight=FontWeight.SemiBold,fontSize=12.sp,maxLines=2); Text(item.released,color=Muted,fontSize=10.sp); Text(item.genres,color=Muted,fontSize=9.sp,maxLines=1) }
      IconButton(onClick={add(item)}) { Icon(Icons.Default.AddCircle,null,tint=Violet) }
     }
    }
   }
  }
 }
}
@Composable private fun CharactersPage(chars:List<FavoriteCharacter>,add:()->Unit,delete:(Long)->Unit) {
 Column(Modifier.fillMaxWidth().padding(17.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Любимые персонажи",color=Ink,fontSize=22.sp,fontWeight=FontWeight.Bold); Text("Герои, которых не забыть",color=Muted,fontSize=11.sp) }; IconButton(onClick=add) { Icon(Icons.Default.Add,null,tint=Violet) } }
  LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=12.dp)) {
   items(chars,key={it.id}) { c -> Surface(shape=RoundedCornerShape(16.dp),color=Panel) {
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
     if(c.imageUrl.isNotBlank()) AsyncImage(c.imageUrl,c.name,Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))) else Icon(Icons.Default.Person,null,tint=Violet,modifier=Modifier.size(48.dp))
     Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(c.name,color=Ink,fontWeight=FontWeight.SemiBold); Text(c.gameTitle,color=Muted,fontSize=11.sp); if(c.note.isNotBlank()) Text(c.note,color=Muted,fontSize=10.sp) }
     IconButton(onClick={delete(c.id)}) { Icon(Icons.Default.DeleteOutline,null,tint=Muted) }
    }
   } }
  }
 }
}
@Composable private fun StatsPage(games:List<Game>,done:Int,hours:Int,yearGames:List<Game>,year:String) {
 val average=games.filter { it.rating>0 }.map { it.rating }.average().takeIf { it.isFinite() } ?: 0.0
 val top=games.filter { it.rating>0 }.sortedByDescending { it.rating }.take(5)
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(17.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
  Text("Твой год в играх",color=Ink,fontSize=24.sp,fontWeight=FontWeight.Bold)
  Text("SAVEPOINT WRAPPED · $year",color=Color(0xFFD8B8FF),fontSize=10.sp,letterSpacing=2.sp)
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(19.dp)) {
   Text("ТВОЙ ИГРОВОЙ ГОД",color=Muted,fontSize=10.sp,letterSpacing=1.4.sp)
   Text("${yearGames.size}",color=Ink,fontSize=54.sp,fontWeight=FontWeight.ExtraBold)
   Text("игр в твоей истории",color=Muted,fontSize=13.sp)
   Spacer(Modifier.height(12.dp))
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("ЧАСОВ",yearGames.sumOf{it.hours}.toString(),Icons.Default.Schedule,Modifier.weight(1f)); Metric("ОЦЕНКА",String.format("%.1f",average),Icons.Default.Star,Modifier.weight(1f)) }
  } }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("ВСЕГО ИГР",games.size.toString(),Icons.Default.SportsEsports,Modifier.weight(1f)); Metric("ПРОЙДЕНО",done.toString(),Icons.Default.EmojiEvents,Modifier.weight(1f)); Metric("ЧАСОВ",hours.toString(),Icons.Default.Schedule,Modifier.weight(1f)) }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(17.dp)) {
   Text("Топ твоих игр",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
   top.forEachIndexed { index,g -> Row(Modifier.fillMaxWidth().padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) { Text("${index+1}",color=Violet,fontWeight=FontWeight.Bold); Spacer(Modifier.width(12.dp)); Text(g.title,color=Ink,modifier=Modifier.weight(1f),fontSize=12.sp); Text("★ ${g.rating}",color=Color(0xFFD8B8FF),fontSize=11.sp) } }
   if(top.isEmpty()) Text("Добавляй оценки — здесь появится твой рейтинг.",color=Muted,fontSize=11.sp)
  } }
  Text("Статусы",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
  listOf("Пройдена","Играю","Брошена","Хочу пройти").forEach { status ->
   val count=games.count{it.status==status}
   Column { Row { Text(status,color=Muted,fontSize=12.sp); Spacer(Modifier.weight(1f)); Text(count.toString(),color=Ink,fontSize=12.sp) }; Spacer(Modifier.height(5.dp)); Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha=.08f))) { Box(Modifier.fillMaxWidth(if(games.isEmpty())0f else count.toFloat()/games.size).fillMaxHeight().background(Violet,CircleShape)) } }
  }
 }
}
@Composable private fun SettingsPage(rawg:String,onRawg:(String)->Unit,steam:String,onSteam:(String)->Unit,profile:String,onProfile:(String)->Unit,importing:Boolean,importSteam:()->Unit,message:String) {
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text("Настройки и интеграции",color=Ink,fontSize=22.sp,fontWeight=FontWeight.Bold)
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
   Text("Игровой каталог RAWG",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
   Text("Ключ API нужен для поиска, обложек и метаданных.",color=Muted,fontSize=11.sp)
   OutlinedTextField(rawg,onRawg,modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("RAWG API key")})
   Text("Получить ключ: rawg.io/apidocs",color=Color(0xFFD8B8FF),fontSize=11.sp)
   Text("Данные каталога предоставляются RAWG.",color=Muted,fontSize=10.sp)
  } }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
   Text("Импорт Steam",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
   Text("Вставь API key и ссылку на публичный профиль Steam.",color=Muted,fontSize=11.sp)
   OutlinedTextField(steam,onSteam,modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Steam Web API key")})
   OutlinedTextField(profile,onProfile,modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Профиль Steam или SteamID64")})
   Button(onClick=importSteam,enabled=!importing && steam.isNotBlank() && profile.isNotBlank(),modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8747D7))) {
    if(importing) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp) else Icon(Icons.Default.CloudDownload,null)
    Spacer(Modifier.width(8.dp)); Text(if(importing)"Импортируем…" else "Импортировать библиотеку")
   }
   Text("Импорт требует публичного списка игр. Существующие игры не дублируются.",color=Muted,fontSize=10.sp)
  } }
  if(message.isNotBlank()) Text(message,color=Color(0xFFD8B8FF),fontSize=12.sp)
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text("SAVEPOINT 0.1.0",color=Ink,fontWeight=FontWeight.Bold); Text("Локальная библиотека · Room · резервное хранение на устройстве",color=Muted,fontSize=11.sp) } }
 }
}
@Composable private fun AddGameDialog(close:()->Unit,save:(Game)->Unit) {
 var title by remember{mutableStateOf("")}; var status by remember{mutableStateOf("Играю")}; var hours by remember{mutableStateOf("0")}; var rating by remember{mutableStateOf("0")}; var review by remember{mutableStateOf("")}; var cover by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=close,containerColor=Color(0xFF2A2042),title={Text("Новая игра",color=Ink)},text={
  Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)) {
   OutlinedTextField(title,{title=it},label={Text("Название")},singleLine=true)
   OutlinedTextField(cover,{cover=it},label={Text("URL обложки")},singleLine=true)
   OutlinedTextField(hours,{hours=it.filter(Char::isDigit)},label={Text("Часы")},singleLine=true)
   OutlinedTextField(rating,{rating=it.filter{c->c.isDigit()||c=='.'}},label={Text("Оценка 0–10")},singleLine=true)
   OutlinedTextField(review,{review=it},label={Text("Отзыв")},minLines=2)
   listOf("Играю","Пройдена","Брошена","Хочу пройти").forEach{FilterChip(selected=status==it,onClick={status=it},label={Text(it)})}
  }
 },confirmButton={TextButton(enabled=title.isNotBlank(),onClick={val date=if(status=="Пройдена")LocalDate.now().toString() else "";save(Game(title=title.trim(),status=status,hours=hours.toIntOrNull()?:0,rating=(rating.toDoubleOrNull()?:0.0).coerceIn(0.0,10.0),review=review,coverUrl=cover,completedAt=date))}){Text("Добавить",color=Violet)}},dismissButton={TextButton(onClick=close){Text("Отмена",color=Muted)}})
}
@Composable private fun GameDetailDialog(game:Game,close:()->Unit,save:(Game)->Unit,delete:()->Unit) {
 var status by remember(game.id){mutableStateOf(game.status)}; var hours by remember(game.id){mutableStateOf(game.hours.toString())}; var rating by remember(game.id){mutableStateOf(game.rating.toString())}; var review by remember(game.id){mutableStateOf(game.review)}
 AlertDialog(onDismissRequest=close,containerColor=Color(0xFF2A2042),title={Text(game.title,color=Ink)},text={
  Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   if(game.coverUrl.isNotBlank()) AsyncImage(game.coverUrl,game.title,Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)))
   Text("${game.releaseDate} · ${game.genres}",color=Muted,fontSize=10.sp)
   if(game.description.isNotBlank()) Text(game.description.take(500),color=Muted,fontSize=11.sp)
   Text("Статус",color=Ink,fontWeight=FontWeight.SemiBold)
   listOf("Играю","Пройдена","Брошена","Хочу пройти").forEach{FilterChip(selected=status==it,onClick={status=it},label={Text(it)})}
   OutlinedTextField(hours,{hours=it.filter(Char::isDigit)},label={Text("Часы прохождения")},singleLine=true)
   OutlinedTextField(rating,{rating=it.filter{c->c.isDigit()||c=='.'}},label={Text("Оценка 0–10")},singleLine=true)
   OutlinedTextField(review,{review=it},label={Text("Мой отзыв")},minLines=3)
  }
 },confirmButton={TextButton(onClick={val completed=if(status=="Пройдена"&&game.completedAt.isBlank())LocalDate.now().toString() else game.completedAt;save(game.copy(status=status,hours=hours.toIntOrNull()?:0,rating=(rating.toDoubleOrNull()?:0.0).coerceIn(0.0,10.0),review=review,completedAt=completed))}){Text("Сохранить",color=Violet)}},dismissButton={Row { TextButton(onClick=delete){Text("Удалить",color=Color(0xFFFF8B9B))}; TextButton(onClick=close){Text("Закрыть",color=Muted)} }})
}
@Composable private fun AddCharacterDialog(close:()->Unit,save:(FavoriteCharacter)->Unit) {
 var name by remember{mutableStateOf("")}; var game by remember{mutableStateOf("")}; var image by remember{mutableStateOf("")}; var note by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=close,containerColor=Color(0xFF2A2042),title={Text("Любимый персонаж",color=Ink)},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
  OutlinedTextField(name,{name=it},label={Text("Имя персонажа")},singleLine=true)
  OutlinedTextField(game,{game=it},label={Text("Игра")},singleLine=true)
  OutlinedTextField(image,{image=it},label={Text("URL изображения")},singleLine=true)
  OutlinedTextField(note,{note=it},label={Text("Заметка")},minLines=2)
 }},confirmButton={TextButton(enabled=name.isNotBlank(),onClick={save(FavoriteCharacter(name=name,gameTitle=game,imageUrl=image,note=note))}){Text("Добавить",color=Violet)}},dismissButton={TextButton(onClick=close){Text("Отмена",color=Muted)}})
}
