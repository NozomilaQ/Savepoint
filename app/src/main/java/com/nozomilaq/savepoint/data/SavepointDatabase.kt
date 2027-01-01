package com.nozomilaq.savepoint.data
import android.content.Context
import androidx.room.*
@Database(entities = [Game::class, FavoriteCharacter::class], version = 2, exportSchema = false)
abstract class SavepointDatabase : RoomDatabase() {
 abstract fun games(): GameDao
 abstract fun characters(): CharacterDao
 companion object {
  @Volatile private var instance: SavepointDatabase? = null
  private val MIGRATION_1_2 = object : Migration(1,2) {
   override fun migrate(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE games ADD COLUMN review TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN coverUrl TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN description TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN genres TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN platforms TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN releaseDate TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN startedAt TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN completedAt TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE games ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'")
    db.execSQL("ALTER TABLE games ADD COLUMN externalId TEXT NOT NULL DEFAULT ''")
    db.execSQL("CREATE TABLE IF NOT EXISTS characters (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, gameTitle TEXT NOT NULL, imageUrl TEXT NOT NULL, note TEXT NOT NULL)")
   }
  }
  fun get(context: Context): SavepointDatabase = instance ?: synchronized(this) {
   instance ?: Room.databaseBuilder(context.applicationContext, SavepointDatabase::class.java, "savepoint.db").addMigrations(MIGRATION_1_2).build().also { instance = it }
  }
 }
}
