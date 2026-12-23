package com.sekarkishore.callrecorder

import android.net.Uri
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.DocumentsContract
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
import java.text.DateFormat
import java.util.Date

private data class RecordingLog(val uri: String, val name: String, val addedAt: Long) {
    fun encode(): String {
        val name64 = Base64.encodeToString(name.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
        val uri64 = Base64.encodeToString(uri.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
        return "$addedAt|$uri64|$name64"
    }
    companion object {
        fun decode(value: String): RecordingLog? = runCatching {
            val p = value.split("|", limit = 3)
            RecordingLog(
                String(Base64.decode(p[1], Base64.NO_WRAP or Base64.URL_SAFE)),
                String(Base64.decode(p[2], Base64.NO_WRAP or Base64.URL_SAFE)),
                p[0].toLong()
            )
        }.getOrNull()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    RecorderBackupScreen(
                        preferences = getSharedPreferences("recorder_app_preferences", MODE_PRIVATE),
                        onDescribeFile = ::describeAudio,
                        onPlayFile = ::playAudio,
                        onDuration = ::audioDuration,
                        onListFolder = ::listAudioInFolder
                    )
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
        retriever.setDataSource(this, uri)
        val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        retriever.release()
        if (ms <= 0L) "Duration unavailable" else "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
    }.getOrDefault("Duration unavailable")

    private fun listAudioInFolder(treeUri: Uri): List<Uri> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        val result = mutableListOf<Uri>()
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE)
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val mime = cursor.getString(mimeColumn) ?: ""
                if (mime.startsWith("audio/") || mime == "application/octet-stream") {
                    val documentId = cursor.getString(idColumn)
                    result += DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                }
            }
        }
        return result
    }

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
    onDescribeFile: (Uri) -> String,
    onPlayFile: (Uri) -> Unit,
    onDuration: (Uri) -> String,
    onListFolder: (Uri) -> List<Uri>
) {
    val context = LocalContext.current
    var logs by remember {
        mutableStateOf(preferences.getStringSet("recording_history", emptySet())
            .orEmpty().mapNotNull(RecordingLog::decode).sortedByDescending { it.addedAt })
    }
    var status by remember { mutableStateOf("Choose your Samsung call-recordings folder to import recordings.") }
    var callFolder by remember { mutableStateOf(preferences.getString("samsung_call_folder", null)) }
    var folderBusy by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf("All") }
    var autoPreference by remember { mutableStateOf(preferences.getBoolean("auto_record_preference", false)) }
    var incomingPreference by remember { mutableStateOf(preferences.getBoolean("incoming_preference", true)) }
    var outgoingPreference by remember { mutableStateOf(preferences.getBoolean("outgoing_preference", true)) }

    fun saveLogs(updated: List<RecordingLog>) {
        logs = updated.sortedByDescending { it.addedAt }
        preferences.edit().putStringSet("recording_history", logs.map { it.encode() }.toSet()).apply()
    }

    fun importFolder(uri: Uri) {
        folderBusy = true
        runCatching {
            val imported = onListFolder(uri).map { audioUri ->
                val name = onDescribeFile(audioUri).substringBefore("\n")
                RecordingLog(audioUri.toString(), name, System.currentTimeMillis())
            }
            val known = logs.map { it.uri }.toSet()
            val newItems = imported.filterNot { it.uri in known }
            saveLogs(logs + newItems)
            status = "Folder scan complete: ${imported.size} audio file(s), ${newItems.size} new."
        }.onFailure {
            status = "Could not read this folder. Select the folder containing the recordings and allow access."
        }
        folderBusy = false
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            callFolder = uri.toString()
            preferences.edit().putString("samsung_call_folder", uri.toString()).apply()
            importFolder(uri)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val name = onDescribeFile(uri).substringBefore("\n")
            saveLogs(logs + RecordingLog(uri.toString(), name, System.currentTimeMillis()))
            status = "Added to this app's history. The original audio file was not changed."
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Call Recordings", style = MaterialTheme.typography.headlineSmall)
        Text("One place for recordings saved on this phone and recordings backed up to your cloud account.")

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cellular call recording is not active", style = MaterialTheme.typography.titleMedium)
                Text("This build cannot capture incoming or outgoing cellular-call audio. Android 14 does not grant ordinary apps reliable access to both sides of a phone call. No recording is happening in the background.")
                Text("Use a recording feature explicitly supported by your phone, with the participants' knowledge and consent, then add its audio file here. This app will not hide required Android recording indicators.")
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Phone", "Cloud").forEach { tab ->
                FilterChip(selected = selectedTab == tab, onClick = { selectedTab = tab }, label = { Text(tab) })
            }
        }

        if (selectedTab != "Cloud") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Phone recordings (" + logs.size + ")", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Button(onClick = { picker.launch(arrayOf("audio/*")) }) { Text("Add file") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { folderPicker.launch(null) }, enabled = !folderBusy) {
                    Text("Choose Samsung call folder")
                }
                if (callFolder != null) {
                    OutlinedButton(onClick = { importFolder(Uri.parse(callFolder)) }, enabled = !folderBusy) {
                        Text(if (folderBusy) "Scanning…" else "Refresh")
                    }
                }
            }
            Text("Select the folder containing Samsung Phone recordings (often Recordings/Call). The app only reads audio files in the folder you choose.", style = MaterialTheme.typography.bodySmall)
            if (logs.isEmpty()) {
                Text("No phone recordings added yet. Tap Add to choose an audio file.")
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(logs, key = { it.encode() }) { log ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(log.name, style = MaterialTheme.typography.titleSmall)
                                Text("Phone • " + DateFormat.getDateTimeInstance().format(Date(log.addedAt)))
                                Text(onDuration(Uri.parse(log.uri)), style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { runCatching { onPlayFile(Uri.parse(log.uri)) }.onFailure { status = "No audio player is available for this file." } }) { Text("Play") }
                                    OutlinedButton(onClick = { saveLogs(logs.filterNot { it == log }); status = "App history entry removed. Original audio file was kept." }) { Text("Remove from list") }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { saveLogs(emptyList()); status = "Phone recording list cleared. Original audio files were not deleted." }, Modifier.fillMaxWidth()) { Text("Clear app list only") }
            }
        }

        if (selectedTab == "Cloud" || selectedTab == "All") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cloud recordings", style = MaterialTheme.typography.titleMedium)
                    Text("Cloud sync is not connected in this app build. No cloud recordings can be listed or played until a secure cloud API and account sign-in are configured.")
                }
            }
        }

        Text(status, style = MaterialTheme.typography.bodySmall)
        Text("This screen lists audio files you choose. It does not secretly record calls, access or change Android call/data logs, or upload audio without a configured cloud service.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
private fun PreferenceRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
