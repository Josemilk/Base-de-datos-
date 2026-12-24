package com.example.ipc

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.example.CoreDbApplication
import com.example.data.local.LogNivel
import com.example.storage.SyncQueueWorker
import kotlinx.coroutines.runBlocking

/**
 * Bound Service oficial con AIDL.
 * No requiere firma compartida: cada operación valida el par (id_app, token_link)
 * registrado manualmente en CoreDB.
 */
class CoreDbBoundService : Service() {

    private val binder = object : ICoreDbService.Stub() {

        private val repo get() = (application as CoreDbApplication).container.repository

        override fun validarToken(appId: String?, token: String?): Boolean {
            return runBlocking {
                repo.validateToken(appId.orEmpty(), token.orEmpty(), "AIDL:validarToken")
            }
        }

        override fun guardarDato(
            appId: String?,
            token: String?,
            tabla: String?,
            clave: String?,
            valorJson: String?,
        ): Boolean {
            return runBlocking {
                val id = appId.orEmpty()
                if (!repo.validateToken(id, token.orEmpty(), "AIDL:guardarDato")) return@runBlocking false
                repo.upsertDato(id, tabla.orEmpty(), clave.orEmpty(), valorJson.orEmpty(), "AIDL")
            }
        }

        override fun obtenerDato(
            appId: String?,
            token: String?,
            tabla: String?,
            clave: String?,
        ): String? {
            return runBlocking {
                val id = appId.orEmpty()
                if (!repo.validateToken(id, token.orEmpty(), "AIDL:obtenerDato")) return@runBlocking null
                repo.getDatoJson(id, tabla.orEmpty(), clave.orEmpty())
            }
        }

        override fun obtenerTodosLosDatos(
            appId: String?,
            token: String?,
            tabla: String?,
        ): String {
            return runBlocking {
                val id = appId.orEmpty()
                if (!repo.validateToken(id, token.orEmpty(), "AIDL:obtenerTodos")) return@runBlocking "[]"
                repo.getDatosTablaJson(id, tabla.orEmpty())
            }
        }

        override fun encolarSync(
            appId: String?,
            token: String?,
            accion: String?,
            datosJson: String?,
        ): Boolean {
            return runBlocking {
                val id = appId.orEmpty()
                if (!repo.validateToken(id, token.orEmpty(), "AIDL:encolarSync")) return@runBlocking false
                repo.enqueueSync(id, accion.orEmpty(), datosJson.orEmpty())
                SyncQueueWorker.enqueue(applicationContext)
                true
            }
        }

        override fun registrarEvento(
            appId: String?,
            token: String?,
            evento: String?,
            detalle: String?,
        ): Boolean {
            return runBlocking {
                val id = appId.orEmpty()
                if (!repo.validateToken(id, token.orEmpty(), "AIDL:registrarEvento")) return@runBlocking false
                repo.logEvent(id, evento.orEmpty().take(48), detalle.orEmpty(), LogNivel.INFO)
                true
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
