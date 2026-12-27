package app.minidiscord

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun GlassButton(label: String, tint: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier.fillMaxWidth().height(56.dp).alpha(if (enabled) 1f else 0.45f).clip(shape)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.38f), tint.copy(alpha = 0.14f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.1f))), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun LinkScreen(done: () -> Unit) {
    var server by remember { mutableStateOf(Api.server) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF2A1F5C), Background, Color(0xFF07303A))))
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(72.dp))
        Glyph(R.drawable.ic_chat, null, Ink, 64.dp)
        Text("Mini Discord", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text("Cole o link da sala", color = Muted)
        OutlinedTextField(
            server, { server = it; error = "" }, Modifier.fillMaxWidth(), label = { Text("Link") }, singleLine = true,
            shape = RoundedCornerShape(20.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (error.isNotEmpty()) Text(error, color = Red)
        GlassButton("Entrar", Color(0xFFA896FF), enabled = server.isNotBlank()) {
            if (Room.connect(server)) done() else error = "Use um link https ou http://127.0.0.1:8080."
        }
        GlassButton("Sair", Red) { (context as? android.app.Activity)?.finishAndRemoveTask() }
    }
}
