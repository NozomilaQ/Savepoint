package com.nozomilaq.savepoint.data
import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
@Database(entities = [Game::class, FavoriteCharacter::class], version = 2, exportSchema = false)
abstract class SavepointDatabase : RoomDatabase() {
 abstract fun games(): GameDao
 abstract fun characters(): CharacterDao
 companion object {
  @Volatile private var instance: SavepointDatabase? = null
  private val MIGRATION_1_2 = object : Migration(1,2) {
   override fun migrate(db: SupportSQLiteDatabase) {
    db.execSQL("""CREATE TABLE games_new (
     id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
     title TEXT NOT NULL,
     status TEXT NOT NULL,
     hours INTEGER NOT NULL,
     rating REAL NOT NULL,
     review TEXT NOT NULL,
     coverUrl TEXT NOT NULL,
     description TEXT NOT NULL,
     genres TEXT NOT NULL,
     platforms TEXT NOT NULL,
     releaseDate TEXT NOT NULL,
     startedAt TEXT NOT NULL,
     completedAt TEXT NOT NULL,
     source TEXT NOT NULL,
     externalId TEXT NOT NULL
    )""")
    db.execSQL("""INSERT INTO games_new (id,title,status,hours,rating,review,coverUrl,description,genres,platforms,releaseDate,startedAt,completedAt,source,externalId)
     SELECT id,title,status,hours,rating,'','','','','','','','','manual','' FROM games""")
    db.execSQL("DROP TABLE games")
    db.execSQL("ALTER TABLE games_new RENAME TO games")
    db.execSQL("CREATE TABLE IF NOT EXISTS characters (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, gameTitle TEXT NOT NULL, imageUrl TEXT NOT NULL, note TEXT NOT NULL)")
   }
  }
  fun get(context: Context): SavepointDatabase = instance ?: synchronized(this) {
   instance ?: Room.databaseBuilder(context.applicationContext, SavepointDatabase::class.java, "savepoint.db").addMigrations(MIGRATION_1_2).build().also { instance = it }
  }
 }
}
