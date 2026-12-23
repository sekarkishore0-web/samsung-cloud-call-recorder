package com.sekarkishore.callrecorder

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RecorderBackupScreen(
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
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex) else "Selected audio"
                val bytes = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
                val sizeText = if (bytes >= 0) "%.2f MB".format(bytes / 1_048_576.0) else "Size unavailable"
                return "$name\n$sizeText"
            }
        }
        return "Audio file selected"
    }
}

@Composable
private fun RecorderBackupScreen(onDescribeFile: (Uri) -> String) {
    var selectedFile by remember { mutableStateOf("No recording selected") }
    var status by remember { mutableStateOf("Choose an audio file created by a recorder you are authorized to use.") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedFile = onDescribeFile(uri)
            status = "File selected locally. Cloud backup is not configured yet."
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Call Recording Backup", style = MaterialTheme.typography.headlineSmall)
        Text(
            "A secure backup companion for recordings made with supported, consent-based recording tools.",
            style = MaterialTheme.typography.bodyMedium
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Selected recording", style = MaterialTheme.typography.titleMedium)
                Text(selectedFile, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(
            onClick = { picker.launch(arrayOf("audio/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Choose audio recording")
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
            "Recording controls and indicators are managed by Android/Samsung. This app does not record calls or hide recording activity.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
        Text(
            "Next: configure authenticated cloud storage and email notifications. No audio is uploaded by this starter build.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
