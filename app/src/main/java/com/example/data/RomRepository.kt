package com.example.data

import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.TileKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RomRepository(private val romDao: RomDao) {

    val cachedRoms: Flow<List<GameTileItem>> = romDao.observeAllRoms().map { entities ->
        entities.map { entity ->
            val platform = runCatching { ConsolePlatform.valueOf(entity.platformCode) }
                .getOrDefault(ConsolePlatform.PS1)
            GameTileItem(
                id = "rom_${entity.uriString.hashCode()}",
                title = entity.title,
                subtitle = "${platform.label} • .${entity.fileExtension.uppercase()} • ${formatFileSize(entity.sizeBytes)}",
                platform = platform,
                kind = TileKind.LOCAL_ROM,
                uriString = entity.uriString,
                fileExtension = entity.fileExtension,
                sizeBytes = entity.sizeBytes,
                folderName = entity.folderName,
                lastPlayedMs = entity.lastPlayedMs
            )
        }
    }

    suspend fun replaceForTree(treeUriString: String, roms: List<RomEntity>) {
        romDao.deleteByTreeUri(treeUriString)
        if (roms.isNotEmpty()) {
            romDao.upsertAll(roms)
        }
    }

    suspend fun markPlayed(uriString: String) {
        romDao.updateLastPlayed(uriString, System.currentTimeMillis())
    }

    suspend fun clearAll() {
        romDao.clearAll()
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return "USB OTG"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format("%.2f GB", mb / 1024.0)
            } else {
                String.format("%.0f MB", mb)
            }
        }
    }
}
