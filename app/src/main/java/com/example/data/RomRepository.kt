package com.example.data

import com.example.engine.PlayStationCoreCatalog
import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.TileKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RomRepository(private val romDao: RomDao) {

    val cachedRoms: Flow<List<GameTileItem>> = romDao.observeAllRoms().map { entities ->
        entities.map { entity ->
            val platform = runCatching { ConsolePlatform.valueOf(entity.platformCode) }
                .getOrDefault(ConsolePlatform.CARTRIDGE)
            val psSystem = PlayStationCoreCatalog.fromPlatform(platform)
            val isPlayStation = psSystem != null

            GameTileItem(
                id = "${if (isPlayStation) "ps" else "cart"}_${entity.uriString.hashCode()}",
                title = entity.title,
                subtitle = if (psSystem != null) {
                    "${psSystem.shortCode} • ${psSystem.coreDisplayName} • .${entity.fileExtension.uppercase()} • ${formatFileSize(entity.sizeBytes)}"
                } else {
                    "Retro Cartridge • .${entity.fileExtension.uppercase()} • ${formatFileSize(entity.sizeBytes)}"
                },
                platform = platform,
                kind = if (isPlayStation) TileKind.LOCAL_PLAYSTATION_ROM else TileKind.LOCAL_CARTRIDGE,
                uriString = entity.uriString,
                fileExtension = entity.fileExtension,
                sizeBytes = entity.sizeBytes,
                folderName = entity.folderName,
                lastPlayedMs = entity.lastPlayedMs
            )
        }
    }

    suspend fun upsertSingle(rom: RomEntity) {
        romDao.upsertAll(listOf(rom))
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
            if (bytes <= 0L) return "Local ROM"
            if (bytes < 1024L * 1024L) {
                val kb = (bytes / 1024.0).coerceAtLeast(1.0)
                return String.format("%.0f KB", kb)
            }
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format("%.2f GB", mb / 1024.0)
            } else {
                String.format("%.0f MB", mb)
            }
        }
    }
}
