package com.nozomilaq.savepoint.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Game::class, FavoriteCharacter::class, GameSession::class], version = 4, exportSchema = false)
abstract class SavepointDatabase : RoomDatabase() {
    abstract fun games(): GameDao
    abstract fun characters(): CharacterDao
    abstract fun sessions(): SessionDao

    companion object {
        @Volatile private var instance: SavepointDatabase? = null
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE games_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, status TEXT NOT NULL,
                    hours INTEGER NOT NULL, rating REAL NOT NULL, review TEXT NOT NULL, coverUrl TEXT NOT NULL,
                    description TEXT NOT NULL, genres TEXT NOT NULL, platforms TEXT NOT NULL, releaseDate TEXT NOT NULL,
                    startedAt TEXT NOT NULL, completedAt TEXT NOT NULL, source TEXT NOT NULL, externalId TEXT NOT NULL
                )""")
                db.execSQL("""INSERT INTO games_new
                    (id,title,status,hours,rating,review,coverUrl,description,genres,platforms,releaseDate,startedAt,completedAt,source,externalId)
                    SELECT id,title,status,hours,rating,'','','','','','','','','manual','' FROM games""")
                db.execSQL("DROP TABLE games")
                db.execSQL("ALTER TABLE games_new RENAME TO games")
                db.execSQL("""CREATE TABLE IF NOT EXISTS characters (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL,
                    gameTitle TEXT NOT NULL, imageUrl TEXT NOT NULL, note TEXT NOT NULL
                )""")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE games ADD COLUMN playtimeMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""CREATE TABLE IF NOT EXISTS game_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, gameId INTEGER NOT NULL,
                    date TEXT NOT NULL, minutes INTEGER NOT NULL, note TEXT NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_game_sessions_gameId ON game_sessions(gameId)")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN headerImageUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN screenshotsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE games ADD COLUMN moviesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE games ADD COLUMN minimumRequirements TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN recommendedRequirements TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN developers TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN publishers TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN metacritic INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE games ADD COLUMN website TEXT NOT NULL DEFAULT ''")
            }
        }
        fun get(context: Context): SavepointDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, SavepointDatabase::class.java, "savepoint.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
