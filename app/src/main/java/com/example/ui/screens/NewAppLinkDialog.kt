package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.CoreRepository
import com.example.data.local.AppRegistrada
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.QrCodeCard
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCoreLayout
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters

@Composable
fun NewAppLinkDialog(
    createdApp: AppRegistrada?,
    onCreate: (String) -> Unit,
    onCopy: (String, String) -> Unit,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val layout = LocalCoreLayout.current
    var nameInput by remember { mutableStateOf("") }
    var showCredentials by remember { mutableStateOf(false) }
    var revealToken by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = layout.screenPadding, vertical = 16.dp)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            val qrSize = min(maxWidth - 72.dp, layout.qrMaxSize).coerceAtLeast(136.dp)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = CarbonSurface,
                shape = RoundedCornerShape((22f * layout.scaleFactor).coerceIn(16f, 24f).dp),
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(layout.cardPadding + 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (createdApp == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("new_app_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Regresar",
                                    tint = TextPrimary,
                                )
                            }
                            Text(
                                text = stringResource(R.string.action_new_link),
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Nombre de la app") },
                            singleLine = true,
                            trailingIcon = {
                                if (nameInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = { nameInput = "" },
                                        modifier = Modifier.testTag("clear_new_app_name_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Clear,
                                            contentDescription = "Limpiar nombre",
                                            tint = TextSecondary,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_app_name_input"),
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.action_cancel))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { onCreate(nameInput) },
                                enabled = nameInput.trim().isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = EmeraldOnPrimary,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("confirm_create_app_button"),
                            ) {
                                Text(stringResource(R.string.action_create))
                            }
                        }
                    } else {
                        val link = remember(createdApp) { CoreRepository.buildConnectLink(createdApp) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("qr_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Regresar",
                                    tint = TextPrimary,
                                )
                            }
                            Text(
                                text = createdApp.nombre,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        QrCodeCard(
                            content = link,
                            modifier = Modifier.size(qrSize),
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        CopyableCodeBlock(
                            label = "LINK DE CONEXIÓN",
                            value = link,
                            onCopy = { onCopy("Link", it) },
                        )

                        TextButton(
                            onClick = { showCredentials = !showCredentials },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("toggle_credentials_button"),
                        ) {
                            Text(
                                text = if (showCredentials) "Ocultar credenciales" else "Ver credenciales",
                                color = TextSecondary,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showCredentials) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        AnimatedVisibility(visible = showCredentials) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyableCodeBlock(
                                    label = "ID_APP",
                                    value = createdApp.idApp,
                                    onCopy = { onCopy("ID_APP", it) },
                                )
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "TOKEN SECRETO",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                            )
                                            Text(
                                                text = if (revealToken) createdApp.tokenLink else Formatters.maskToken(createdApp.tokenLink),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                                color = CyanSecondary,
                                                maxLines = 2,
                                            )
                                        }
                                        IconButton(onClick = { revealToken = !revealToken }) {
                                            Icon(
                                                imageVector = if (revealToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Mostrar u ocultar token",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(onClick = { onCopy("Token", createdApp.tokenLink) }) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copiar token",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        if (layout.stackHorizontalControls) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { onShare(link) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("share_link_button"),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_share), maxLines = 1)
                                }
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = EmeraldOnPrimary,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("close_qr_dialog_button"),
                                ) {
                                    Text(stringResource(R.string.action_close), maxLines = 1)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { onShare(link) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("share_link_button"),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_share), maxLines = 1)
                                }
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = EmeraldOnPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("close_qr_dialog_button"),
                                ) {
                                    Text(stringResource(R.string.action_close), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
