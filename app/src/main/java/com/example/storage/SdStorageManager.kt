package com.example.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.system.Os
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.example.data.CoreRepository
import com.example.data.local.CoreDatabase
import com.example.data.local.CorePreferences
import com.example.data.local.LogNivel
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class SdVolumeInfo(
    val uuid: String?,
    val label: String,
    val state: String,
    val isMounted: Boolean,
    val isReadOnly: Boolean,
    val freeBytes: Long?,
    val totalBytes: Long?,
    val path: String?,
)

data class SdFileEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val uriString: String,
)

data class StorageStats(
    val dbBytes: Long = 0L,
    val walBytes: Long = 0L,
    val sdFreeBytes: Long? = null,
    val sdTotalBytes: Long? = null,
    val sdDetected: Boolean = false,
    val sdVolumeLabel: String = "Sin Micro SD",
    val sdReadOnly: Boolean = false,
    val dbLocationLabel: String = "",
    val dbPath: String = "",
    val detectedVolumes: List<SdVolumeInfo> = emptyList(),
    val safFiles: List<SdFileEntry> = emptyList(),
    val safFilesSourceLabel: String = "",
    val safCanWrite: Boolean = false,
    val safFilesError: String? = null,
)

data class BackupResult(
    val fileName: String,
    val sizeBytes: Long,
    val sha256Short: String,
    val destinationLabel: String,
    val timestamp: Long,
)

/**
 * Gestor estricto y compatible con Play Policy (sin permisos amplios de almacenamiento):
 * - Detecta tarjetas Micro SD físicas o virtuales en tiempo real vía StorageManager + getExternalFilesDirs.
 * - Abre el selector SAF directamente en la Micro SD detectada (StorageVolume.createOpenDocumentTreeIntent).
 * - Lee espacio real con StatFs / Os.fstatvfs (sin reportar almacenamiento interno como Micro SD).
 * - Lista archivos reales del directorio SAF vinculado o de la carpeta propia en la SD.
 */
class SdStorageManager(
    private val context: Context,
    private val database: CoreDatabase,
    private val repository: CoreRepository,
    private val preferences: CorePreferences,
) {
    /**
     * Persiste el permiso SAF. Si la Micro SD está montada en solo lectura,
     * cae de forma segura a permiso persistente de lectura.
     */
    fun persistTreePermission(treeUri: Uri): String {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, rwFlags)
        } catch (_: SecurityException) {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        val label = doc?.name?.takeIf { it.isNotBlank() }
        if (label != null) return label
        return treeUri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "Carpeta SAF"
    }

    fun releaseTreePermission(uriString: String) {
        if (uriString.isBlank()) return
        try {
            val uri = Uri.parse(uriString)
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(uri, rwFlags)
        } catch (_: Exception) {
        }
    }

    /**
     * Construye el Intent SAF óptimo para abrir directamente la Micro SD removible
     * en Android 10–16+, y habilita la visualización de volúmenes avanzados/removibles.
     */
    fun createPreferredSdTreeIntent(): Intent {
        val storageManager = context.getSystemService(StorageManager::class.java)
        val mountedRemovable: StorageVolume? = storageManager?.storageVolumes?.firstOrNull { vol ->
            vol.isRemovable && !vol.isPrimary &&
                (vol.state == Environment.MEDIA_MOUNTED || vol.state == Environment.MEDIA_MOUNTED_READ_ONLY)
        }

        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mountedRemovable != null) {
            mountedRemovable.createOpenDocumentTreeIntent()
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                if (mountedRemovable?.uuid != null) {
                    val initialUri = DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        "${mountedRemovable.uuid}:",
                    )
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
        }

        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
        )
        intent.putExtra("android.provider.extra.SHOW_ADVANCED", true)
        return intent
    }

    /**
     * Enumera todos los volúmenes removibles reales reportados por Android StorageManager
     * y los cruza con getExternalFilesDirs para leer su espacio real con StatFs.
     */
    fun listRemovableVolumes(): List<SdVolumeInfo> {
        val results = mutableListOf<SdVolumeInfo>()
        val seenKeys = mutableSetOf<String>()
        val extDirs = ContextCompat.getExternalFilesDirs(context, null).filterNotNull()
        val storageManager = context.getSystemService(StorageManager::class.java)

        storageManager?.storageVolumes
            ?.filter { it.isRemovable && !it.isPrimary }
            ?.forEach { vol ->
                val state = vol.state
                val isMounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
                val isReadOnly = state == Environment.MEDIA_MOUNTED_READ_ONLY
                val uuid = vol.uuid
                val label = runCatching { vol.getDescription(context) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: if (!uuid.isNullOrBlank()) "Micro SD ($uuid)" else "Micro SD removible"

                val candidateDir = resolveVolumeReadableDir(vol, extDirs)
                val space = if (isMounted && candidateDir != null) readStatFs(candidateDir) else null

                val key = (uuid ?: candidateDir?.absolutePath ?: label).lowercase()
                if (seenKeys.add(key)) {
                    results.add(
                        SdVolumeInfo(
                            uuid = uuid,
                            label = label,
                            state = state,
                            isMounted = isMounted,
                            isReadOnly = isReadOnly,
                            freeBytes = space?.first,
                            totalBytes = space?.second,
                            path = candidateDir?.absolutePath,
                        ),
                    )
                }
            }

        // Respaldo: cualquier ruta removible reportada por getExternalFilesDirs que no figurara arriba
        extDirs.forEach { dir ->
            val markedRemovable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
            if (!markedRemovable) return@forEach
            val alreadyTracked = results.any { existing ->
                val uuid = existing.uuid?.lowercase()
                (uuid != null && dir.absolutePath.lowercase().contains(uuid)) ||
                    (existing.path != null && dir.absolutePath.startsWith(existing.path))
            }
            if (alreadyTracked) return@forEach

            val state = runCatching { Environment.getExternalStorageState(dir) }.getOrDefault(Environment.MEDIA_UNKNOWN)
            val isMounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
            val isReadOnly = state == Environment.MEDIA_MOUNTED_READ_ONLY
            val space = if (isMounted) readStatFs(dir) else null
            val inferredUuid = Regex("/storage/([^/]+)").find(dir.absolutePath)?.groupValues?.getOrNull(1)
            results.add(
                SdVolumeInfo(
                    uuid = inferredUuid,
                    label = if (!inferredUuid.isNullOrBlank()) "Micro SD ($inferredUuid)" else "Micro SD removible",
                    state = state,
                    isMounted = isMounted,
                    isReadOnly = isReadOnly,
                    freeBytes = space?.first,
                    totalBytes = space?.second,
                    path = dir.absolutePath,
                ),
            )
        }

        return results
    }

    private fun resolveVolumeReadableDir(vol: StorageVolume, extDirs: List<File>): File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val volDir = vol.directory
            if (volDir != null && volDir.exists()) return volDir
        }
        val uuid = vol.uuid
        if (!uuid.isNullOrBlank()) {
            val matchedAppDir = extDirs.firstOrNull { it.absolutePath.contains(uuid, ignoreCase = true) }
            if (matchedAppDir != null && matchedAppDir.exists()) return matchedAppDir
            val directMount = File("/storage/$uuid")
            if (directMount.exists()) return directMount
        }
        return extDirs.firstOrNull { dir ->
            runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
        }
    }

    private fun readStatFs(dir: File): Pair<Long, Long>? {
        return try {
            val stat = StatFs(dir.path)
            val free = stat.availableBytes
            val total = stat.totalBytes
            if (total > 0L) free to total else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun inspectStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val location = CoreDatabase.resolveLocation(context)
        val dbFile = location.dbFile
        val walFile = File(dbFile.path + "-wal")
        val shmFile = File(dbFile.path + "-shm")
        val dbBytes = if (dbFile.exists()) dbFile.length() else 0L
        val walBytes = (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)

        val volumes = listRemovableVolumes()
        val mountedVolume = volumes.firstOrNull { it.isMounted }
        val settings = preferences.current()
        val safUri = settings.sdTreeUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }

        // Leer archivos reales desde SAF (si está vinculado) o desde la carpeta propia de la app en la SD física
        val (safFiles, safSourceLabel, safCanWrite, safError) = readActiveFiles(safUri, mountedVolume)

        // 1. Si hay volumen removible físico/virtual montado con espacio legible
        if (mountedVolume != null) {
            val safSpace = if (mountedVolume.freeBytes == null && safUri != null) {
                querySafRemovableSpace(safUri, volumes)
            } else {
                null
            }
            val free = mountedVolume.freeBytes ?: safSpace?.first
            val total = mountedVolume.totalBytes ?: safSpace?.second
            val baseLabel = if (mountedVolume.isReadOnly) {
                "${mountedVolume.label} (solo lectura)"
            } else {
                mountedVolume.label
            }
            return@withContext StorageStats(
                dbBytes = dbBytes,
                walBytes = walBytes,
                sdFreeBytes = free,
                sdTotalBytes = total,
                sdDetected = true,
                sdVolumeLabel = baseLabel,
                sdReadOnly = mountedVolume.isReadOnly,
                dbLocationLabel = location.label,
                dbPath = dbFile.absolutePath,
                detectedVolumes = volumes,
                safFiles = safFiles,
                safFilesSourceLabel = safSourceLabel,
                safCanWrite = safCanWrite,
                safFilesError = safError,
            )
        }

        // 2. Sin volumen reportado por StorageManager: revisar si el usuario vinculó un árbol SAF no-primary
        if (safUri != null) {
            val isPrimary = isPrimaryInternalSafUri(safUri)
            val safSdSpace = if (!isPrimary) querySafRemovableSpace(safUri, volumes) else null
            if (safSdSpace != null) {
                return@withContext StorageStats(
                    dbBytes = dbBytes,
                    walBytes = walBytes,
                    sdFreeBytes = safSdSpace.first,
                    sdTotalBytes = safSdSpace.second,
                    sdDetected = true,
                    sdVolumeLabel = "Micro SD (SAF)",
                    sdReadOnly = !safCanWrite,
                    dbLocationLabel = location.label,
                    dbPath = dbFile.absolutePath,
                    detectedVolumes = volumes,
                    safFiles = safFiles,
                    safFilesSourceLabel = safSourceLabel,
                    safCanWrite = safCanWrite,
                    safFilesError = safError,
                )
            }
            return@withContext StorageStats(
                dbBytes = dbBytes,
                walBytes = walBytes,
                sdFreeBytes = null,
                sdTotalBytes = null,
                sdDetected = false,
                sdVolumeLabel = if (isPrimary) "SAF en memoria interna" else "SD sin lectura de espacio",
                sdReadOnly = !safCanWrite,
                dbLocationLabel = location.label,
                dbPath = dbFile.absolutePath,
                detectedVolumes = volumes,
                safFiles = safFiles,
                safFilesSourceLabel = safSourceLabel,
                safCanWrite = safCanWrite,
                safFilesError = safError,
            )
        }

        // 3. No hay Micro SD insertada ni vinculada: nunca reportar memoria interna como SD
        StorageStats(
            dbBytes = dbBytes,
            walBytes = walBytes,
            sdFreeBytes = null,
            sdTotalBytes = null,
            sdDetected = false,
            sdVolumeLabel = "Micro SD no detectada",
            sdReadOnly = false,
            dbLocationLabel = location.label,
            dbPath = dbFile.absolutePath,
            detectedVolumes = volumes,
            safFiles = emptyList(),
            safFilesSourceLabel = "",
            safCanWrite = false,
            safFilesError = null,
        )
    }

    private data class ActiveFilesSnapshot(
        val files: List<SdFileEntry>,
        val sourceLabel: String,
        val canWrite: Boolean,
        val error: String?,
    )

    private fun readActiveFiles(safUri: Uri?, mountedVolume: SdVolumeInfo?): ActiveFilesSnapshot {
        if (safUri != null) {
            return try {
                val tree = DocumentFile.fromTreeUri(context, safUri)
                    ?: return ActiveFilesSnapshot(emptyList(), "", false, "No se pudo abrir la carpeta SAF.")
                if (!tree.canRead()) {
                    return ActiveFilesSnapshot(
                        emptyList(),
                        tree.name ?: "SAF",
                        false,
                        "Sin permiso de lectura SAF. Vuelve a seleccionar la carpeta.",
                    )
                }
                val entries = tree.listFiles()
                    .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name.orEmpty().lowercase() })
                    .take(100)
                    .map { doc ->
                        SdFileEntry(
                            name = doc.name ?: "(sin nombre)",
                            isDirectory = doc.isDirectory,
                            sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                            lastModified = doc.lastModified(),
                            uriString = doc.uri.toString(),
                        )
                    }
                val label = tree.name?.takeIf { it.isNotBlank() } ?: safUri.lastPathSegment ?: "SAF"
                ActiveFilesSnapshot(entries, "SAF: $label", tree.canWrite(), null)
            } catch (e: Exception) {
                ActiveFilesSnapshot(emptyList(), "", false, e.message ?: "Error leyendo carpeta SAF.")
            }
        }

        val liveAppDir = CoreDatabase.findLiveRemovableAppDir(context, requireWritable = false)
        if (liveAppDir != null && liveAppDir.exists() && liveAppDir.canRead()) {
            val files = liveAppDir.listFiles().orEmpty()
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                .take(100)
                .map { f ->
                    SdFileEntry(
                        name = f.name,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isDirectory) 0L else f.length(),
                        lastModified = f.lastModified(),
                        uriString = f.toURI().toString(),
                    )
                }
            val label = mountedVolume?.label ?: "Micro SD"
            return ActiveFilesSnapshot(files, "$label (carpeta CoreDB)", liveAppDir.canWrite(), null)
        }

        return ActiveFilesSnapshot(emptyList(), "", false, null)
    }

    private fun isPrimaryInternalSafUri(treeUri: Uri): Boolean {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.startsWith("primary:", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun querySafRemovableSpace(
        treeUri: Uri,
        volumes: List<SdVolumeInfo>,
    ): Pair<Long, Long?>? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val rootId = docId.substringBefore(":")
        if (rootId.equals("primary", ignoreCase = true) || rootId.isBlank()) {
            return null
        }

        // Estrategia 1: cruzar con volumen real de StorageManager por UUID
        val matchedVol = volumes.firstOrNull { it.uuid.equals(rootId, ignoreCase = true) }
        if (matchedVol?.freeBytes != null) {
            return matchedVol.freeBytes to matchedVol.totalBytes
        }

        // Estrategia 2: Os.fstatvfs sobre el descriptor del documento (funciona en Android 11–16+)
        try {
            val treeDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.openFileDescriptor(treeDocUri, "r")?.use { pfd ->
                val vfs = Os.fstatvfs(pfd.fileDescriptor)
                val blockSize = vfs.f_frsize.takeIf { it > 0L } ?: vfs.f_bsize
                if (blockSize > 0L && vfs.f_blocks > 0L) {
                    val free = vfs.f_bavail * blockSize
                    val total = vfs.f_blocks * blockSize
                    return free to total
                }
            }
        } catch (_: Exception) {
        }

        // Estrategia 3: consulta clásica a DocumentsContract.buildRootsUri
        return try {
            val authority = treeUri.authority ?: return null
            val rootsUri = DocumentsContract.buildRootsUri(authority)
            val projection = arrayOf(
                DocumentsContract.Root.COLUMN_ROOT_ID,
                DocumentsContract.Root.COLUMN_AVAILABLE_BYTES,
                DocumentsContract.Root.COLUMN_CAPACITY_BYTES,
            )
            context.contentResolver.query(rootsUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_ROOT_ID)
                val availIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES)
                val capIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_CAPACITY_BYTES)
                while (cursor.moveToNext()) {
                    if (idIdx >= 0 && cursor.getString(idIdx).equals(rootId, ignoreCase = true)) {
                        val avail = if (availIdx >= 0 && !cursor.isNull(availIdx)) cursor.getLong(availIdx) else -1L
                        val cap = if (capIdx >= 0 && !cursor.isNull(capIdx)) cursor.getLong(capIdx) else -1L
                        if (avail >= 0L) {
                            return avail to if (cap > 0L) cap else null
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Ejecuta PRAGMA wal_checkpoint(TRUNCATE) y copia la base .db cifrada a la carpeta SAF.
     * Requiere obligatoriamente una carpeta SAF seleccionada previamente con permiso de escritura.
     */
    suspend fun performEncryptedBackup(): Result<BackupResult> = withContext(Dispatchers.IO) {
        try {
            val settings = preferences.current()
            if (settings.sdTreeUri.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Selecciona primero la carpeta de la Micro SD mediante SAF."),
                )
            }

            CoreDatabase.checkpointWal(database)
            val dbFile = CoreDatabase.getDatabaseFile(context)
            if (!dbFile.exists()) {
                return@withContext Result.failure(
                    IllegalStateException("El archivo de base de datos cifrada aún no existe."),
                )
            }

            val treeUri = Uri.parse(settings.sdTreeUri)
            val folder = DocumentFile.fromTreeUri(context, treeUri)
            if (folder == null || !folder.canWrite()) {
                return@withContext Result.failure(
                    IllegalStateException("Permiso SAF sin escritura o SD en solo lectura. Re-selecciona una carpeta escribible."),
                )
            }

            val now = System.currentTimeMillis()
            val fileName = "coredb_backup_${Formatters.formatFileStamp(now)}.db"
            val targetFile = folder.createFile("application/octet-stream", fileName)
                ?: return@withContext Result.failure(
                    IllegalStateException("No se pudo crear $fileName en la carpeta SAF."),
                )

            val digest = MessageDigest.getInstance("SHA-256")
            var copiedBytes = 0L
            val buffer = ByteArray(16 * 1024)

            context.contentResolver.openOutputStream(targetFile.uri)?.use { out ->
                FileInputStream(dbFile).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        copiedBytes += read
                    }
                }
                out.flush()
            } ?: return@withContext Result.failure(
                IllegalStateException("Error abriendo flujo SAF de escritura."),
            )

            val shaShort = digest.digest().take(6).joinToString("") { "%02X".format(it) }
            preferences.recordBackup(now, fileName)
            repository.logEvent(
                idApp = CoreRepository.SYSTEM_APP_ID,
                evento = "BACKUP_SD_OK",
                detalle = "$fileName (${Formatters.formatBytes(copiedBytes)}, SHA-256:$shaShort) guardado en SAF.",
                nivel = LogNivel.INFO,
            )
            Result.success(
                BackupResult(
                    fileName = fileName,
                    sizeBytes = copiedBytes,
                    sha256Short = shaShort,
                    destinationLabel = settings.sdDisplayLabel.ifBlank { "Micro SD (SAF)" },
                    timestamp = now,
                ),
            )
        } catch (e: Exception) {
            repository.logEvent(
                idApp = CoreRepository.SYSTEM_APP_ID,
                evento = "BACKUP_ERROR",
                detalle = e.message ?: "Error al respaldar base cifrada",
                nivel = LogNivel.ERROR,
            )
            Result.failure(e)
        }
    }

    /**
     * Genera archivo JSONL real para compartir vía FileProvider.
     * Falla limpiamente si no existen registros en logs_comportamiento.
     */
    suspend fun prepareLogsExportFile(): Result<File> = withContext(Dispatchers.IO) {
        val content = repository.buildLogsExportJsonLines()
        if (content.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No hay eventos reales en logs_comportamiento para exportar."),
            )
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "coredb_logs_${Formatters.formatFileStamp()}.jsonl")
        file.writeText(content, Charsets.UTF_8)
        Result.success(file)
    }

    suspend fun saveLogsToSafIfConfigured(): Result<String> = withContext(Dispatchers.IO) {
        val settings = preferences.current()
        if (settings.sdTreeUri.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Carpeta SAF no seleccionada."),
            )
        }
        try {
            val content = repository.buildLogsExportJsonLines()
            if (content.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Sin eventos para escribir en SAF."),
                )
            }
            val treeUri = Uri.parse(settings.sdTreeUri)
            val folder = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext Result.failure(IllegalStateException("Carpeta SAF inaccesible."))
            if (!folder.canWrite()) {
                return@withContext Result.failure(IllegalStateException("La carpeta SAF es de solo lectura."))
            }
            val name = "coredb_logs_${Formatters.formatFileStamp()}.jsonl"
            val doc = folder.createFile("application/jsonl", name)
                ?: folder.createFile("text/plain", name)
                ?: return@withContext Result.failure(IllegalStateException("No se pudo crear archivo de logs."))
            context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext Result.failure(IllegalStateException("No se pudo escribir en SAF."))
            repository.logEvent(
                idApp = CoreRepository.SYSTEM_APP_ID,
                evento = "LOGS_EXPORTADOS_SD",
                detalle = "Logs guardados en SAF: $name.",
                nivel = LogNivel.INFO,
            )
            Result.success(name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
