package com.sekarkishore.callrecorder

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
                        onDescribeFile = ::describeAudio
                    )
                }
            }
        }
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
    onDescribeFile: (Uri) -> String
) {
    val context = LocalContext.current
    var logs by remember {
        mutableStateOf(preferences.getStringSet("recording_history", emptySet())
            .orEmpty().mapNotNull(RecordingLog::decode).sortedByDescending { it.addedAt })
    }
    var status by remember { mutableStateOf("Choose an audio file created by a recorder you are authorized to use.") }
    var autoPreference by remember { mutableStateOf(preferences.getBoolean("auto_record_preference", false)) }
    var incomingPreference by remember { mutableStateOf(preferences.getBoolean("incoming_preference", true)) }
    var outgoingPreference by remember { mutableStateOf(preferences.getBoolean("outgoing_preference", true)) }

    fun saveLogs(updated: List<RecordingLog>) {
        logs = updated.sortedByDescending { it.addedAt }
        preferences.edit().putStringSet("recording_history", logs.map { it.encode() }.toSet()).apply()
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
        Text("Call Recording Backup", style = MaterialTheme.typography.headlineSmall)
        Text("A private backup companion for recordings made with supported, consent-based recording tools.")

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Recording preferences", style = MaterialTheme.typography.titleMedium)
                Text("These preferences do not enable call capture by themselves. Android/Samsung support and local law determine recording availability.")
                PreferenceRow("Automatic mode preference", autoPreference) {
                    autoPreference = it
                    preferences.edit().putBoolean("auto_record_preference", it).apply()
                }
                PreferenceRow("Incoming calls", incomingPreference) {
                    incomingPreference = it
                    preferences.edit().putBoolean("incoming_preference", it).apply()
                }
                PreferenceRow("Outgoing calls", outgoingPreference) {
                    outgoingPreference = it
                    preferences.edit().putBoolean("outgoing_preference", it).apply()
                }
            }
        }

        Button(onClick = { picker.launch(arrayOf("audio/*")) }, Modifier.fillMaxWidth()) {
            Text("Add existing recording")
        }

        Text("App recording history (" + logs.size + ")", style = MaterialTheme.typography.titleMedium)
        if (logs.isEmpty()) {
            Text("No recording entries yet.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(logs, key = { it.encode() }) { log ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(log.name, style = MaterialTheme.typography.titleSmall)
                            Text(DateFormat.getDateTimeInstance().format(Date(log.addedAt)))
                            Button(onClick = {
                                saveLogs(logs.filterNot { it == log })
                                status = "History entry deleted. The original audio file was kept."
                            }) { Text("Delete history entry only") }
                        }
                    }
                }
            }
            Button(onClick = {
                saveLogs(emptyList())
                status = "App history cleared. Audio files and Android system logs were not changed."
            }, Modifier.fillMaxWidth()) { Text("Clear app history only") }
        }

        Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
            "This version does not record cellular calls in the background or upload audio. It does not access, clear, or modify Android mobile-data usage logs or system call history.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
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
