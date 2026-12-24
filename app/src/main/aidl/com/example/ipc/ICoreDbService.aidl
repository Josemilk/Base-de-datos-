package com.example.ipc;

/**
 * Contrato AIDL oficial para que APKs hijas (firmadas con la misma llave)
 * consulten y envíen datos aislados a CoreDB sin tocar la Micro SD.
 */
interface ICoreDbService {
    /**
     * Valida en CoreDB si el par (id_app, token) existe y la app está ACTIVA.
     */
    boolean validarToken(String appId, String token);

    /**
     * Guarda o actualiza un registro JSON aislado para id_app en la tabla lógica indicada.
     */
    boolean guardarDato(String appId, String token, String tabla, String clave, String valorJson);

    /**
     * Obtiene el valor JSON almacenado para (id_app, tabla, clave), o null si no existe.
     */
    String obtenerDato(String appId, String token, String tabla, String clave);

    /**
     * Devuelve un arreglo JSON con todos los registros de la tabla para id_app.
     */
    String obtenerTodosLosDatos(String appId, String token, String tabla);

    /**
     * Encola una operación en cola_sync para entrega resiliente con backoff exponencial.
     */
    boolean encolarSync(String appId, String token, String accion, String datosJson);

    /**
     * Registra un evento de auditoría en logs_comportamiento.
     */
    boolean registrarEvento(String appId, String token, String evento, String detalle);
}
