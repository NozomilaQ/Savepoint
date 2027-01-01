package com.nozomilaq.savepoint.data
import androidx.room.Entity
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
 val externalId: String = ""
)
@Entity(tableName = "characters")
data class FavoriteCharacter(
 @PrimaryKey(autoGenerate = true) val id: Long = 0,
 val name: String,
 val gameTitle: String = "",
 val imageUrl: String = "",
 val note: String = ""
)
