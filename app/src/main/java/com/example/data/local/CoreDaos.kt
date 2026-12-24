package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppsRegistradasDao {
    @Query("SELECT * FROM apps_registradas ORDER BY fecha_creacion DESC")
    fun observeAll(): Flow<List<AppRegistrada>>

    @Query("SELECT * FROM apps_registradas ORDER BY fecha_creacion DESC")
    suspend fun getAll(): List<AppRegistrada>

    @Query("SELECT * FROM apps_registradas WHERE id_app = :idApp LIMIT 1")
    suspend fun getById(idApp: String): AppRegistrada?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(app: AppRegistrada)

    @Query("UPDATE apps_registradas SET estado = :estado WHERE id_app = :idApp")
    suspend fun updateEstado(idApp: String, estado: String)

    @Query("UPDATE apps_registradas SET ultimo_acceso = :timestamp WHERE id_app = :idApp")
    suspend fun updateUltimoAcceso(idApp: String, timestamp: Long)

    @Query("DELETE FROM apps_registradas WHERE id_app = :idApp")
    suspend fun deleteById(idApp: String)

    @Query("DELETE FROM apps_registradas")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM apps_registradas WHERE estado = :estado")
    fun observeCountByEstado(estado: String): Flow<Int>
}

@Dao
interface DatosAppDao {
    @Query("SELECT * FROM datos_app WHERE id_app = :idApp ORDER BY tabla ASC, clave ASC")
    fun observeByApp(idApp: String): Flow<List<DatoApp>>

    @Query("SELECT * FROM datos_app WHERE id_app = :idApp AND tabla = :tabla ORDER BY clave ASC")
    suspend fun getByAppAndTabla(idApp: String, tabla: String): List<DatoApp>

    @Query("SELECT * FROM datos_app WHERE id_app = :idApp AND tabla = :tabla AND clave = :clave LIMIT 1")
    suspend fun getOne(idApp: String, tabla: String, clave: String): DatoApp?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(dato: DatoApp)

    @Query("DELETE FROM datos_app WHERE id_app = :idApp AND tabla = :tabla AND clave = :clave")
    suspend fun deleteOne(idApp: String, tabla: String, clave: String)

    @Query("DELETE FROM datos_app WHERE id_app = :idApp")
    suspend fun deleteAllForApp(idApp: String)

    @Query("DELETE FROM datos_app")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM datos_app WHERE id_app = :idApp")
    suspend fun countForApp(idApp: String): Int

    @Query("SELECT id_app, COUNT(*) as count FROM datos_app GROUP BY id_app")
    fun observeCountsGrouped(): Flow<List<AppCountPair>>

    @Query("SELECT COUNT(*) FROM datos_app")
    fun observeTotalCount(): Flow<Int>
}

@Dao
interface ColaSyncDao {
    @Query("SELECT * FROM cola_sync ORDER BY creado_en DESC")
    fun observeAll(): Flow<List<ColaSyncItem>>

    @Query("SELECT * FROM cola_sync WHERE id_app = :idApp ORDER BY creado_en DESC")
    fun observeByApp(idApp: String): Flow<List<ColaSyncItem>>

    @Query("SELECT * FROM cola_sync WHERE estado = :estado AND proximo_intento <= :now ORDER BY creado_en ASC LIMIT :limit")
    suspend fun getDueItems(estado: String = SyncEstado.PENDIENTE, now: Long = System.currentTimeMillis(), limit: Int = 25): List<ColaSyncItem>

    @Query("SELECT * FROM cola_sync WHERE id_app = :idApp AND estado = :estado ORDER BY creado_en ASC")
    suspend fun getPendingForApp(idApp: String, estado: String = SyncEstado.PENDIENTE): List<ColaSyncItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ColaSyncItem): Long

    @Query("UPDATE cola_sync SET estado = :estado, reintentos = :reintentos, proximo_intento = :proximoIntento WHERE id = :id")
    suspend fun updateRetry(id: Long, estado: String, reintentos: Int, proximoIntento: Long)

    @Query("DELETE FROM cola_sync WHERE id = :id")
    suspend fun deleteAcked(id: Long)

    @Query("DELETE FROM cola_sync WHERE id_app = :idApp")
    suspend fun deleteAllForApp(idApp: String)

    @Query("DELETE FROM cola_sync")
    suspend fun deleteAll()

    @Query("SELECT id_app, COUNT(*) as count FROM cola_sync WHERE estado != 'confirmado' GROUP BY id_app")
    fun observePendingCountsGrouped(): Flow<List<AppCountPair>>

    @Query("SELECT COUNT(*) FROM cola_sync WHERE estado != 'confirmado'")
    fun observeTotalPending(): Flow<Int>
}

@Dao
interface LogsComportamientoDao {
    @Query("SELECT * FROM logs_comportamiento ORDER BY fecha DESC LIMIT 500")
    fun observeRecent(): Flow<List<LogComportamiento>>

    @Query("SELECT * FROM logs_comportamiento WHERE id_app = :idApp ORDER BY fecha DESC LIMIT 200")
    fun observeByApp(idApp: String): Flow<List<LogComportamiento>>

    @Query("SELECT * FROM logs_comportamiento ORDER BY fecha DESC LIMIT 2000")
    suspend fun getAllForExport(): List<LogComportamiento>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: LogComportamiento)

    @Query("DELETE FROM logs_comportamiento WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM logs_comportamiento WHERE id_app = :idApp")
    suspend fun deleteAllForApp(idApp: String)

    @Query("DELETE FROM logs_comportamiento")
    suspend fun deleteAll()

    @Query("SELECT id_app, COUNT(*) as count FROM logs_comportamiento WHERE nivel = 'ERROR' GROUP BY id_app")
    fun observeErrorCountsGrouped(): Flow<List<AppCountPair>>

    @Query("SELECT COUNT(*) FROM logs_comportamiento WHERE nivel = 'ERROR'")
    fun observeTotalErrors(): Flow<Int>
}

data class AppCountPair(
    @androidx.room.ColumnInfo(name = "id_app") val idApp: String,
    @androidx.room.ColumnInfo(name = "count") val count: Int,
)
