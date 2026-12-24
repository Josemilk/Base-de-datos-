package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object AppEstado {
    const val ACTIVA = "activa"
    const val BLOQUEADA = "bloqueada"
    const val SUSPENDIDA = "suspendida"
}

object SyncEstado {
    const val PENDIENTE = "pendiente"
    const val ENVIANDO = "enviando"
    const val CONFIRMADO = "confirmado"
    const val ERROR = "error"
}

object LogNivel {
    const val INFO = "INFO"
    const val WARN = "WARN"
    const val ERROR = "ERROR"
    const val SECURITY = "SEGURIDAD"
}

@Entity(tableName = "apps_registradas")
data class AppRegistrada(
    @PrimaryKey
    @ColumnInfo(name = "id_app") val idApp: String,
    @ColumnInfo(name = "nombre") val nombre: String,
    @ColumnInfo(name = "token_link") val tokenLink: String,
    @ColumnInfo(name = "fecha_creacion") val fechaCreacion: Long,
    @ColumnInfo(name = "ultimo_acceso") val ultimoAcceso: Long,
    @ColumnInfo(name = "estado") val estado: String = AppEstado.ACTIVA,
)

@Entity(
    tableName = "datos_app",
    indices = [
        Index(value = ["id_app", "tabla", "clave"], unique = true),
        Index(value = ["id_app"]),
    ]
)
data class DatoApp(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "id_app") val idApp: String,
    @ColumnInfo(name = "tabla") val tabla: String,
    @ColumnInfo(name = "clave") val clave: String,
    @ColumnInfo(name = "valor_json") val valorJson: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
)

@Entity(
    tableName = "cola_sync",
    indices = [
        Index(value = ["id_app"]),
        Index(value = ["estado", "proximo_intento"]),
    ]
)
data class ColaSyncItem(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "id_app") val idApp: String,
    @ColumnInfo(name = "accion") val accion: String,
    @ColumnInfo(name = "datos_json") val datosJson: String,
    @ColumnInfo(name = "estado") val estado: String = SyncEstado.PENDIENTE,
    @ColumnInfo(name = "reintentos") val reintentos: Int = 0,
    @ColumnInfo(name = "proximo_intento") val proximoIntento: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "creado_en") val creadoEn: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "logs_comportamiento",
    indices = [
        Index(value = ["id_app"]),
        Index(value = ["fecha"]),
    ]
)
data class LogComportamiento(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "id_app") val idApp: String,
    @ColumnInfo(name = "evento") val evento: String,
    @ColumnInfo(name = "fecha") val fecha: Long,
    @ColumnInfo(name = "detalle") val detalle: String,
    @ColumnInfo(name = "nivel") val nivel: String = LogNivel.INFO,
)

/**
 * Vista agregada para el Dashboard con conteos en tiempo real por aplicación.
 */
data class AppSummaryRow(
    val app: AppRegistrada,
    val mensajesPendientes: Int,
    val errores: Int,
    val totalRegistros: Int,
)
