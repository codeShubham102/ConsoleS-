package com.example.system

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.example.data.RomEntity
import com.example.engine.PlayStationCoreCatalog
import com.example.model.ConsolePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans phone storage folders or individual picked files granted via Android Storage Access Framework
 * (ACTION_OPEN_DOCUMENT / ACTION_OPEN_DOCUMENT_TREE) for:
 * - Real PlayStation ROMs: PSP (.iso, .cso, .pbp), PS1 (.bin, .cue, .chd, .img, .mdf, .m3u), PS2 (.iso, .chd, .isz)
 * - Retro Cartridges: CHIP-8 / Super-CHIP (.ch8, .c8, .sc8, .rom)
 */
object UsbOtgRomScanner {

    private val cartridgeExtensions = setOf("ch8", "c8", "sc8", "rom")
    private val supportedExtensions = cartridgeExtensions + PlayStationCoreCatalog.allPlayStationExtensions

    data class ScanResult(
        val volumeLabel: String,
        val roms: List<RomEntity>
    )

    suspend fun loadSingleCartridge(context: Context, documentUri: Uri): RomEntity? = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            var displayName = documentUri.lastPathSegment?.substringAfterLast('/') ?: "Game.iso"
            var sizeBytes = 0L
            context.contentResolver.query(documentUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in supportedExtensions) return@withContext null

            val detectedPs = PlayStationCoreCatalog.detectSystemForFile(displayName, "", sizeBytes)
            val platform = detectedPs?.platform ?: ConsolePlatform.CARTRIDGE

            RomEntity(
                uriString = documentUri.toString(),
                title = cleanRomTitle(displayName),
                platformCode = platform.name,
                fileExtension = ext,
                sizeBytes = sizeBytes,
                folderName = detectedPs?.shortCode ?: "Retro Cartridge",
                treeUriString = "single_game"
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed reading picked ROM $documentUri: ${err.message}")
        }.getOrNull()
    }

    suspend fun scanTreeUri(context: Context, treeUri: Uri): ScanResult = withContext(Dispatchers.IO) {
        val discovered = mutableListOf<RomEntity>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext ScanResult("Phone Storage", emptyList())

        val volumeLabel = extractVolumeLabel(rootDocId)

        traverseDirectory(
            context = context,
            treeUri = treeUri,
            parentDocId = rootDocId,
            parentFolderName = volumeLabel,
            depth = 0,
            out = discovered
        )

        ScanResult(
            volumeLabel = volumeLabel,
            roms = discovered.distinctBy { it.uriString }
        )
    }

    private fun traverseDirectory(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        parentFolderName: String,
        depth: Int,
        out: MutableList<RomEntity>
    ) {
        if (depth > 3 || out.size >= 400) return

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext() && out.size < 400) {
                    val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol) ?: continue else continue
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L

                    if (displayName.startsWith(".")) continue

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        traverseDirectory(
                            context = context,
                            treeUri = treeUri,
                            parentDocId = docId,
                            parentFolderName = displayName,
                            depth = depth + 1,
                            out = out
                        )
                    } else {
                        val ext = displayName.substringAfterLast('.', "").lowercase()
                        if (ext in supportedExtensions) {
                            val detectedPs = PlayStationCoreCatalog.detectSystemForFile(
                                fileName = displayName,
                                folderName = parentFolderName,
                                sizeBytes = size
                            )
                            val platform = detectedPs?.platform ?: ConsolePlatform.CARTRIDGE
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            out.add(
                                RomEntity(
                                    uriString = docUri.toString(),
                                    title = cleanRomTitle(displayName),
                                    platformCode = platform.name,
                                    fileExtension = ext,
                                    sizeBytes = size,
                                    folderName = parentFolderName,
                                    treeUriString = treeUri.toString()
                                )
                            )
                        }
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed scanning $parentDocId: ${err.message}")
        }
    }

    private fun cleanRomTitle(fileName: String): String {
        val withoutExt = fileName.substringBeforeLast('.')
        return withoutExt
            .replace(Regex("\\s*\\([^)]*\\)"), "")
            .replace(Regex("\\s*\\[[^]]*]"), "")
            .replace('_', ' ')
            .trim()
            .ifBlank { withoutExt }
    }

    private fun extractVolumeLabel(docId: String): String {
        val parts = docId.split(":")
        val volume = parts.firstOrNull().orEmpty()
        val pathTail = parts.getOrNull(1)?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        return when {
            pathTail != null -> "Folder • $pathTail"
            volume.equals("primary", ignoreCase = true) -> "Phone Storage"
            volume.isNotBlank() -> "Storage ($volume)"
            else -> "Phone Storage"
        }
    }

    private const val TAG = "ConsoleRomScanner"
}
