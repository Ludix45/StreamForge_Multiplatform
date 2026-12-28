package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.s
import com.example.ui.theme.*
import com.example.update.AppUpdater
import com.example.update.UpdateInfo
import kotlinx.coroutines.launch
import java.io.File

private enum class UpdatePhase { CHECKING, AVAILABLE, DOWNLOADING, READY }

/**
 * Schermata di aggiornamento mostrata all'avvio dell'app (mobile).
 * Rispetta il tema 60/30/10 Obsidian/Slate/Forge Orange.
 */
@Composable
fun AppUpdateOverlay(onDismiss: () -> Unit) {
    val strings = s
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(UpdatePhase.CHECKING) }
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var downloaded by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }
    var apkFile by remember { mutableStateOf<File?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val update = AppUpdater.checkForUpdate()
        if (update == null) {
            onDismiss()
        } else {
            info = update
            total = update.sizeBytes
            phase = UpdatePhase.AVAILABLE
        }
    }

    fun startDownload(update: UpdateInfo) {
        scope.launch {
            phase = UpdatePhase.DOWNLOADING
            errorMessage = null
            runCatching {
                AppUpdater.downloadUpdate(context, update) { done, sum ->
                    downloaded = done
                    if (sum > 0) total = sum
                }
            }.onSuccess {
                apkFile = it
                phase = UpdatePhase.READY
            }.onFailure {
                errorMessage = it.message
                phase = UpdatePhase.AVAILABLE
            }
        }
    }

    // Il controllo avviene in background: la schermata compare solo se c'è davvero un aggiornamento.
    if (phase == UpdatePhase.CHECKING) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .border(1.dp, SubtleBorder, RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            color = DarkSurface
        ) {
            Column(
                modifier = Modifier
                    .padding(28.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(AccentTint, CircleShape)
                        .border(1.dp, AccentBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = ForgeOrange,
                        modifier = Modifier.size(34.dp)
                    )
                }

                when (phase) {
                    UpdatePhase.CHECKING -> {
                        Text(
                            strings.update_screen_checking,
                            color = SoftWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        CircularProgressIndicator(color = ForgeOrange, strokeWidth = 3.dp)
                    }

                    UpdatePhase.AVAILABLE -> {
                        val update = info ?: return@Column
                        Text(
                            strings.update_screen_available,
                            color = SoftWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        VersionRow(current = BuildConfig.VERSION_NAME, target = update.versionName)
                        if (update.notes.isNotBlank()) {
                            NotesBlock(title = strings.update_screen_whats_new, notes = update.notes)
                        }
                        Text(
                            strings.update_screen_data_preserved,
                            color = SteelGrey,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        if (errorMessage != null) {
                            Text(
                                "Errore: ${errorMessage}",
                                color = CrimsonOffset,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        Button(
                            onClick = { startDownload(update) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForgeOrange,
                                contentColor = DarkBackground
                            )
                        ) {
                            Text(strings.update_screen_install_now, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onDismiss) {
                            Text(strings.update_screen_later, color = SteelGrey)
                        }
                    }

                    UpdatePhase.DOWNLOADING -> {
                        Text(
                            strings.update_screen_downloading,
                            color = SoftWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        val fraction = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = ForgeOrange,
                            trackColor = DarkSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Text(
                            "${formatBytes(downloaded)} / ${formatBytes(total)}",
                            color = SteelGrey,
                            fontSize = 13.sp
                        )
                    }

                    UpdatePhase.READY -> {
                        Text(
                            strings.update_screen_available,
                            color = SoftWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        VersionRow(current = BuildConfig.VERSION_NAME, target = info?.versionName ?: "")
                        Text(
                            strings.update_screen_data_preserved,
                            color = SteelGrey,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        if (needsPermission) {
                            Text(
                                strings.update_screen_allow_install,
                                color = ForgeGold,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        Button(
                            onClick = {
                                val file = apkFile ?: return@Button
                                val started = runCatching { AppUpdater.installUpdate(context, file) }.getOrDefault(false)
                                needsPermission = !started
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForgeOrange,
                                contentColor = DarkBackground
                            )
                        ) {
                            Text(strings.update_screen_install, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onDismiss) {
                            Text(strings.update_screen_later, color = SteelGrey)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VersionRow(current: String, target: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkSurfaceVariant, RoundedCornerShape(12.dp))
            .border(1.dp, SubtleBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(current, color = SteelGrey, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text("  →  ", color = ForgeOrange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(target, color = ForgeGold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun NotesBlock(title: String, notes: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkSurfaceVariant, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = ForgeOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            notes,
            color = BodyWhite,
            fontSize = 13.sp,
            maxLines = 7,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
    else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
}
