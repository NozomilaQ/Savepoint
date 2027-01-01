package com.nozomilaq.savepoint.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao interface GameDao {
 @Query("SELECT * FROM games ORDER BY id DESC") fun observeAll(): Flow<List<Game>>
 @Insert suspend fun insert(game: Game)
 @Query("DELETE FROM games WHERE id = :id") suspend fun delete(id: Long)
}
