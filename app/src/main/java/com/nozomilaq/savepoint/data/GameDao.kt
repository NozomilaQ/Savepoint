package com.nozomilaq.savepoint.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY id DESC") fun observeAll(): Flow<List<Game>>
    @Query("SELECT * FROM games ORDER BY id DESC") suspend fun getAll(): List<Game>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(game: Game): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(games: List<Game>)
    @Update suspend fun update(game: Game)
    @Query("DELETE FROM games") suspend fun clear()
    @Query("DELETE FROM games WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM games WHERE externalId = :externalId LIMIT 1") suspend fun findExternal(externalId: String): Game?
}

@Dao
interface CharacterDao {
    @Query("SELECT * FROM characters ORDER BY id DESC") fun observeAll(): Flow<List<FavoriteCharacter>>
    @Query("SELECT * FROM characters ORDER BY id DESC") suspend fun getAll(): List<FavoriteCharacter>
    @Insert suspend fun insert(character: FavoriteCharacter): Long
    @Insert suspend fun insertAll(characters: List<FavoriteCharacter>)
    @Update suspend fun update(character: FavoriteCharacter)
    @Query("DELETE FROM characters") suspend fun clear()
    @Query("DELETE FROM characters WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM game_sessions WHERE gameId = :gameId ORDER BY date DESC, id DESC") fun observeForGame(gameId: Long): Flow<List<GameSession>>
    @Query("SELECT * FROM game_sessions ORDER BY date DESC, id DESC") fun observeAll(): Flow<List<GameSession>>
    @Query("SELECT * FROM game_sessions ORDER BY date DESC, id DESC") suspend fun getAll(): List<GameSession>
    @Insert suspend fun insert(session: GameSession): Long
    @Insert suspend fun insertAll(sessions: List<GameSession>)
    @Query("DELETE FROM game_sessions") suspend fun clear()
    @Query("DELETE FROM game_sessions WHERE id = :id") suspend fun delete(id: Long)
}
