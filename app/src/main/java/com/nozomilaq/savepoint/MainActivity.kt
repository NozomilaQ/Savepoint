package com.nozomilaq.savepoint

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.items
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
@Composable private fun HomePage(
 games: List<Game>, done: Int, hours: Int, yearCount: Int,
 add:()->Unit, open:(Game)->Unit, stats:()->Unit,
 gamesTab:()->Unit, wishlist:()->Unit, characters:()->Unit
) {
 val year=LocalDate.now().year
 val monthCounts=(1..12).map { m -> val p="%04d-%02d".format(year,m); games.count { it.completedAt.startsWith(p) } }
 val maxMonth=(monthCounts.maxOrNull() ?: 0).coerceAtLeast(1)
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
  GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
   Box(Modifier.size(62.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFC28AFF),Color(0xFF7135C7)))),contentAlignment=Alignment.Center) { Icon(Icons.Default.SportsEsports,null,tint=Ink,modifier=Modifier.size(31.dp)) }
   Spacer(Modifier.width(15.dp)); Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) { Text("Твоя игровая вселенная",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold); Text("Сохраняй истории, которые важны ✦",color=Muted,fontSize=11.sp) }
   Icon(Icons.Default.ChevronRight,null,tint=Color(0xFFD8B8FF))
  } }
  Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
   Metric("ВСЕГО ИГР",games.size.toString(),Icons.Default.SportsEsports,Modifier.weight(1f))
   Metric("ПРОЙДЕНО",done.toString(),Icons.Default.CheckCircle,Modifier.weight(1f))
   Metric("ЧАСОВ",hours.toString(),Icons.Default.Schedule,Modifier.weight(1f))
  }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(19.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
   Text("ТВОЯ ИСТОРИЯ · ${year}",color=Color(0xFFD8B8FF),fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.8.sp)
   Text("Каждая игра —\nотдельная глава.",color=Ink,fontSize=27.sp,fontWeight=FontWeight.ExtraBold,lineHeight=31.sp)
   Text("${yearCount} игр завершено в этом году",color=Muted,fontSize=13.sp)
   Row(Modifier.fillMaxWidth().height(100.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.Bottom) {
    monthCounts.forEach { count -> val h=if(count==0)5.dp else (12f+78f*count/maxMonth).dp; Box(Modifier.weight(1f).height(h).clip(RoundedCornerShape(topStart=7.dp,topEnd=7.dp)).background(Brush.verticalGradient(listOf(Color(0xFFC184FF),Color(0xFF6D35B5),Color(0x66552A91))))) }
   }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text("ЯНВ",color=Muted,fontSize=8.sp); Text("ИЮН",color=Muted,fontSize=8.sp); Text("ДЕК",color=Muted,fontSize=8.sp) }
   TextButton(onClick=stats) { Text("Открыть годовой отчёт  →",color=Color(0xFFD8B8FF),fontWeight=FontWeight.SemiBold) }
  } }
  Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
   Text("Быстрый доступ",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold)
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    QuickAction("Мои игры",Icons.Default.SportsEsports,gamesTab,Modifier.weight(1f))
    QuickAction("Желаемое",Icons.Default.Favorite,wishlist,Modifier.weight(1f))
    QuickAction("Персонажи",Icons.Default.Star,characters,Modifier.weight(1f))
    QuickAction("Отчёт",Icons.Default.BarChart,stats,Modifier.weight(1f))
   }
  }
  Row(verticalAlignment=Alignment.CenterVertically) { Text("Недавно в библиотеке",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold); Spacer(Modifier.weight(1f)); TextButton(onClick=gamesTab,contentPadding=PaddingValues(0.dp)) { Text("ВСЕ ИГРЫ →",color=Color(0xFFD8B8FF),fontSize=9.sp) } }
  if(games.isEmpty()) EmptyState(Icons.Default.SportsEsports,"Твоя история начинается здесь","Добавь первую игру вручную или найди её в онлайн-каталоге.","Добавить игру",add)
  else { games.take(4).forEach { GameRow(it) { open(it) } }; OutlinedButton(onClick=add,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(17.dp),border=BorderStroke(1.dp,Violet.copy(alpha=.65f)),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFD8B8FF))) { Icon(Icons.Default.Add,null); Spacer(Modifier.width(8.dp)); Text("Добавить игру") } }
  Spacer(Modifier.height(6.dp))
 }
}

@Composable private fun QuickAction(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,click:()->Unit,modifier:Modifier=Modifier) {
 Surface(onClick=click,modifier=modifier.height(92.dp),shape=RoundedCornerShape(17.dp),color=Color(0xB52A1D43),border=BorderStroke(1.dp,Color.White.copy(alpha=.11f))) {
  Column(Modifier.fillMaxSize().padding(7.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Icon(icon,null,tint=Color(0xFFD7B0FF),modifier=Modifier.size(23.dp)); Spacer(Modifier.height(7.dp)); Text(label,color=Ink,fontSize=9.sp,fontWeight=FontWeight.SemiBold,maxLines=1) }
 }
}

@Composable private fun EmptyState(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,subtitle:String,action:String,click:()->Unit) {
 GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(horizontal=22.dp,vertical=27.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
  Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF6F3AA0).copy(alpha=.28f)),contentAlignment=Alignment.Center) { Icon(icon,null,tint=Color(0xFFD7B0FF),modifier=Modifier.size(30.dp)) }
  Text(title,color=Ink,fontSize=16.sp,fontWeight=FontWeight.Bold)
  Text(subtitle,color=Muted,fontSize=11.sp,lineHeight=16.sp)
  Button(onClick=click,shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8747D7))) { Text(action) }
 } }
}

@Composable private fun Metric(label:String,value:String,icon:androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier) {
 GlassCard(modifier) { Column(Modifier.fillMaxWidth().padding(vertical=13.dp,horizontal=3.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
  Icon(icon,null,tint=Color(0xFFD8B8FF),modifier=Modifier.size(22.dp)); Text(value,color=Ink,fontSize=20.sp,fontWeight=FontWeight.ExtraBold); Text(label,color=Muted,fontSize=8.sp,fontWeight=FontWeight.Medium,maxLines=1)
 } }
}

@Composable private fun GamesPage(games:List<Game>,add:()->Unit,open:(Game)->Unit,title:String="Мои игры") {
 var filter by remember(title) { mutableStateOf("Все") }; var query by remember(title) { mutableStateOf("") }
 val filtered=games.filter { (filter=="Все" || it.status==filter) && (query.isBlank() || it.title.contains(query,ignoreCase=true)) }
 Column(Modifier.fillMaxSize().padding(horizontal=17.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(top=7.dp,bottom=8.dp)) {
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) { Text(title,color=Ink,fontSize=25.sp,fontWeight=FontWeight.ExtraBold); Text("${games.size} игр в коллекции",color=Muted,fontSize=11.sp) }
   IconButton(onClick=add) { Icon(Icons.Default.Add,null,tint=Color(0xFFC184FF),modifier=Modifier.size(29.dp)) }
  }
  OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Найти игру в библиотеке…",fontSize=12.sp)},leadingIcon={Icon(Icons.Default.Search,null,tint=Muted)},shape=RoundedCornerShape(16.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Violet,unfocusedBorderColor=Color.White.copy(alpha=.15f),focusedTextColor=Ink,unfocusedTextColor=Ink,cursorColor=Violet))
  Spacer(Modifier.height(10.dp))
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
   listOf("Все","Играю","Пройдена","Брошена","Хочу пройти").forEach { item -> FilterChip(selected=filter==item,onClick={filter=item},label={Text(item,fontSize=11.sp)},shape=RoundedCornerShape(13.dp),colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFF8A4BD1) ,selectedLabelColor=Ink)) }
  }
  if(filtered.isEmpty()) { Box(Modifier.fillMaxSize().padding(top=18.dp),contentAlignment=Alignment.TopCenter) { EmptyState(Icons.Default.SportsEsports,if(games.isEmpty())"Библиотека пока пуста" else "Ничего не найдено",if(games.isEmpty())"Добавь игру — и она появится в твоей истории." else "Попробуй изменить запрос или выбрать другой статус.",if(games.isEmpty())"Добавить игру" else "Сбросить фильтр",{if(games.isEmpty())add() else {query="";filter="Все"}}) } }
  else LazyColumn(modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=12.dp,bottom=18.dp)) { items(filtered,key={it.id}) { game -> GameRow(game) { open(game) } } }
 }
}

@Composable private fun GameRow(game:Game,click:()->Unit) {
 Surface(onClick=click,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),color=Color(0xB52A1D43),border=BorderStroke(1.dp,Color.White.copy(alpha=.10f)),shadowElevation=4.dp) {
  Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
   if(game.coverUrl.isNotBlank()) AsyncImage(model=game.coverUrl,contentDescription=game.title,modifier=Modifier.size(width=72.dp,height=82.dp).clip(RoundedCornerShape(12.dp)))
   else Box(Modifier.size(72.dp,82.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF8A5CC1),Color(0xFF30234E)))),contentAlignment=Alignment.Center) { Icon(Icons.Default.SportsEsports,null,tint=Ink,modifier=Modifier.size(29.dp)) }
   Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
    Text(game.title,color=Ink,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
    Text(listOf(game.releaseDate.take(4),game.genres,game.platforms).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{"Игровая история"},color=Muted,fontSize=10.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) { Surface(shape=RoundedCornerShape(8.dp),color=Color(0xFF8C55CB).copy(alpha=.22f)) { Text(game.status,color=Color(0xFFE0C8FF),fontSize=9.sp,modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp)) }; Text("${game.hours} ч",color=Muted,fontSize=10.sp) }
   }
   if(game.rating>0) Text("★ ${"%.1f".format(game.rating)}",color=Color(0xFFFFD18B),fontWeight=FontWeight.Bold,fontSize=12.sp) else Icon(Icons.Default.ChevronRight,null,tint=Muted)
  }
 }
}

@Composable private fun CatalogPage(query:String,onQuery:(String)->Unit,results:List<CatalogGame>,busy:Boolean,apiKey:String,message:String,search:()->Unit,add:(CatalogGame)->Unit) {
 Column(Modifier.fillMaxSize().padding(horizontal=17.dp)) {
  Text("Каталог игр",color=Ink,fontSize=25.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.padding(top=7.dp))
  Text(if(apiKey.isBlank())"Поиск по магазину Steam — без API-ключа" else "Поиск по каталогу RAWG",color=Muted,fontSize=11.sp)
  Spacer(Modifier.height(14.dp))
  Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
   OutlinedTextField(query,onQuery,modifier=Modifier.weight(1f),singleLine=true,placeholder={Text("Название игры…",fontSize=12.sp)},leadingIcon={Icon(Icons.Default.Search,null,tint=Muted)},shape=RoundedCornerShape(16.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Violet,unfocusedBorderColor=Color.White.copy(alpha=.18f),focusedTextColor=Ink,unfocusedTextColor=Ink,cursorColor=Violet))
   Button(onClick=search,enabled=!busy && query.isNotBlank(),modifier=Modifier.height(55.dp),shape=RoundedCornerShape(15.dp),contentPadding=PaddingValues(horizontal=15.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8747D7))) { Icon(Icons.Default.Search,null) }
  }
  if(apiKey.isBlank()) Text("RAWG API key необязателен: без него используется каталог Steam Store.",color=Color(0xFFD7B0FF),fontSize=10.sp,modifier=Modifier.padding(top=8.dp))
  if(message.isNotBlank()) Text(message,color=Color(0xFFFFC4A5),fontSize=11.sp,modifier=Modifier.padding(top=8.dp))
  if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=8.dp),color=Violet,trackColor=Color.White.copy(alpha=.08f))
  if(results.isEmpty() && !busy) { Spacer(Modifier.height(18.dp)); EmptyState(Icons.Default.TravelExplore,"Найди следующую игру","Ищи по названию. Добавляй игры в библиотеку одним нажатием — обложка и данные сохранятся автоматически.","Искать игры",search) }
  else LazyColumn(modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(top=14.dp,bottom=18.dp)) {
   items(results,key={it.source+it.id}) { item -> Surface(shape=RoundedCornerShape(17.dp),color=Color(0xB52A1D43),border=BorderStroke(1.dp,Color.White.copy(alpha=.10f))) {
    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
     if(item.cover.isNotBlank()) AsyncImage(model=item.cover,contentDescription=item.title,modifier=Modifier.size(width=78.dp,height=62.dp).clip(RoundedCornerShape(10.dp))) else Box(Modifier.size(78.dp,62.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF40305D)),contentAlignment=Alignment.Center) { Icon(Icons.Default.SportsEsports,null,tint=Muted) }
     Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(item.title,color=Ink,fontWeight=FontWeight.Bold,fontSize=12.sp,maxLines=2); Text(listOf(item.released.take(4),item.genres,item.platforms).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{if(item.source=="steamstore")"Steam Store" else "RAWG"},color=Muted,fontSize=9.sp,maxLines=1) }
     IconButton(onClick={add(item)}) { Icon(Icons.Default.AddCircle,null,tint=Color(0xFFC184FF),modifier=Modifier.size(27.dp)) }
    }
   } }
  }
 }
}

@Composable private fun CharactersPage(chars:List<FavoriteCharacter>,add:()->Unit,delete:(Long)->Unit) {
 Column(Modifier.fillMaxSize().padding(horizontal=17.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(top=12.dp,bottom=12.dp)) {
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) { Text("Любимые персонажи",color=Ink,fontSize=24.sp,fontWeight=FontWeight.ExtraBold); Text("Герои, которых не забыть · ${chars.size}",color=Muted,fontSize=11.sp) }
   IconButton(onClick=add) { Icon(Icons.Default.Add,null,tint=Color(0xFFC184FF),modifier=Modifier.size(29.dp)) }
  }
  if(chars.isEmpty()) EmptyState(Icons.Default.Favorite,"Здесь будут твои герои","Собирай персонажей из любимых игр, добавляй изображения и личные заметки.","Добавить персонажа",add)
  else androidx.compose.foundation.lazy.grid.LazyVerticalGrid(columns=androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(11.dp),horizontalArrangement=Arrangement.spacedBy(11.dp),contentPadding=PaddingValues(bottom=18.dp)) {
   items(chars.size,key={chars[it].id}) { index -> val character=chars[index]
    Surface(shape=RoundedCornerShape(18.dp),color=Color(0xB52A1D43),border=BorderStroke(1.dp,Color.White.copy(alpha=.10f))) {
     Column {
      if(character.imageUrl.isNotBlank()) AsyncImage(model=character.imageUrl,contentDescription=character.name,modifier=Modifier.fillMaxWidth().height(160.dp)) else Box(Modifier.fillMaxWidth().height(160.dp).background(Brush.linearGradient(listOf(Color(0xFF7543A7),Color(0xFF261A3C)))),contentAlignment=Alignment.Center) { Icon(Icons.Default.Person,null,tint=Color(0xFFD7B0FF),modifier=Modifier.size(56.dp)) }
      Column(Modifier.padding(11.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(character.name,color=Ink,fontWeight=FontWeight.Bold,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis); Text(character.gameTitle.ifBlank{"Игра не указана"},color=Muted,fontSize=10.sp,maxLines=1,overflow=TextOverflow.Ellipsis); if(character.note.isNotBlank()) Text(character.note,color=Muted,fontSize=9.sp,maxLines=2,overflow=TextOverflow.Ellipsis); TextButton(onClick={delete(character.id)},contentPadding=PaddingValues(0.dp)) { Icon(Icons.Default.DeleteOutline,null,tint=Muted,modifier=Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Удалить",color=Muted,fontSize=10.sp) } }
     }
    }
   }
  }
 }
}

@Composable private fun StatsPage(games:List<Game>,done:Int,hours:Int,yearGames:List<Game>,year:String) {
 val context=LocalContext.current
 val rated=yearGames.filter{it.rating>0}; val average=rated.map{it.rating}.average().takeIf{it.isFinite()} ?: 0.0
 val top=yearGames.filter{it.rating>0}.sortedByDescending{it.rating}.take(5)
 val monthCounts=(1..12).map{m->val p="$year-${m.toString().padStart(2,'0')}";games.count{it.completedAt.startsWith(p)}}
 val maxMonth=(monthCounts.maxOrNull() ?: 0).coerceAtLeast(1)
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=17.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
  Text("Твой год в играх",color=Ink,fontSize=26.sp,fontWeight=FontWeight.ExtraBold); Text("SAVEPOINT WRAPPED · ${year}",color=Color(0xFFD8B8FF),fontSize=10.sp,letterSpacing=2.2.sp)
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
   Text("ТВОЙ ИГРОВОЙ ГОД",color=Muted,fontSize=10.sp,letterSpacing=1.6.sp); Text("${yearGames.size}",color=Ink,fontSize=66.sp,fontWeight=FontWeight.ExtraBold,lineHeight=68.sp); Text("игр в твоей истории",color=Muted,fontSize=13.sp); Spacer(Modifier.height(9.dp))
   Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) { Metric("ЧАСОВ",yearGames.sumOf{it.hours}.toString(),Icons.Default.Schedule,Modifier.weight(1f)); Metric("СРЕДНЯЯ ОЦЕНКА","%.1f".format(average),Icons.Default.Star,Modifier.weight(1f)) }
  } }
  Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) { Metric("ВСЕГО ИГР",games.size.toString(),Icons.Default.SportsEsports,Modifier.weight(1f)); Metric("ПРОЙДЕНО",done.toString(),Icons.Default.EmojiEvents,Modifier.weight(1f)); Metric("ЧАСОВ",hours.toString(),Icons.Default.Schedule,Modifier.weight(1f)) }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
   Text("Твоя игровая активность",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold); Text("Завершённые игры по месяцам",color=Muted,fontSize=10.sp)
   Row(Modifier.fillMaxWidth().height(112.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.Bottom) { monthCounts.forEach{count->val h=if(count==0)5.dp else (10f+88f*count/maxMonth).dp; Box(Modifier.weight(1f).height(h).clip(RoundedCornerShape(topStart=5.dp,topEnd=5.dp)).background(Brush.verticalGradient(listOf(Color(0xFFC184FF),Color(0xFF7135B5)))))} }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("ЯНВ",color=Muted,fontSize=8.sp);Text("ИЮН",color=Muted,fontSize=8.sp);Text("ДЕК",color=Muted,fontSize=8.sp)}
  } }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
   Text("Топ твоих игр",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold)
   if(top.isEmpty()) Text("Добавляй оценки — здесь появится твой личный рейтинг.",color=Muted,fontSize=11.sp)
   top.forEachIndexed{index,g->Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
    Text("${index+1}",color=Color(0xFFD7B0FF),fontWeight=FontWeight.ExtraBold,fontSize=14.sp)
    if(g.coverUrl.isNotBlank()) AsyncImage(g.coverUrl,g.title,Modifier.size(38.dp,46.dp).clip(RoundedCornerShape(7.dp)))
    Column(Modifier.weight(1f)){Text(g.title,color=Ink,fontSize=11.sp,fontWeight=FontWeight.SemiBold,maxLines=1);Text("${g.hours} ч · ${g.status}",color=Muted,fontSize=9.sp)}
    Text("★ ${"%.1f".format(g.rating)}",color=Color(0xFFFFD18B),fontSize=11.sp,fontWeight=FontWeight.Bold)
   }}
  } }
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
   Text("Статусы библиотеки",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold)
   listOf("Пройдена","Играю","Брошена","Хочу пройти").forEach{status->val count=games.count{it.status==status};Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
    Row{Text(status,color=Muted,fontSize=11.sp);Spacer(Modifier.weight(1f));Text(count.toString(),color=Ink,fontSize=11.sp,fontWeight=FontWeight.SemiBold)}
    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha=.08f))){if(games.isNotEmpty())Box(Modifier.fillMaxWidth(count.toFloat()/games.size).fillMaxHeight().background(Brush.horizontalGradient(listOf(Violet,Color(0xFF7440B4))),CircleShape))}
   }}
  } }
  OutlinedButton(onClick={val text="SAVEPOINT WRAPPED ${year}\nИгры: ${yearGames.size}\nЧасы: ${yearGames.sumOf{it.hours}}\nСредняя оценка: %.1f".format(average)+"\nТоп: "+top.joinToString{it.title};val intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply{type="text/plain";putExtra(android.content.Intent.EXTRA_TEXT,text)};context.startActivity(android.content.Intent.createChooser(intent,"Поделиться игровым годом"))},modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(15.dp),border=BorderStroke(1.dp,Violet.copy(alpha=.65f)),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color(0xFFD8B8FF))){Icon(Icons.Default.Share,null);Spacer(Modifier.width(8.dp));Text("Поделиться итогами года")}
  Spacer(Modifier.height(8.dp))
 }
}
@Composable private fun SettingsPage(rawg:String,onRawg:(String)->Unit,steam:String,onSteam:(String)->Unit,profile:String,onProfile:(String)->Unit,importing:Boolean,importSteam:()->Unit,message:String) {
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text("Настройки и интеграции",color=Ink,fontSize=22.sp,fontWeight=FontWeight.Bold)
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
   Text("Игровой каталог RAWG",color=Ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
   Text("Необязательно: без ключа каталог ищет игры через Steam Store. RAWG добавляет расширенные метаданные.",color=Muted,fontSize=11.sp)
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
  GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text("SAVEPOINT 0.5.0",color=Ink,fontWeight=FontWeight.Bold); Text("Локальная библиотека · Steam · RAWG · SAVEPOINT Wrapped",color=Muted,fontSize=11.sp) } }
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
