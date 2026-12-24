package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.LogComportamiento
import com.example.mqtt.BrokerMetrics
import com.example.storage.StorageStats
import com.example.ui.components.BrokerBadge
import com.example.ui.components.KpiTile
import com.example.ui.components.LogLevelBadge
import com.example.ui.components.TrafficSparkline
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceHigh
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters

@Composable
fun MonitorScreen(
    brokerMetrics: BrokerMetrics,
    storageStats: StorageStats,
    activeAppsCount: Int,
    totalAppsCount: Int,
    totalPendingSync: Int,
    totalErrors: Int,
    totalRecords: Int,
    recentLogs: List<LogComportamiento>,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleBroker: () -> Unit,
    onResetMetrics: () -> Unit,
    onFlushQueue: () -> Unit,
    onClearQueue: () -> Unit,
    onClearLogs: () -> Unit,
    onDeleteLog: (LogComportamiento) -> Unit,
    onExportLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmAction by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompact = maxWidth < 360.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("monitor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Regresar",
                            tint = TextPrimary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.nav_monitor),
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    BrokerBadge(running = brokerMetrics.running, port = brokerMetrics.port)
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("monitor_open_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Ajustes",
                            tint = TextSecondary,
                        )
                    }
                }
            }

            // Métricas esenciales en cuadrícula limpia 2x4
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "APPS ACTIVAS",
                        value = "$activeAppsCount/$totalAppsCount",
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "CONECTADAS",
                        value = "${brokerMetrics.connectedAppIds.size}",
                        accent = CyanSecondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "RECIBIDOS",
                        value = "${brokerMetrics.messagesReceived}",
                        accent = CyanSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "ENVIADOS",
                        value = "${brokerMetrics.messagesSent}",
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "COLA",
                        value = "$totalPendingSync",
                        accent = if (totalPendingSync > 0) AmberWarning else TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "ERRORES",
                        value = "$totalErrors",
                        accent = if (totalErrors > 0) CrimsonError else TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "BASE CIFRADA",
                        value = Formatters.formatBytes(storageStats.dbBytes + storageStats.walBytes),
                        accent = CyanSecondary,
                        sublabel = "$totalRecords reg.",
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "MICRO SD",
                        value = storageStats.sdFreeBytes?.let { Formatters.formatBytes(it) } ?: "Sin SD",
                        accent = if (storageStats.sdDetected) EmeraldPrimary else AmberWarning,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Control minimalista del broker + sparkline solo cuando hay tráfico real
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CarbonSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onToggleBroker,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_broker_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (brokerMetrics.running) CrimsonError else EmeraldPrimary,
                                ),
                            ) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(if (brokerMetrics.running) R.string.action_stop_broker else R.string.action_start_broker),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = onResetMetrics,
                                modifier = Modifier.testTag("reset_metrics_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Reiniciar métricas",
                                    tint = TextSecondary,
                                )
                            }
                        }

                        if (brokerMetrics.trafficHistory.size >= 2) {
                            TrafficSparkline(
                                samples = brokerMetrics.trafficHistory,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp),
                                lineColor = if (brokerMetrics.running) CyanSecondary else TextMuted,
                            )
                        }

                        if (!brokerMetrics.lastError.isNullOrBlank()) {
                            Text(
                                text = brokerMetrics.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = CrimsonError,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Fila compacta de acciones reales sobre cola y exportación
            item {
                if (isCompact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlushQueueButton(totalPendingSync, busy, onFlushQueue, Modifier.fillMaxWidth())
                        ExportLogsButton(busy, onExportLogs, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlushQueueButton(totalPendingSync, busy, onFlushQueue, Modifier.weight(1f))
                        ExportLogsButton(busy, onExportLogs, Modifier.weight(1f))
                    }
                }
                if (totalPendingSync > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmAction = "queue" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("clear_queue_button"),
                        border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Vaciar cola ($totalPendingSync)", maxLines = 1)
                    }
                }
            }

            // Encabezado compacto de eventos con botón de vaciado solo si hay registros
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "EVENTOS (${recentLogs.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (recentLogs.isNotEmpty()) {
                        IconButton(
                            onClick = { confirmAction = "logs" },
                            modifier = Modifier.testTag("monitor_clear_logs_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Vaciar eventos",
                                tint = CrimsonError,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (recentLogs.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.empty_logs_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }
            } else {
                items(recentLogs.take(40), key = { it.id }) { log ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = CarbonSurfaceHigh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CarbonBorder),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LogLevelBadge(nivel = log.nivel)
                                    Text(
                                        text = log.evento,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = Formatters.formatDateTime(log.fecha),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${log.idApp} — ${log.detalle}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onDeleteLog(log) },
                                modifier = Modifier.testTag("delete_log_${log.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Eliminar evento",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmAction != null) {
        val isQueue = confirmAction == "queue"
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = CarbonSurfaceHigh,
            title = { Text(if (isQueue) "¿Vaciar cola?" else "¿Vaciar eventos?") },
            text = {
                Text(
                    if (isQueue) "Se borrarán todos los mensajes pendientes."
                    else "Se eliminarán todos los eventos registrados.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmAction = null
                        if (isQueue) onClearQueue() else onClearLogs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                ) {
                    Text("Vaciar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun FlushQueueButton(
    pendingCount: Int,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = !busy,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("flush_queue_button"),
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
    ) {
        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Cola ($pendingCount)", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ExportLogsButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = !busy,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("export_logs_button"),
        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
    ) {
        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_export_logs), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
