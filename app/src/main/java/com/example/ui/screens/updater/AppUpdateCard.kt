package com.example.ui.screens.updater

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.services.updater.*
import com.example.ui.components.glass.GlassCard

@Composable
fun AppUpdateCard(
    modifier: Modifier = Modifier,
    viewModel: AppUpdateViewModel = viewModel()
) {
    val state by viewModel.updateState.collectAsStateWithLifecycle()
    val includePre by viewModel.includePrereleases.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        viewModel.onResumeCheck()
        onDispose { }
    }

    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.NewReleases, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Column {
                        Text("GitHub Releases", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Installed: v${viewModel.currentVersionName} (${viewModel.currentVersionCode})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FilledTonalIconButton(onClick = { viewModel.checkForUpdates() }, enabled = state !is UpdateState.Checking && state !is UpdateState.Downloading) {
                    Icon(Icons.Default.Refresh, "Check releases")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            when (val cur = state) {
                is UpdateState.Idle -> {
                    Text(
                        if (includePre) "Check GitHub Releases (including nightly pre-releases) to download and install APKs inside the app."
                        else "Check stable GitHub Releases to download and install APKs inside the app.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { viewModel.checkForUpdates() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Check GitHub Releases")
                    }
                }
                is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Fetching releases from GitHub...")
                }
                is UpdateState.NoReleases -> {
                    Text(
                        if (includePre) "No APK releases found yet." else "No stable releases found. Enable Include Pre-Release Builds above for nightly builds.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { viewModel.checkForUpdates() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Refresh") }
                }
                is UpdateState.ReleasesLoaded -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${cur.releases.size} release(s) available", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    cur.releases.forEachIndexed { idx, r ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (idx == 0) 0.65f else 0.35f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (r.isPrerelease) {
                                        Surface(color = Color(0xFFF59E0B).copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                                            Text("Pre-release", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD97706), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                                Text("${r.tagName} · ${r.formattedSize} · ${r.formattedDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (r.body.isNotBlank()) Text(r.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Button(onClick = { viewModel.downloadAndPrepareRelease(r) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Default.CloudDownload, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Download & Install ${r.assetName}", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                is UpdateState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Downloading ${cur.release.name}...", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(progress = { cur.progress }, modifier = Modifier.fillMaxWidth().height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${formatFileSize(cur.bytesDownloaded)} / ${formatFileSize(cur.totalBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatDownloadSpeed(cur.speedBytesPerSec), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
                is UpdateState.Validating -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Verifying APK package & signature...")
                }
                is UpdateState.ReadyToInstall -> {
                    val hasPerm = viewModel.canRequestPackageInstalls()
                    Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Ready to Install: ${cur.release.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("APK v${cur.validation.versionName} (${cur.validation.versionCode}) verified.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { viewModel.resetState() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
                        Button(onClick = { if (hasPerm) viewModel.installApk(cur.apkFile) else viewModel.openInstallPermissionSettings() }, modifier = Modifier.weight(1.4f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.InstallMobile, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (hasPerm) "Install APK" else "Allow Installs")
                        }
                    }
                }
                is UpdateState.Installing -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Opening Android installer...")
                    }
                    OutlinedButton(onClick = { viewModel.checkForUpdates() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Back to Releases") }
                }
                is UpdateState.Error -> {
                    Text(cur.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { viewModel.checkForUpdates() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Retry") }
                }
            }
        }
    }
}
