package com.example.callapp

import android.Manifest
import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

class MainActivity : ComponentActivity() {
    private var call by mutableStateOf<CallManager?>(null)
    private var files by mutableStateOf(listOf<File>())
    private var player: MediaPlayer? = null

    private fun reload() {
        files = File(getExternalFilesDir(null), "calls").listFiles()
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    private fun play(f: File) {
        player?.release()
        player = MediaPlayer().apply {
            setDataSource(f.path)
            prepare()
            start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
            .launch(Manifest.permission.RECORD_AUDIO)
        reload()

        setContent {
            var room by remember { mutableStateOf("") }
            Column(Modifier.padding(16.dp)) {
                Text("Звонок записывается автоматически", Modifier.padding(bottom = 8.dp))
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("Код комнаты") }
                )
                Button(onClick = {
                    if (call == null) {
                        call = CallManager(this@MainActivity, room) {
                            runOnUiThread {
                                call = null
                                reload()
                            }
                        }
                    } else {
                        call?.hangup()
                    }
                }) {
                    Text(if (call == null) "Позвонить" else "Завершить")
                }
                Text("Записи:", Modifier.padding(top = 16.dp))
                LazyColumn {
                    items(files) { f ->
                        Text(f.name, Modifier.padding(8.dp).clickable { play(f) })
                    }
                }
            }
        }
    }
}
