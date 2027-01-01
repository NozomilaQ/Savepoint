package com.nozomilaq.savepoint.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "games")
data class Game(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val status: String = "Играю", val hours: Int = 0, val rating: Double = 0.0)
