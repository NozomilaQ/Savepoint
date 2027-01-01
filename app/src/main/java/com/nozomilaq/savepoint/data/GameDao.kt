package com.nozomilaq.savepoint.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao interface GameDao {
 @Query("SELECT * FROM games ORDER BY id DESC") fun observeAll(): Flow<List<Game>>
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(game: Game): Long
 @Update suspend fun update(game: Game)
 @Query("DELETE FROM games WHERE id = :id") suspend fun delete(id: Long)
 @Query("SELECT * FROM games WHERE externalId = :externalId LIMIT 1") suspend fun findExternal(externalId: String): Game?
}
@Dao interface CharacterDao {
 @Query("SELECT * FROM characters ORDER BY id DESC") fun observeAll(): Flow<List<FavoriteCharacter>>
 @Insert suspend fun insert(character: FavoriteCharacter)
 @Query("DELETE FROM characters WHERE id = :id") suspend fun delete(id: Long)
}
