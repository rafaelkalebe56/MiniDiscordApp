package app.minidiscord

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Rational
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

fun Modifier.entrance(): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
    graphicsLayer {
        alpha = progress.value
        translationY = (1 - progress.value) * 40.dp.toPx()
    }
}

fun Modifier.pressScale(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            waitForUpOrCancellation()
            pressed = false
        }
    }.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun dayGroup(seconds: Double): String {
    val day = Instant.ofEpochMilli((seconds * 1000).toLong()).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    val days = ChronoUnit.DAYS.between(day, today)
    fun week(date: LocalDate) = date.get(IsoFields.WEEK_BASED_YEAR) to date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    fun month(date: LocalDate) = date.year to date.monthValue
    return when {
        days <= 0 -> "Hoje"
        days == 1L -> "Ontem"
        days == 2L -> "Antes de ontem"
        week(day) == week(today) -> "Esta semana"
        week(day) == week(today.minusWeeks(1)) -> "Semana passada"
        month(day) == month(today) -> "Este mês"
        month(day) == month(today.minusMonths(1)) -> "Mês passado"
        day.year == today.year -> "Este ano"
        day.year == today.year - 1 -> "Ano passado"
        else -> "Antigo"
    }
}

@Composable
fun ViewersDialog(viewers: List<Person>, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Assistindo (${viewers.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (viewers.isEmpty()) Text("Ninguém está assistindo.", color = Muted)
                viewers.forEach {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(it.id, it.name, it.hasPhoto, 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(it.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Fechar") } },
    )
}

fun enterPip(activity: Activity) {
    if (Room.screen != Screen.ROOM || Room.videos.isEmpty() || Room.sharing) return
    runCatching {
        activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
    }
}

fun watchNetwork(context: Context) {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    var last: Network? = null
    manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (last != null && last != network) Room.needRejoin = true
            last = network
        }
    })
}
