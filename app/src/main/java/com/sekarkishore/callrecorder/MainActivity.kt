package com.sekarkishore.callrecorder

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.text.DateFormat
import java.util.Date

private data class RecordingLog(val uri: String, val name: String, val addedAt: Long) {
    fun encode(): String {
        val n = Base64.encodeToString(name.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
        val u = Base64.encodeToString(uri.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
        return "$addedAt|$u|$n"
    }
    companion object {
        fun decode(value: String): RecordingLog? = runCatching {
            val p = value.split("|", limit = 3)
            RecordingLog(String(Base64.decode(p[1], Base64.NO_WRAP or Base64.URL_SAFE)),
                String(Base64.decode(p[2], Base64.NO_WRAP or Base64.URL_SAFE)), p[0].toLong())
        }.getOrNull()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    RecorderBackupScreen(getSharedPreferences("recorder_app_preferences", MODE_PRIVATE),
                        ::playAudio, ::audioDuration, ::describeAudio)
                }
            }
        }
    }

    private fun playAudio(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, contentResolver.getType(uri) ?: "audio/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    private fun audioDuration(uri: Uri): String = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms <= 0L) "Duration unavailable" else "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
        } finally { retriever.release() }
    }.getOrDefault("Duration unavailable")

    private fun describeAudio(uri: Uri): String {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (ni >= 0) cursor.getString(ni) else "Selected audio"
                val bytes = if (si >= 0 && !cursor.isNull(si)) cursor.getLong(si) else -1L
                val size = if (bytes >= 0) "%.2f MB".format(bytes / 1_048_576.0) else "Size unavailable"
                return "$name\n$size"
            }
        }
        return "Audio file selected"
    }
}

@Composable
private fun RecorderBackupScreen(
    preferences: android.content.SharedPreferences,
    onPlayFile: (Uri) -> Unit,
    onDuration: (Uri) -> String,
    onDescribeFile: (Uri) -> String
) {
    val context = LocalContext.current
    var logs by remember {
        mutableStateOf(preferences.getStringSet("recording_history", emptySet()).orEmpty()
            .mapNotNull(RecordingLog::decode).sortedByDescending { it.addedAt })
    }
    var status by remember { mutableStateOf("Choose the folder containing Samsung call recordings.") }
    var selectedTab by remember { mutableStateOf("All") }

    fun saveLogs(updated: List<RecordingLog>) {
        logs = updated.distinctBy { it.uri }.sortedByDescending { it.addedAt }
        preferences.edit().putStringSet("recording_history", logs.map { it.encode() }.toSet()).apply()
    }
    fun addAudio(uri: Uri) {
        if (logs.none { it.uri == uri.toString() }) {
            val name = onDescribeFile(uri).substringBefore("\n").ifBlank { "Call recording" }
            saveLogs(logs + RecordingLog(uri.toString(), name, System.currentTimeMillis()))
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            addAudio(uri)
            status = "Recording added. The original audio file was not changed."
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Folder unavailable")
                val found = mutableListOf<DocumentFile>()
                fun collect(folder: DocumentFile, depth: Int) {
                    if (depth > 5) return
                    folder.listFiles().forEach { item ->
                        if (item.isDirectory) collect(item, depth + 1)
                        else {
                            val ext = item.name.orEmpty().substringAfterLast('.', "").lowercase()
                            if (item.type?.startsWith("audio/") == true ||
                                ext in setOf("m4a", "amr", "3gp", "mp3", "wav", "aac", "ogg", "opus", "flac")) found.add(item)
                        }
                    }
                }
                collect(root, 0)
                var imported = 0
                found.forEach { file ->
                    if (logs.none { it.uri == file.uri.toString() }) {
                        addAudio(file.uri)
                        imported++
                    }
                }
                status = if (imported > 0) "Imported $imported recording(s). Originals remain in Samsung storage."
                    else "No new audio found. Select the folder that contains the call recordings."
            }.onFailure {
                status = "Could not read this folder. Try selecting the Call or Recordings folder in My Files."
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Call Recorder Pro", style = MaterialTheme.typography.headlineSmall)
        Text("Samsung call-recording library", style = MaterialTheme.typography.titleMedium)
        Text("Manage and play recordings already saved by Samsung Phone. This app does not capture cellular call audio.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Phone", "Cloud").forEach { tab ->
                FilterChip(selected = selectedTab == tab, onClick = { selectedTab = tab }, label = { Text(tab) })
            }
        }
        if (selectedTab != "Cloud") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Phone recordings (@@COUNT@@)".replace("@@COUNT@@", logs.size.toString()),
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { filePicker.launch(arrayOf("audio/*")) }) { Text("Add file") }
            }
            Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                Text("Import Samsung recordings folder")
            }
            Text("In the folder picker, open Internal storage and look for Recordings or Call.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            if (logs.isEmpty()) Text("No recordings imported yet.")
            else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(logs, key = { it.uri }) { log ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(log.name, style = MaterialTheme.typography.titleSmall)
                                Text("On this phone • " + DateFormat.getDateTimeInstance().format(Date(log.addedAt)))
                                Text(onDuration(Uri.parse(log.uri)), style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        runCatching { onPlayFile(Uri.parse(log.uri)) }
                                            .onFailure { status = "No compatible audio player is available." }
                                    }) { Text("Play") }
                                    OutlinedButton(onClick = {
                                        saveLogs(logs.filterNot { it.uri == log.uri })
                                        status = "Removed from app list only. Original audio was kept."
                                    }) { Text("Remove from list") }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = {
                    saveLogs(emptyList())
                    status = "App list cleared. Original Samsung audio files were not deleted."
                }, modifier = Modifier.fillMaxWidth()) { Text("Clear app list only") }
            }
        }
        if (selectedTab == "Cloud" || selectedTab == "All") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cloud recordings", style = MaterialTheme.typography.titleMedium)
                    Text("Cloud backup is not connected yet. Your recordings remain on this phone.")
                }
            }
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text("Removing a list entry never deletes the original recording. Choose recordings only when you have permission to access them.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}
