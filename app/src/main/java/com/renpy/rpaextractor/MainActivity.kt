package com.renpy.rpaextractor

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Screen() } }
    }
}

private val Accent = Color(0xFF9A8BFF)
private val OnAccent = Color(0xFF2D1B7E)

@Composable
fun Screen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rpaUri by remember { mutableStateOf<Uri?>(null) }
    var dirUri by remember { mutableStateOf<Uri?>(null) }
    var running by remember { mutableStateOf(false) }
    var allFiles by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    val log = remember { mutableStateListOf<String>() }

    val pickRpa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) rpaUri = it }
    val pickDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) dirUri = it }

    val rpaName = rpaUri?.let { DocumentFile.fromSingleUri(ctx, it)?.name ?: it.toString() } ?: "Belum dipilih"
    val dirName = dirUri?.let { DocumentFile.fromTreeUri(ctx, it)?.name ?: it.toString() } ?: "Belum dipilih"

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFFA3503F), Color(0xFF8A3358), Color(0xFF3A1B66)))
        )
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
            Text("RenPy Tools", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 16.dp))
            Card(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1722)),
                border = BorderStroke(1.dp, Color(0x33FFFFFF))
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("Ekstrak arsip .rpa (RPA-2.0, 3.0, 3.2). Hanya file teks/script yang bisa diterjemahkan (.rpy, .rpyc, .py, .txt, .json, dll) yang diekstrak.",
                        color = Color(0xFFEDE0E6), fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    PillButton("Pilih file .rpa", !running) { pickRpa.launch(arrayOf("*/*")) }
                    Text(rpaName, color = Color(0xFFCDB9C2), modifier = Modifier.padding(vertical = 8.dp))
                    PillButton("Pilih folder tujuan", !running) { pickDir.launch(null) }
                    Text(dirName, color = Color(0xFFCDB9C2), modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Switch(checked = allFiles, onCheckedChange = { allFiles = it }, enabled = !running)
                        Text("Ekstrak semua file kecuali gambar/audio/video/font",
                            color = Color(0xFFEDE0E6), fontSize = 14.sp,
                            modifier = Modifier.padding(start = 12.dp))
                    }
                    PillButton("Mulai ekstrak", !running && rpaUri != null && dirUri != null) {
                        val src = rpaUri!!; val dst = dirUri!!
                        scope.launch {
                            running = true; progress = 0f; log.clear()
                            try {
                                val n = withContext(Dispatchers.IO) {
                                    RpaExtractor.extract(ctx, src, dst, allFiles,
                                        { m -> scope.launch(Dispatchers.Main) { log.add(m) } },
                                        { d, t -> progress = d.toFloat() / t })
                                }
                                log.add("Selesai: $n file diekstrak.")
                            } catch (e: Exception) {
                                log.add("Gagal: ${e.message}")
                            } finally { running = false }
                        }
                    }
                    if (running) LinearProgressIndicator(progress = { progress },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent)
                    LazyColumn(Modifier.fillMaxSize().padding(top = 12.dp)) {
                        items(log) { Text(it, color = Color(0xFFCDB9C2), fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun PillButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent,
            disabledContainerColor = Accent.copy(alpha = 0.4f), disabledContentColor = OnAccent.copy(alpha = 0.6f))
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Medium) }
}
