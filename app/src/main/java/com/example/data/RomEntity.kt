package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_roms")
data class RomEntity(
    @PrimaryKey val uriString: String,
    val title: String,
    val platformCode: String,
    val fileExtension: String,
    val sizeBytes: Long,
    val folderName: String,
    val treeUriString: String,
    val lastPlayedMs: Long = 0L
)
