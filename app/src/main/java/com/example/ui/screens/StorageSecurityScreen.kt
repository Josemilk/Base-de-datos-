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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CoreSettings
import com.example.ipc.CoreDbContentProvider
import com.example.security.CertInfo
import com.example.storage.StorageStats
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceHigh
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCoreLayout
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters

@Composable
fun StorageSecurityScreen(
    settings: CoreSettings,
    storageStats: StorageStats,
    certInfo: CertInfo?,
    busy: Boolean,
    onBack: () -> Unit,
    onRefreshSd: () -> Unit,
    onPickSdFolder: () -> Unit,
    onUnlinkSd: () -> Unit,
    onClearBackupHistory: () -> Unit,
    onResetSettings: () -> Unit,
    onManualBackup: () -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onSavePort: (String) -> Unit,
    onToggleBindLan: (Boolean) -> Unit,
    onExportCaCert: () -> Unit,
    onRotateCert: () -> Unit,
    onCopy: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var portInput by remember { mutableStateOf(settings.brokerPort.toString()) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(settings.brokerPort) {
        portInput = settings.brokerPort.toString()
    }

    val layout = LocalCoreLayout.current
    val isCompact = layout.stackHorizontalControls

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = layout.screenPadding,
            end = layout.screenPadding,
            top = layout.itemSpacing,
            bottom = 36.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(layout.itemSpacing),
    ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("storage_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Regresar",
                            tint = TextPrimary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.nav_storage),
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { showResetConfirm = true },
                        modifier = Modifier.testTag("storage_reset_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Restablecer ajustes de SD y broker",
                            tint = CrimsonError,
                        )
                    }
                }
            }

            // Tarjeta Storage Access Framework (Micro SD)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CarbonSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.SdStorage,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Almacenamiento Micro SD (SAF)",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(
                                onClick = onRefreshSd,
                                enabled = !busy,
                                modifier = Modifier.testTag("refresh_sd_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Reescanear Micro SD",
                                    tint = CyanSecondary,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Base activa: ${storageStats.dbLocationLabel.ifBlank { storageStats.sdVolumeLabel }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (storageStats.sdDetected) EmeraldPrimary else CyanSecondary,
                        )
                        if (storageStats.dbPath.isNotBlank()) {
                            Text(
                                text = storageStats.dbPath,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))

                        val sdLabel = settings.sdDisplayLabel.ifBlank { "Sin vincular (requerido para backups SAF)" }
                        Text(
                            text = "Carpeta SAF de respaldo: $sdLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (settings.sdTreeUri.isNotBlank()) EmeraldPrimary else AmberWarning,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val sdSpaceText = storageStats.sdFreeBytes?.let {
                            "SD libre: ${Formatters.formatBytes(it)}"
                        } ?: storageStats.sdVolumeLabel
                        Text(
                            text = "SQLCipher: ${Formatters.formatBytes(storageStats.dbBytes)} • WAL: ${Formatters.formatBytes(storageStats.walBytes)} • $sdSpaceText",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        if (settings.lastBackupAt > 0L) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Último respaldo: ${Formatters.formatFullDate(settings.lastBackupAt)} (${settings.lastBackupFileName})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onClearBackupHistory,
                                    modifier = Modifier.testTag("clear_backup_history_button"),
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Borrar historial de respaldo",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        // Lista real de volúmenes removibles detectados por Android StorageManager
                        Text(
                            text = "VOLÚMENES REMOVIBLES DETECTADOS (${storageStats.detectedVolumes.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (storageStats.detectedVolumes.isEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = CarbonSurfaceHigh,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CarbonBorder),
                            ) {
                                Text(
                                    text = "Sin Micro SD detectada.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AmberWarning,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                storageStats.detectedVolumes.forEach { vol ->
                                    val stateLabel = when {
                                        vol.isMounted && vol.isReadOnly -> "SOLO LECTURA"
                                        vol.isMounted -> "MONTADA"
                                        else -> vol.state.uppercase()
                                    }
                                    val spaceStr = when {
                                        vol.freeBytes != null && vol.totalBytes != null ->
                                            "${Formatters.formatBytes(vol.freeBytes)} libres de ${Formatters.formatBytes(vol.totalBytes)}"
                                        vol.freeBytes != null ->
                                            "${Formatters.formatBytes(vol.freeBytes)} libres"
                                        else -> "Espacio no legible sin permiso SAF"
                                    }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = CarbonSurfaceHigh,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (vol.isMounted) EmeraldPrimary.copy(alpha = 0.45f) else CarbonBorder),
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = vol.label,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = TextPrimary,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = stateLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (vol.isMounted && !vol.isReadOnly) EmeraldPrimary else AmberWarning,
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = spaceStr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                            )
                                            if (!vol.uuid.isNullOrBlank()) {
                                                Text(
                                                    text = "UUID: ${vol.uuid}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                    color = TextMuted,
                                                )
                                            }
                                            if (!vol.path.isNullOrBlank()) {
                                                Text(
                                                    text = vol.path,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                    color = TextMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (storageStats.safFilesError != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = storageStats.safFilesError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonError,
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        val backupEnabled = settings.sdTreeUri.isNotBlank() && storageStats.safCanWrite
                        if (isCompact) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickSdButton(onPickSdFolder, Modifier.fillMaxWidth())
                                ManualBackupButton(busy, backupEnabled, onManualBackup, Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PickSdButton(onPickSdFolder, Modifier.weight(1f))
                                ManualBackupButton(busy, backupEnabled, onManualBackup, Modifier.weight(1f))
                            }
                        }

                        if (storageStats.safFilesSourceLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "CONTENIDO REAL — ${storageStats.safFilesSourceLabel.uppercase()} (${storageStats.safFiles.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (storageStats.safFiles.isEmpty()) {
                                Text(
                                    text = "La carpeta está vacía.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    storageStats.safFiles.take(20).forEach { entry ->
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = CarbonSurfaceHigh,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, CarbonBorder),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                                    contentDescription = if (entry.isDirectory) "Carpeta" else "Archivo",
                                                    tint = if (entry.isDirectory) AmberWarning else CyanSecondary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = entry.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = TextPrimary,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = if (entry.isDirectory) "Carpeta" else Formatters.formatBytes(entry.sizeBytes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextMuted,
                                                )
                                            }
                                        }
                                    }
                                    if (storageStats.safFiles.size > 20) {
                                        Text(
                                            text = "Mostrando 20 de ${storageStats.safFiles.size} elementos.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                        )
                                    }
                                }
                            }
                        }

                        if (settings.sdTreeUri.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onUnlinkSd,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("unlink_sd_button"),
                                border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Desvincular carpeta SAF", maxLines = 1)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Backup automático cada 24h",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Exporta copia .db cifrada a SAF tras checkpoint WAL",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                            Switch(
                                checked = settings.autoBackup24h,
                                onCheckedChange = onToggleAutoBackup,
                                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary),
                                modifier = Modifier.testTag("auto_backup_switch"),
                            )
                        }
                    }
                }
            }

            // Tarjeta TLS Auto-firmado y puerto real del broker
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CarbonSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Security,
                                contentDescription = null,
                                tint = CyanSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Certificado TLS 1.2 / 1.3",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = certInfo?.subject ?: "Generando certificado X.509…",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (certInfo != null) {
                            CopyableCodeBlock(
                                label = "HUELLA SHA-256",
                                value = certInfo.fingerprintSha256,
                                onCopy = { onCopy("Huella TLS", it) },
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Válido hasta: ${Formatters.formatFullDate(certInfo.validUntil)} • ${certInfo.protocols}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        if (isCompact) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportCaButton(onExportCaCert, Modifier.fillMaxWidth())
                                RotateCertButton(busy, onRotateCert, Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ExportCaButton(onExportCaCert, Modifier.weight(1f))
                                RotateCertButton(busy, onRotateCert, Modifier.weight(1f))
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { if (it.length <= 5) portInput = it.filter(Char::isDigit) },
                                label = { Text("Puerto MQTT TLS") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("broker_port_input"),
                            )
                            Button(
                                onClick = { onSavePort(portInput) },
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .testTag("save_broker_port_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = EmeraldOnPrimary),
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Aplicar", maxLines = 1)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Escuchar en red local (0.0.0.0)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Desactivado = solo loopback 127.0.0.1 en este teléfono",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                            Switch(
                                checked = settings.brokerBindLan,
                                onCheckedChange = onToggleBindLan,
                                colors = SwitchDefaults.colors(checkedTrackColor = CyanSecondary),
                                modifier = Modifier.testTag("bind_lan_switch"),
                            )
                        }
                    }
                }
            }

            // Referencia de conexión para APKs autorizadas
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CarbonSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CarbonBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Rutas de conexión",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        CopyableCodeBlock(
                            label = "CONTENT PROVIDER",
                            value = "content://${CoreDbContentProvider.AUTHORITY}",
                            onCopy = { onCopy("ContentProvider URI", it) },
                        )
                        CopyableCodeBlock(
                            label = "AIDL BOUND SERVICE",
                            value = "coredb.action.BIND_SERVICE",
                            onCopy = { onCopy("Acción AIDL", it) },
                        )
                    }
                }
            }
        }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = CarbonSurfaceHigh,
            title = { Text("¿Restablecer ajustes?") },
            text = {
                Text(
                    "Se desvinculará la carpeta SAF, se borrará el historial de respaldo y el broker volverá al puerto 8883 local.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetSettings()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                ) {
                    Text("Restablecer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun PickSdButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("pick_sd_saf_button"),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
    ) {
        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_select_sd), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ManualBackupButton(
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = !busy && enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("manual_backup_button"),
        colors = ButtonDefaults.buttonColors(
            containerColor = EmeraldPrimary,
            contentColor = EmeraldOnPrimary,
        ),
    ) {
        Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_backup_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ExportCaButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("export_ca_button"),
        colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary),
    ) {
        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_export_cert), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RotateCertButton(busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        enabled = !busy,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("rotate_cert_button"),
        border = BorderStroke(1.dp, CarbonBorder),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
    ) {
        Icon(Icons.Filled.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_rotate_cert), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
