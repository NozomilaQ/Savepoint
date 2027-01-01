package com.nozomilaq.savepoint.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class Game(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val status: String = "Хочу пройти",
    val hours: Int = 0,
    val rating: Double = 0.0,
    val review: String = "",
    val coverUrl: String = "",
    val description: String = "",
    val genres: String = "",
    val platforms: String = "",
    val releaseDate: String = "",
    val startedAt: String = "",
    val completedAt: String = "",
    val source: String = "manual",
    val externalId: String = "",
    val isFavorite: Boolean = false,
    val playtimeMinutes: Int = 0,
    val headerImageUrl: String = "",
    val screenshotsJson: String = "[]",
    val moviesJson: String = "[]",
    val minimumRequirements: String = "",
    val recommendedRequirements: String = "",
    val developers: String = "",
    val publishers: String = "",
    val metacritic: Int = 0,
    val website: String = ""
)

@Entity(tableName = "characters")
data class FavoriteCharacter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val gameTitle: String = "",
    val imageUrl: String = "",
    val note: String = ""
)

@Entity(tableName = "game_sessions", indices = [Index("gameId")])
data class GameSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val date: String,
    val minutes: Int,
    val note: String = ""
)
