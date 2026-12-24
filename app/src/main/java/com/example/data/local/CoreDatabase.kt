package com.example.data.local

import android.content.Context
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

data class DatabaseLocation(
    val dbFile: File,
    val volumeRoot: File,
    val onRemovableSd: Boolean,
    val label: String,
)

@Database(
    entities = [
        AppRegistrada::class,
        DatoApp::class,
        ColaSyncItem::class,
        LogComportamiento::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class CoreDatabase : RoomDatabase() {
    abstract fun appsDao(): AppsRegistradasDao
    abstract fun datosDao(): DatosAppDao
    abstract fun colaSyncDao(): ColaSyncDao
    abstract fun logsDao(): LogsComportamientoDao

    companion object {
        const val DB_FILE_NAME = "coredb_encrypted.db"

        @Volatile
        private var INSTANCE: CoreDatabase? = null

        @Volatile
        private var ACTIVE_LOCATION: DatabaseLocation? = null

        /**
         * Ubica la base de datos cifrada SQLCipher directamente en la Micro SD removible
         * cuando existe una tarjeta física montada en escritura (ruta POSIX requerida por SQLite + WAL).
         * Si el dispositivo no tiene Micro SD física escribible, usa almacenamiento privado interno.
         */
        fun resolveLocation(context: Context): DatabaseLocation {
            ACTIVE_LOCATION?.let { return it }

            val removableDir = findLiveRemovableAppDir(context, requireWritable = true)

            val location = if (removableDir != null) {
                val dbDir = File(removableDir, "databases").apply { mkdirs() }
                val targetFile = File(dbDir, DB_FILE_NAME)
                val legacyInternal = context.getDatabasePath(DB_FILE_NAME)
                // Migración única y segura si había datos internos previos y aún no existen en la SD
                if (!targetFile.exists() && legacyInternal.exists()) {
                    legacyInternal.copyTo(targetFile, overwrite = false)
                    val legacyWal = File(legacyInternal.path + "-wal")
                    if (legacyWal.exists()) legacyWal.copyTo(File(targetFile.path + "-wal"), overwrite = false)
                    val legacyShm = File(legacyInternal.path + "-shm")
                    if (legacyShm.exists()) legacyShm.copyTo(File(targetFile.path + "-shm"), overwrite = false)
                }
                DatabaseLocation(
                    dbFile = targetFile,
                    volumeRoot = removableDir,
                    onRemovableSd = true,
                    label = "Micro SD física",
                )
            } else {
                val internalDb = context.getDatabasePath(DB_FILE_NAME)
                internalDb.parentFile?.mkdirs()
                DatabaseLocation(
                    dbFile = internalDb,
                    volumeRoot = context.filesDir,
                    onRemovableSd = false,
                    label = "Almacenamiento interno (sin SD física)",
                )
            }
            ACTIVE_LOCATION = location
            return location
        }

        /**
         * Consulta en tiempo real (sin caché) el directorio privado de la app en una Micro SD removible.
         * Combina StorageManager.storageVolumes con ContextCompat.getExternalFilesDirs para
         * detectar tarjetas físicas y virtuales en Android 7–16+.
         */
        fun findLiveRemovableAppDir(context: Context, requireWritable: Boolean = false): File? {
            val storageManager = context.getSystemService(android.os.storage.StorageManager::class.java)
            val removableUuids = storageManager?.storageVolumes
                ?.filter { it.isRemovable && !it.isPrimary }
                ?.mapNotNull { it.uuid?.lowercase() }
                ?.toSet()
                .orEmpty()

            val extDirs = ContextCompat.getExternalFilesDirs(context, null).filterNotNull()
            return extDirs.firstOrNull { dir ->
                val state = try {
                    Environment.getExternalStorageState(dir)
                } catch (_: Exception) {
                    return@firstOrNull false
                }
                val stateOk = if (requireWritable) {
                    state == Environment.MEDIA_MOUNTED
                } else {
                    state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
                }
                if (!stateOk) return@firstOrNull false

                val markedRemovable = try {
                    Environment.isExternalStorageRemovable(dir)
                } catch (_: Exception) {
                    false
                }
                val matchesUuid = removableUuids.any { uuid ->
                    dir.absolutePath.lowercase().contains(uuid)
                }
                markedRemovable || matchesUuid
            }
        }

        fun getActiveLocation(): DatabaseLocation? = ACTIVE_LOCATION

        fun getDatabaseFile(context: Context): File = resolveLocation(context).dbFile

        fun getInstance(context: Context, keyVault: KeyVault): CoreDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext, keyVault).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context, keyVault: KeyVault): CoreDatabase {
            System.loadLibrary("sqlcipher")
            val location = resolveLocation(context)
            val passphrase = keyVault.getOrCreateDatabasePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)

            return Room.databaseBuilder(
                context,
                CoreDatabase::class.java,
                location.dbFile.absolutePath,
            )
                .openHelperFactory(factory)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.query("PRAGMA journal_mode=WAL;").use { cursor ->
                            cursor.moveToFirst()
                        }
                        db.execSQL("PRAGMA synchronous=NORMAL;")
                        db.execSQL("PRAGMA foreign_keys=ON;")
                    }
                })
                .build()
        }

        /**
         * Fuerza volcado completo del archivo WAL hacia el .db cifrado antes de copiar a SAF.
         */
        fun checkpointWal(db: CoreDatabase) {
            val sqlite = db.openHelper.writableDatabase
            sqlite.query("PRAGMA wal_checkpoint(TRUNCATE);").use { cursor ->
                if (cursor.moveToFirst()) {
                    // Lectura consumida para ejecutar el checkpoint completo.
                }
            }
        }
    }
}
