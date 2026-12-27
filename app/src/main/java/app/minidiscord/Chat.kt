package app.minidiscord

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun time(seconds: Double): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date((seconds * 1000).toLong()))

@Composable
fun ChatScreen() {
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf<Message?>(null) }
    val list = rememberLazyListState()
    val newest = Room.messages.lastOrNull()?.id
    LaunchedEffect(newest) {
        Room.unread = 0
        list.scrollToItem(0)
    }
    LaunchedEffect(text) {
        if (text.isEmpty()) Room.typing(false) else {
            Room.typing(true)
            delay(2000)
            Room.typing(false)
        }
    }
    Column(Modifier.fillMaxSize().background(Background).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Room.chatOpen = false }) { Glyph(R.drawable.ic_close, "Fechar chat") }
            Text("Mensagens", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = list, reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(Room.messages.asReversed(), key = { it.id }) { message ->
                MessageRow(message) { menu = message }
            }
            item {
                if (Room.messages.size >= 100) {
                    TextButton({ Room.loadOlder() }, Modifier.fillMaxWidth()) { Text("Carregar antigas") }
                }
            }
        }
        val typing = Room.people.filter { (it.typing || it.recording) && it.id != Room.me?.id }
        if (typing.isNotEmpty()) {
            val action = if (typing.any { it.recording }) "gravando" else "digitando"
            Text(
                "${typing.joinToString { it.name }} ${if (typing.size > 1) "estão" else "está"} $action…",
                Modifier.padding(horizontal = 16.dp), color = Muted, fontSize = 12.sp,
            )
        }
        val reply = Room.replyTo
        if (reply != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_reply, null, Muted, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${reply.senderName}: ${if (reply.kind == "audio") "Áudio gravado" else reply.content}",
                    Modifier.weight(1f), color = Muted, maxLines = 1,
                )
                IconButton({ Room.replyTo = null }) { Glyph(R.drawable.ic_close, "Cancelar resposta", Muted, 16.dp) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Voice.recording) {
                Text("${Voice.elapsed}s / 60s", color = Red)
                IconButton({ Voice.stop(false) }) { Glyph(R.drawable.ic_trash, "Descartar", Red) }
                Text("Gravando… (até 1 minuto)", Modifier.weight(1f), color = Red)
                IconButton({ Voice.stop(true) }) { Glyph(R.drawable.ic_send, "Enviar áudio", Green) }
            } else {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Mensagem") }, maxLines = 5)
                if (text.isEmpty()) IconButton({ Voice.record() }) { Glyph(R.drawable.ic_mic, "Gravar áudio") }
                else IconButton({
                    val sending = text
                    text = ""
                    Room.send(sending) { text = sending }
                }) { Glyph(R.drawable.ic_send, "Enviar") }
            }
        }
    }
    menu?.let { message -> MessageMenu(message) { menu = null } }
}

@Composable
private fun MessageRow(message: Message, open: () -> Unit) {
    val mine = message.senderId == Room.me?.id
    Row(Modifier.fillMaxWidth()) {
        Avatar(message.senderId, message.senderName, message.hasPhoto, 38.dp)
        Spacer(Modifier.width(8.dp))
        Column(
            Modifier.weight(1f).clip(CardShape).background(if (mine) Surface2 else Surface1)
                .combinedClickable(onClick = {}, onLongClick = open).padding(12.dp),
        ) {
            Row {
                Text(message.senderName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Text(time(message.createdAt), color = Muted, fontSize = 11.sp)
            }
            message.reply?.let { Text("↪ ${it.author}: ${it.preview}", color = Muted, fontSize = 12.sp, maxLines = 2) }
            if (message.kind == "audio") {
                val playing = Voice.playing == message.id
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Voice.toggle(message.id) }) {
                        Glyph(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Parar" else "Ouvir")
                    }
                    Column(Modifier.weight(1f)) {
                        LinearProgressIndicator(progress = { if (playing) Voice.progress else 0f }, modifier = Modifier.fillMaxWidth(), color = Green)
                        Text("Áudio · ${message.duration.toInt()}s", color = Muted, fontSize = 12.sp)
                    }
                }
            } else {
                Text(message.content)
            }
        }
    }
}

@Composable
private fun MessageMenu(message: Message, close: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text(message.senderName) },
        text = {
            Column {
                MenuItem(R.drawable.ic_reply, "Responder") { Room.replyTo = message; close() }
                if (message.kind == "text") {
                    MenuItem(R.drawable.ic_copy, "Copiar") { clipboard.setText(AnnotatedString(message.content)); close() }
                }
                if (message.senderId == Room.me?.id) {
                    MenuItem(R.drawable.ic_trash, "Apagar", Red) { Room.delete(message); close() }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Fechar") } },
    )
}
