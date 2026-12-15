package com.example.system

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.example.data.RomEntity
import com.example.model.ConsolePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans mounted USB OTG drives (FAT32, exFAT, NTFS) or local folders granted through
 * Android Storage Access Framework (ACTION_OPEN_DOCUMENT_TREE) using fast DocumentsContract queries.
 */
object UsbOtgRomScanner {

    private val supportedExtensions = setOf("iso", "cso", "pbp", "chd", "pkg", "bin", "cue")

    data class ScanResult(
        val volumeLabel: String,
        val roms: List<RomEntity>
    )

    suspend fun scanTreeUri(context: Context, treeUri: Uri): ScanResult = withContext(Dispatchers.IO) {
        val discovered = mutableListOf<RomEntity>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext ScanResult("USB Storage", emptyList())

        val volumeLabel = extractVolumeLabel(rootDocId)
        val rootHint = detectPlatformFromFolderName(rootDocId)

        traverseDirectory(
            context = context,
            treeUri = treeUri,
            parentDocId = rootDocId,
            parentFolderName = volumeLabel,
            inheritedPlatform = rootHint,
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
        inheritedPlatform: ConsolePlatform?,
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
                        val nextPlatform = detectPlatformFromFolderName(displayName) ?: inheritedPlatform
                        traverseDirectory(
                            context = context,
                            treeUri = treeUri,
                            parentDocId = docId,
                            parentFolderName = displayName,
                            inheritedPlatform = nextPlatform,
                            depth = depth + 1,
                            out = out
                        )
                    } else {
                        val ext = displayName.substringAfterLast('.', "").lowercase()
                        if (ext in supportedExtensions) {
                            val platform = inheritedPlatform ?: inferPlatform(ext, displayName, size)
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

    private fun detectPlatformFromFolderName(name: String): ConsolePlatform? {
        val upper = name.uppercase()
        return when {
            upper.contains("PS4") || upper.contains("ORBIS") -> ConsolePlatform.PS4
            upper.contains("PS3") || upper.contains("RPCS") -> ConsolePlatform.PS3
            upper.contains("PS2") || upper.contains("PCSX2") -> ConsolePlatform.PS2
            upper.contains("PSP") || upper.contains("PPSSPP") -> ConsolePlatform.PSP
            upper.contains("PS1") || upper.contains("PSX") || upper.contains("PSONE") -> ConsolePlatform.PS1
            else -> null
        }
    }

    private fun inferPlatform(ext: String, fileName: String, sizeBytes: Long): ConsolePlatform {
        val upper = fileName.uppercase()
        if (upper.contains("PS4")) return ConsolePlatform.PS4
        if (upper.contains("PS3")) return ConsolePlatform.PS3
        if (upper.contains("PS2")) return ConsolePlatform.PS2
        if (upper.contains("PSP")) return ConsolePlatform.PSP
        if (upper.contains("PS1") || upper.contains("PSX")) return ConsolePlatform.PS1

        return when (ext) {
            "cso" -> ConsolePlatform.PSP
            "pbp" -> ConsolePlatform.PSP
            "pkg" -> if (sizeBytes > 6_000_000_000L) ConsolePlatform.PS4 else ConsolePlatform.PS3
            "cue", "bin" -> ConsolePlatform.PS1
            "chd" -> if (sizeBytes > 900_000_000L) ConsolePlatform.PS2 else ConsolePlatform.PS1
            "iso" -> when {
                sizeBytes > 5_000_000_000L -> ConsolePlatform.PS3
                sizeBytes > 1_800_000_000L -> ConsolePlatform.PS2
                else -> ConsolePlatform.PSP
            }
            else -> ConsolePlatform.PS1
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
            pathTail != null -> "USB • $pathTail"
            volume.equals("primary", ignoreCase = true) -> "Internal Storage"
            volume.isNotBlank() -> "USB OTG ($volume)"
            else -> "USB OTG Drive"
        }
    }

    private const val TAG = "UsbOtgRomScanner"
}
