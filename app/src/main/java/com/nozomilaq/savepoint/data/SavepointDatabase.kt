package com.nozomilaq.savepoint.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
@Database(entities = [Game::class], version = 1, exportSchema = false)
abstract class SavepointDatabase : RoomDatabase() {
 abstract fun games(): GameDao
 companion object {
  @Volatile private var instance: SavepointDatabase? = null
  fun get(context: Context): SavepointDatabase = instance ?: synchronized(this) {
   instance ?: Room.databaseBuilder(context.applicationContext, SavepointDatabase::class.java, "savepoint.db").build().also { instance = it }
  }
 }
}
