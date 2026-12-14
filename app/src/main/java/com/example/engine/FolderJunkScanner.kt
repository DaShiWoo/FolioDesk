package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

enum class JunkCategory {
    EXACT_DUPLICATE,
    SIMILAR_COPY,
    TEMP_JUNK,
    EMPTY_FILE,
    LARGE_FILE
}

data class ScannedFileItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: JunkCategory,
    val reason: String,
    val groupKey: String = ""
)

data class FolderAuditResult(
    val folderName: String,
    val folderUri: Uri,
    val totalFilesScanned: Int,
    val totalBytesScanned: Long,
    val findings: List<ScannedFileItem>
) {
    val reclaimableBytes: Long
        get() = findings
            .filter { it.category != JunkCategory.LARGE_FILE }
            .sumOf { it.sizeBytes }

    val duplicatesCount: Int
        get() = findings.count { it.category == JunkCategory.EXACT_DUPLICATE }

    fun toAnonymizedSummary(): String = buildString {
        appendLine("Folder: $folderName")
        appendLine("Total files scanned: $totalFilesScanned (${formatBytes(totalBytesScanned)})")
        appendLine("Reclaimable junk/duplicates: ${formatBytes(reclaimableBytes)}")
        JunkCategory.entries.forEach { cat ->
            val list = findings.filter { it.category == cat }
            if (list.isNotEmpty()) {
                appendLine("${cat.name}: ${list.size} files (${formatBytes(list.sumOf { it.sizeBytes })})")
                list.take(6).forEach { f ->
                    appendLine("  - ${f.name} (${formatBytes(f.sizeBytes)}) [${f.reason}]")
                }
            }
        }
    }
}

object FolderJunkScanner {

    private val TEMP_EXTENSIONS = setOf(
        "tmp", "temp", "bak", "old", "log", "cache", "crdownload", "part", "dmp", "swp", "chk"
    )
    private val TEMP_EXACT_NAMES = setOf(".ds_store", "thumbs.db", "desktop.ini")
    private val COPY_NAME_REGEX = Regex("""(\s*\(\d+\)|\s*-\s*copy|\s*_copy|\s*копія)(\.[^.]+)?$""", RegexOption.IGNORE_CASE)
    private const val LARGE_FILE_THRESHOLD = 5L * 1024L * 1024L

    private data class RawTreeFile(
        val uri: Uri,
        val name: String,
        val size: Long,
        val modified: Long
    )

    suspend fun scanFolderTree(
        context: Context,
        treeUri: Uri,
        isUk: Boolean,
        onProgress: (Int) -> Unit = {}
    ): FolderAuditResult = withContext(Dispatchers.IO) {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val folderName = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Selected Folder" }
        val allFiles = mutableListOf<RawTreeFile>()

        collectFilesRecursive(context, treeUri, rootDocId, allFiles, maxFiles = 600, onProgress = onProgress)

        val findings = mutableListOf<ScannedFileItem>()
        val flaggedUris = mutableSetOf<Uri>()

        // 1. Empty 0-byte files
        allFiles.filter { it.size == 0L }.forEach { f ->
            flaggedUris.add(f.uri)
            findings.add(
                ScannedFileItem(
                    uri = f.uri,
                    name = f.name,
                    sizeBytes = 0L,
                    lastModified = f.modified,
                    category = JunkCategory.EMPTY_FILE,
                    reason = if (isUk) "Порожній файл (0 байт)" else "Empty 0-byte file"
                )
            )
        }

        // 2. Temporary / junk files
        allFiles.filter { it.uri !in flaggedUris }.forEach { f ->
            val lower = f.name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            if (lower in TEMP_EXACT_NAMES || ext in TEMP_EXTENSIONS || lower.startsWith("~$")) {
                flaggedUris.add(f.uri)
                findings.add(
                    ScannedFileItem(
                        uri = f.uri,
                        name = f.name,
                        sizeBytes = f.size,
                        lastModified = f.modified,
                        category = JunkCategory.TEMP_JUNK,
                        reason = if (isUk) "Тимчасовий або системний файл" else "Temporary or system junk file"
                    )
                )
            }
        }

        // 3. Exact Duplicates via SHA-256 (only hash files sharing identical non-zero size <= 25MB)
        val sizeGroups = allFiles
            .filter { it.size in 1L..(25L * 1024L * 1024L) }
            .groupBy { it.size }
            .filter { it.value.size > 1 }

        for ((_, group) in sizeGroups) {
            val byHash = mutableMapOf<String, MutableList<RawTreeFile>>()
            for (f in group) {
                val hash = sha256(context, f.uri) ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(f)
            }
            for ((hash, dupes) in byHash) {
                if (dupes.size > 1) {
                    val sorted = dupes.sortedByDescending { it.modified }
                    val original = sorted.first()
                    sorted.drop(1).forEach { dup ->
                        if (dup.uri !in flaggedUris) {
                            flaggedUris.add(dup.uri)
                            findings.add(
                                ScannedFileItem(
                                    uri = dup.uri,
                                    name = dup.name,
                                    sizeBytes = dup.size,
                                    lastModified = dup.modified,
                                    category = JunkCategory.EXACT_DUPLICATE,
                                    reason = if (isUk) "Дублікат «${original.name}»" else "Duplicate of \"${original.name}\"",
                                    groupKey = hash.take(10)
                                )
                            )
                        }
                    }
                }
            }
        }

        // 4. Similar copy names
        allFiles.filter { it.uri !in flaggedUris && COPY_NAME_REGEX.containsMatchIn(it.name) }.forEach { f ->
            flaggedUris.add(f.uri)
            findings.add(
                ScannedFileItem(
                    uri = f.uri,
                    name = f.name,
                    sizeBytes = f.size,
                    lastModified = f.modified,
                    category = JunkCategory.SIMILAR_COPY,
                    reason = if (isUk) "Схоже на повторне завантаження / копію" else "Likely redundant copy/download"
                )
            )
        }

        // 5. Large files (> 5 MB)
        allFiles.filter { it.size >= LARGE_FILE_THRESHOLD && it.uri !in flaggedUris }
            .sortedByDescending { it.size }
            .take(25)
            .forEach { f ->
                findings.add(
                    ScannedFileItem(
                        uri = f.uri,
                        name = f.name,
                        sizeBytes = f.size,
                        lastModified = f.modified,
                        category = JunkCategory.LARGE_FILE,
                        reason = if (isUk) "Великий файл (${formatBytes(f.size)})" else "Large file (${formatBytes(f.size)})"
                    )
                )
            }

        FolderAuditResult(
            folderName = folderName,
            folderUri = treeUri,
            totalFilesScanned = allFiles.size,
            totalBytesScanned = allFiles.sumOf { it.size },
            findings = findings
        )
    }

    suspend fun deleteSelectedFiles(context: Context, uris: Collection<Uri>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (uri in uris) {
            val ok = runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)
            if (ok) deleted++
        }
        deleted
    }

    private fun collectFilesRecursive(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<RawTreeFile>,
        maxFiles: Int,
        depth: Int = 0,
        onProgress: (Int) -> Unit
    ) {
        if (depth > 5 || out.size >= maxFiles) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext() && out.size < maxFiles) {
                    val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "file" else "file"
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val mod = if (modCol >= 0) cursor.getLong(modCol) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectFilesRecursive(context, treeUri, docId, out, maxFiles, depth + 1, onProgress)
                    } else {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out.add(RawTreeFile(docUri, name, size, mod))
                        if (out.size % 10 == 0) onProgress(out.size)
                    }
                }
            }
        }
    }

    private fun sha256(context: Context, uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16 * 1024)
            var read = input.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        } ?: return null
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}
