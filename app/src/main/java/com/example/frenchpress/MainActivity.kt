package com.example.frenchpress

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Change your times here
private const val STEEP_SECONDS = 4 * 60
private const val REST_SECONDS = 5 * 60

// While counting down, the screen dims after this long without a touch
private const val DIM_AFTER_SECONDS = 10
private const val DIM_BRIGHTNESS = 0.01f // backlight, 0 to 1: roughly 5% on the phone's slider
private const val DIM_SHADE = 0.6f // extra darkening drawn over the app, 0 to 1

private val Cream = Color(0xFFF6ECE2)
private val Dark = Color(0xFF1B1412)

// plunger = height of the mesh, as a fraction of the screen
enum class Phase(val seconds: Int, val plunger: Float, val label: String) {
    IDLE(0, 0.13f, ""),
    STEEP(STEEP_SECONDS, 0.13f, "steeping"),
    PRESS(0, 0.39f, "press now"),
    REST(REST_SECONDS, 0.83f, "resting"),
    DONE(0, 0.83f, ""),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { CoffeeTimer() }
    }
}

@Composable
fun CoffeeTimer() {
    val context = LocalContext.current
    val view = LocalView.current
    var phase by rememberSaveable { mutableStateOf(Phase.IDLE) }
    var endAt by rememberSaveable { mutableStateOf(0L) }
    var left by remember { mutableStateOf(0L) } // milliseconds

    fun start(next: Phase) {
        left = next.seconds * 1000L
        endAt = SystemClock.elapsedRealtime() + left
        phase = next
    }

    // Screen stays on from the first countdown until the coffee is ready
    view.keepScreenOn = phase != Phase.IDLE && phase != Phase.DONE

    // Dim like the Clock app: a touch or the end of a countdown brightens it again
    var touches by remember { mutableStateOf(0) }
    var dimmed by remember { mutableStateOf(false) }
    val shade by animateFloatAsState(if (dimmed) DIM_SHADE else 0f, tween(500), label = "shade")
    val window = (context as Activity).window
    fun setBrightness(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value }
    }
    LaunchedEffect(phase, touches) {
        dimmed = false
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        if (phase.seconds > 0) {
            delay(DIM_AFTER_SECONDS * 1000L)
            dimmed = true
            setBrightness(DIM_BRIGHTNESS)
        }
    }

    BackHandler(enabled = phase != Phase.IDLE) { phase = Phase.IDLE }

    LaunchedEffect(phase) {
        if (phase.seconds == 0) return@LaunchedEffect
        while (SystemClock.elapsedRealtime() < endAt) {
            left = endAt - SystemClock.elapsedRealtime()
            delay(50)
        }
        alert(context)
        phase = if (phase == Phase.STEEP) Phase.PRESS else Phase.DONE
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    touches++
                }
            }
        }
    ) {
        PressBackground(phase, left)

        Crossfade(phase, animationSpec = tween(600), label = "text") { shown ->
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (shown.seconds > 0) {
                    val seconds = (left + 999) / 1000
                    Text(
                        "%d:%02d".format(seconds / 60, seconds % 60),
                        color = Cream, fontSize = 72.sp, fontWeight = FontWeight.Bold,
                    )
                }
                if (shown.label.isNotEmpty()) {
                    Text(
                        shown.label, color = Cream, fontWeight = FontWeight.SemiBold,
                        fontSize = if (shown == Phase.PRESS) 48.sp else 20.sp,
                    )
                }
            }
        }

        val bottom = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 40.dp)
        when (phase) {
            Phase.IDLE -> BigButton(Icons.Filled.PlayArrow, "Start", bottom) { start(Phase.STEEP) }
            Phase.PRESS -> BigButton(Icons.Filled.KeyboardArrowDown, "I pressed it", bottom) { start(Phase.REST) }
            Phase.DONE -> BigButton(Icons.Filled.Check, "Done", bottom) { phase = Phase.IDLE }
            else -> Unit // no button while counting down; the back gesture cancels
        }

        // drawn last so it covers everything; it doesn't block touches
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
    }
}

@Composable
fun BigButton(icon: ImageVector, description: String, modifier: Modifier, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(96.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Cream, contentColor = Dark),
    ) { Icon(icon, description, Modifier.size(56.dp)) }
}

/** The whole screen as a French press: coffee, bubbles, plunger and progress ring. */
@Composable
fun PressBackground(phase: Phase, left: Long) {
    val pressed = phase == Phase.REST || phase == Phase.DONE
    val plunger by animateFloatAsState(phase.plunger, tween(2500), label = "plunger")
    val coffee by animateColorAsState(
        if (pressed) Color(0xFF38190D) else Color(0xFF4A2A1A), tween(2500), label = "coffee",
    )
    val settled by animateFloatAsState(if (pressed) 1f else 0f, tween(2500), label = "settled")
    val ring by animateFloatAsState(if (phase.seconds > 0) 1f else 0f, tween(1000), label = "ring")
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
        0f, 1f, infiniteRepeatable(tween(20000, easing = LinearEasing)), label = "drift",
    )

    // fixed random specks: x, y (denser near the bottom), size
    val grounds = remember {
        val random = Random(7)
        List(350) { Triple(random.nextFloat(), sqrt(random.nextFloat()), random.nextFloat()) }
    }

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val u = w / 390f // one unit of the concept art
        val surface = h * 0.18f
        val mesh = h * plunger

        drawRect(Dark)
        drawRect(coffee, Offset(0f, surface), Size(w, h - surface))

        // foam and bubbles fade out as the plunger goes down
        val loose = 1f - settled
        drawRect(Color(0xFF8A5A36), Offset(0f, surface), Size(w, 46 * u), alpha = loose)
        for (i in 0 until 14) {
            val x = w * ((i * 0.37f) % 1f)
            val y = h - (h - surface) * ((i * 0.61f + drift) % 1f)
            drawCircle(Color(0xFFC8925F), (2 + i % 3) * u, Offset(x, y), alpha = 0.5f * loose)
        }

        // grounds fade in and get squeezed under the mesh
        val top = mesh + 34 * u // just below the coil
        drawRect(Color(0xFF24120A), Offset(0f, mesh), Size(w, h - mesh), alpha = settled)
        for ((x, y, r) in grounds) {
            drawCircle(
                if (r > 0.5f) Color(0xFF5C3520) else Color(0xFF452616),
                (1.5f + 3 * r) * u,
                Offset(w * x, top + (h - top) * y),
                alpha = settled,
            )
        }

        // plunger: rod, plate and filter
        drawRect(Color(0xFFB9B4B0), Offset(w / 2 - 4 * u, 0f), Size(8 * u, mesh))
        drawRoundRect(Color(0xFFD9D5D1), Offset(14 * u, mesh), Size(w - 28 * u, 14 * u), CornerRadius(7 * u))
        drawCoil(mesh + 22 * u, u)

        if (ring > 0f) {
            val radius = 130 * u
            val progress = if (phase.seconds > 0) left / (phase.seconds * 1000f) else 0f
            drawCircle(coffee, radius, alpha = ring) // hides the rod behind the countdown
            drawCircle(Cream, radius, alpha = 0.18f * ring, style = Stroke(20 * u))
            if (progress > 0f) {
                drawArc(
                    Cream, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                    topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2),
                    alpha = ring, style = Stroke(20 * u, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** The spring around the filter: a line that loops as it moves right. */
private fun DrawScope.drawCoil(y: Float, u: Float) {
    val loops = 24
    val start = 24 * u
    val pitch = (size.width - 2 * start) / loops
    val end = loops * 2 * PI.toFloat()
    val path = Path().apply {
        var t = 0f
        moveTo(start, y - 8 * u)
        while (t < end) {
            t = minOf(t + 0.2f, end)
            lineTo(start + pitch * t / (2 * PI.toFloat()) + 7 * u * sin(t), y - 8 * u * cos(t))
        }
    }
    drawPath(path, Color(0xFFB9B4B0), style = Stroke(3 * u, cap = StrokeCap.Round))
}

private fun alert(context: Context) {
    val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
    context.getSystemService(Vibrator::class.java)
        .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1), alarm)
}
