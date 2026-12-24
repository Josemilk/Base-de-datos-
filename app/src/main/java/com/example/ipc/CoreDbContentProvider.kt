package com.example.ipc

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import com.example.BuildConfig
import com.example.CoreDbApplication
import com.example.storage.SyncQueueWorker
import kotlinx.coroutines.runBlocking

/**
 * ContentProvider oficial de CoreDB.
 * No requiere firma compartida: autoriza exclusivamente a las aplicaciones
 * conectadas manualmente mediante su par (id_app, token_link) activo.
 */
class CoreDbContentProvider : ContentProvider() {

    private val uriMatcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        listOf(AUTHORITY, PKG_AUTHORITY).forEach { auth ->
            addURI(auth, "validar", CODE_VALIDAR)
            addURI(auth, "datos/*/*", CODE_DATOS_TABLA)
            addURI(auth, "datos/*/*/*", CODE_DATOS_CLAVE)
        }
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return Bundle().apply { putBoolean("ok", false) }
        val repo = (ctx.applicationContext as CoreDbApplication).container.repository
        val appId = extras?.getString("app_id").orEmpty()
        val token = extras?.getString("token").orEmpty()

        return runBlocking {
            when (method) {
                METHOD_VALIDAR_TOKEN -> {
                    val valido = repo.validateToken(appId, token, "ContentProvider:validar")
                    Bundle().apply { putBoolean("valido", valido) }
                }
                METHOD_GUARDAR_DATO -> {
                    if (!repo.validateToken(appId, token, "ContentProvider:guardar")) {
                        Bundle().apply {
                            putBoolean("ok", false)
                            putString("error", "token_invalido_o_bloqueada")
                        }
                    } else {
                        val ok = repo.upsertDato(
                            idApp = appId,
                            tabla = extras?.getString("tabla").orEmpty(),
                            clave = extras?.getString("clave").orEmpty(),
                            valorJson = extras?.getString("valor_json").orEmpty(),
                            origen = "ContentProvider:call",
                        )
                        Bundle().apply { putBoolean("ok", ok) }
                    }
                }
                METHOD_OBTENER_DATO -> {
                    if (!repo.validateToken(appId, token, "ContentProvider:obtener")) {
                        Bundle().apply {
                            putBoolean("ok", false)
                            putString("error", "token_invalido_o_bloqueada")
                        }
                    } else {
                        val value = repo.getDatoJson(
                            idApp = appId,
                            tabla = extras?.getString("tabla").orEmpty(),
                            clave = extras?.getString("clave").orEmpty(),
                        )
                        Bundle().apply {
                            putBoolean("ok", value != null)
                            if (value != null) putString("valor_json", value)
                        }
                    }
                }
                METHOD_OBTENER_TODOS -> {
                    if (!repo.validateToken(appId, token, "ContentProvider:obtener_todos")) {
                        Bundle().apply {
                            putBoolean("ok", false)
                            putString("datos_json", "[]")
                        }
                    } else {
                        val json = repo.getDatosTablaJson(appId, extras?.getString("tabla").orEmpty())
                        Bundle().apply {
                            putBoolean("ok", true)
                            putString("datos_json", json)
                        }
                    }
                }
                METHOD_ELIMINAR_DATO -> {
                    if (!repo.validateToken(appId, token, "ContentProvider:eliminar")) {
                        Bundle().apply { putBoolean("ok", false) }
                    } else {
                        val deleted = repo.deleteDato(
                            idApp = appId,
                            tabla = extras?.getString("tabla").orEmpty(),
                            clave = extras?.getString("clave").orEmpty(),
                            origen = "ContentProvider:call",
                        )
                        Bundle().apply { putBoolean("ok", deleted) }
                    }
                }
                METHOD_ENCOLAR_SYNC -> {
                    if (!repo.validateToken(appId, token, "ContentProvider:cola")) {
                        Bundle().apply { putBoolean("ok", false) }
                    } else {
                        val id = repo.enqueueSync(
                            idApp = appId,
                            accion = extras?.getString("accion").orEmpty(),
                            datosJson = extras?.getString("datos_json").orEmpty(),
                        )
                        SyncQueueWorker.enqueue(ctx.applicationContext)
                        Bundle().apply {
                            putBoolean("ok", true)
                            putLong("id", id)
                        }
                    }
                }
                else -> Bundle().apply {
                    putBoolean("ok", false)
                    putString("error", "metodo_desconocido")
                }
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val ctx = context ?: return null
        val repo = (ctx.applicationContext as CoreDbApplication).container.repository
        val token = uri.getQueryParameter("token").orEmpty()

        return when (uriMatcher.match(uri)) {
            CODE_VALIDAR -> {
                val appId = uri.getQueryParameter("app_id").orEmpty()
                val valid = runBlocking { repo.validateToken(appId, token, "ContentProvider:query") }
                MatrixCursor(arrayOf("valido")).apply { addRow(arrayOf(if (valid) 1 else 0)) }
            }
            CODE_DATOS_TABLA -> {
                val segments = uri.pathSegments
                val appId = segments.getOrNull(1).orEmpty()
                val tabla = segments.getOrNull(2).orEmpty()
                val valid = runBlocking { repo.validateToken(appId, token, "ContentProvider:query_tabla") }
                if (!valid) throw SecurityException("Token inválido o aplicación bloqueada")
                val json = runBlocking { repo.getDatosTablaJson(appId, tabla) }
                MatrixCursor(arrayOf("id_app", "tabla", "datos_json")).apply {
                    addRow(arrayOf(appId, tabla, json))
                }
            }
            CODE_DATOS_CLAVE -> {
                val segments = uri.pathSegments
                val appId = segments.getOrNull(1).orEmpty()
                val tabla = segments.getOrNull(2).orEmpty()
                val clave = segments.getOrNull(3).orEmpty()
                val valid = runBlocking { repo.validateToken(appId, token, "ContentProvider:query_clave") }
                if (!valid) throw SecurityException("Token inválido o aplicación bloqueada")
                val json = runBlocking { repo.getDatoJson(appId, tabla, clave) }
                MatrixCursor(arrayOf("id_app", "tabla", "clave", "valor_json")).apply {
                    if (json != null) addRow(arrayOf(appId, tabla, clave, json))
                }
            }
            else -> null
        }
    }

    override fun getType(uri: Uri): String? = when (uriMatcher.match(uri)) {
        CODE_DATOS_TABLA -> "vnd.android.cursor.dir/vnd.coredb.datos"
        CODE_DATOS_CLAVE -> "vnd.android.cursor.item/vnd.coredb.dato"
        CODE_VALIDAR -> "vnd.android.cursor.item/vnd.coredb.validacion"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val ctx = context ?: return null
        val appId = values?.getAsString("app_id").orEmpty()
        val token = values?.getAsString("token").orEmpty()
        val tabla = values?.getAsString("tabla").orEmpty()
        val clave = values?.getAsString("clave").orEmpty()
        val valorJson = values?.getAsString("valor_json").orEmpty()

        val repo = (ctx.applicationContext as CoreDbApplication).container.repository
        val ok = runBlocking {
            if (!repo.validateToken(appId, token, "ContentProvider:insert")) {
                false
            } else {
                repo.upsertDato(appId, tabla, clave, valorJson, "ContentProvider:insert")
            }
        }
        if (!ok) throw SecurityException("Operación rechazada por CoreDB")
        return Uri.parse("content://$AUTHORITY/datos/$appId/$tabla/$clave")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        val ctx = context ?: return 0
        if (uriMatcher.match(uri) != CODE_DATOS_CLAVE) return 0
        val segments = uri.pathSegments
        val appId = segments.getOrNull(1).orEmpty()
        val tabla = segments.getOrNull(2).orEmpty()
        val clave = segments.getOrNull(3).orEmpty()
        val token = uri.getQueryParameter("token") ?: values?.getAsString("token").orEmpty()
        val valorJson = values?.getAsString("valor_json").orEmpty()

        val repo = (ctx.applicationContext as CoreDbApplication).container.repository
        return runBlocking {
            if (!repo.validateToken(appId, token, "ContentProvider:update")) {
                throw SecurityException("Token inválido o aplicación bloqueada")
            }
            if (repo.upsertDato(appId, tabla, clave, valorJson, "ContentProvider:update")) 1 else 0
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val ctx = context ?: return 0
        if (uriMatcher.match(uri) != CODE_DATOS_CLAVE) return 0
        val segments = uri.pathSegments
        val appId = segments.getOrNull(1).orEmpty()
        val tabla = segments.getOrNull(2).orEmpty()
        val clave = segments.getOrNull(3).orEmpty()
        val token = uri.getQueryParameter("token").orEmpty()

        val repo = (ctx.applicationContext as CoreDbApplication).container.repository
        return runBlocking {
            if (!repo.validateToken(appId, token, "ContentProvider:delete")) {
                throw SecurityException("Token inválido o aplicación bloqueada")
            }
            if (repo.deleteDato(appId, tabla, clave, "ContentProvider:delete")) 1 else 0
        }
    }

    companion object {
        const val AUTHORITY = "coredb.local.provider"
        const val PKG_AUTHORITY = "${BuildConfig.APPLICATION_ID}.provider"
        const val METHOD_VALIDAR_TOKEN = "validar_token"
        const val METHOD_GUARDAR_DATO = "guardar_dato"
        const val METHOD_OBTENER_DATO = "obtener_dato"
        const val METHOD_OBTENER_TODOS = "obtener_todos"
        const val METHOD_ELIMINAR_DATO = "eliminar_dato"
        const val METHOD_ENCOLAR_SYNC = "encolar_sync"
        private const val CODE_VALIDAR = 1
        private const val CODE_DATOS_TABLA = 2
        private const val CODE_DATOS_CLAVE = 3
    }
}
