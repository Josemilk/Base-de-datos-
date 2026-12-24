package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    private val dateTimeFmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
    private val fullDateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    private val fileStampFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDateTime(timestamp: Long): String {
        if (timestamp <= 0L) return "Nunca"
        return dateTimeFmt.format(Date(timestamp))
    }

    fun formatFullDate(timestamp: Long): String {
        if (timestamp <= 0L) return "Nunca"
        return fullDateFmt.format(Date(timestamp))
    }

    fun formatFileStamp(timestamp: Long = System.currentTimeMillis()): String {
        return fileStampFmt.format(Date(timestamp))
    }

    fun formatRelative(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        if (timestamp <= 0L) return "Sin conexión"
        val diffSec = abs(now - timestamp) / 1000L
        return when {
            diffSec < 10L -> "Ahora"
            diffSec < 60L -> "Hace ${diffSec}s"
            diffSec < 3600L -> "Hace ${diffSec / 60L}m"
            diffSec < 86_400L -> "Hace ${diffSec / 3600L}h"
            else -> "Hace ${diffSec / 86_400L}d"
        }
    }

    fun maskToken(token: String): String {
        if (token.length <= 14) return "••••••••"
        return "${token.take(8)}••••${token.takeLast(6)}"
    }

    /**
     * Valida y compacta un texto JSON básico antes de guardarlo en SQLite (optimizado para 2G).
     */
    fun normalizeJsonOrWrap(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "{}"
        return try {
            when {
                trimmed.startsWith("{") -> org.json.JSONObject(trimmed).toString()
                trimmed.startsWith("[") -> org.json.JSONArray(trimmed).toString()
                else -> org.json.JSONObject().put("valor", trimmed).toString()
            }
        } catch (_: Exception) {
            org.json.JSONObject().put("raw", trimmed).toString()
        }
    }
}
