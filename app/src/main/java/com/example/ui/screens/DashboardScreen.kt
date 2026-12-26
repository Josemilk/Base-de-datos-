package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.data.local.AppEstado
import com.example.data.local.AppRegistrada
import com.example.data.local.AppSummaryRow
import com.example.ui.components.BrokerBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceHigh
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCoreLayout
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters

@Composable
fun DashboardScreen(
    apps: List<AppSummaryRow>,
    brokerRunning: Boolean,
    brokerPort: Int,
    onOpenSettings: () -> Unit,
    onClearAll: () -> Unit,
    onToggleBlock: (AppRegistrada) -> Unit,
    onOpenLogs: (AppRegistrada) -> Unit,
    onShowQr: (AppRegistrada) -> Unit,
    onCreateNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layout = LocalCoreLayout.current
    var showClearConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = layout.screenPadding,
            end = layout.screenPadding,
            top = layout.itemSpacing,
            bottom = layout.bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(layout.itemSpacing),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BrokerBadge(running = brokerRunning, port = brokerPort)
                if (apps.isNotEmpty()) {
                    IconButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.testTag("dashboard_clear_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Vaciar todo",
                            tint = CrimsonError,
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Ajustes",
                        tint = TextSecondary,
                    )
                }
            }
        }

        if (apps.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(R.string.empty_apps_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Button(
                            onClick = onCreateNew,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = EmeraldOnPrimary,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("empty_create_app_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_new_link))
                        }
                    }
                }
            }
        } else {
            items(apps, key = { it.app.idApp }) { row ->
                CompactAppCard(
                    row = row,
                    onToggleBlock = { onToggleBlock(row.app) },
                    onOpenDetail = { onOpenLogs(row.app) },
                    onShowQr = { onShowQr(row.app) },
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = CarbonSurfaceHigh,
            title = { Text("¿Vaciar todo?") },
            text = {
                Text(
                    "Se eliminarán todas las apps registradas, sus datos, cola y logs.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                    modifier = Modifier.testTag("confirm_clear_all_apps_button"),
                ) {
                    Text("Vaciar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun CompactAppCard(
    row: AppSummaryRow,
    onToggleBlock: () -> Unit,
    onOpenDetail: () -> Unit,
    onShowQr: () -> Unit,
) {
    val layout = LocalCoreLayout.current
    val app = row.app
    val isBlocked = app.estado == AppEstado.BLOQUEADA
    val metaParts = buildList {
        add(app.idApp)
        add(Formatters.formatRelative(app.ultimoAcceso))
        if (row.mensajesPendientes > 0) add("${row.mensajesPendientes} pend.")
        if (row.errores > 0) add("${row.errores} err.")
    }.joinToString(" • ")

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_card_${app.idApp}")
            .clickable(onClick = onOpenDetail),
        color = CarbonSurface,
        shape = RoundedCornerShape(layout.cardRadius),
        border = BorderStroke(
            1.dp,
            if (isBlocked) CrimsonError.copy(alpha = 0.45f) else CarbonBorder,
        ),
    ) {
        if (layout.stackHorizontalControls) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(layout.cardPadding),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = app.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    StatusPill(estado = app.estado)
                }
                Text(
                    text = metaParts,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = when {
                        row.errores > 0 -> CrimsonError
                        row.mensajesPendientes > 0 -> AmberWarning
                        else -> TextMuted
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onShowQr,
                        modifier = Modifier.testTag("qr_button_${app.idApp}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCode2,
                            contentDescription = "Ver enlace y QR",
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(layout.iconSize + 2.dp),
                        )
                    }
                    IconButton(
                        onClick = onToggleBlock,
                        modifier = Modifier.testTag("block_button_${app.idApp}"),
                    ) {
                        Icon(
                            imageVector = if (isBlocked) Icons.Filled.CheckCircle else Icons.Filled.Block,
                            contentDescription = stringResource(if (isBlocked) R.string.action_unblock else R.string.action_block),
                            tint = if (isBlocked) EmeraldPrimary else CrimsonError,
                            modifier = Modifier.size(layout.iconSize),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = layout.cardPadding,
                        top = layout.cardPadding * 0.75f,
                        bottom = layout.cardPadding * 0.75f,
                        end = 4.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = app.nombre,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        StatusPill(estado = app.estado)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metaParts,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = when {
                            row.errores > 0 -> CrimsonError
                            row.mensajesPendientes > 0 -> AmberWarning
                            else -> TextMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onShowQr,
                    modifier = Modifier.testTag("qr_button_${app.idApp}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = "Ver enlace y QR",
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(layout.iconSize + 2.dp),
                    )
                }
                IconButton(
                    onClick = onToggleBlock,
                    modifier = Modifier.testTag("block_button_${app.idApp}"),
                ) {
                    Icon(
                        imageVector = if (isBlocked) Icons.Filled.CheckCircle else Icons.Filled.Block,
                        contentDescription = stringResource(if (isBlocked) R.string.action_unblock else R.string.action_block),
                        tint = if (isBlocked) EmeraldPrimary else CrimsonError,
                        modifier = Modifier.size(layout.iconSize),
                    )
                }
            }
        }
    }
}
