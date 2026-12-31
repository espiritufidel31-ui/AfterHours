package app.afterhours.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Draw-only interference layer. It does not consume touch input or change displayed text. */
@Composable
fun CyberpunkGlitchOverlay(enabled: Boolean, modifier: Modifier = Modifier) {
    val visual = LocalVisual.current
    val owner = LocalLifecycleOwner.current
    val strength = remember { Animatable(0f) }
    var effect by remember { mutableIntStateOf(0) }
    var seed by remember { mutableIntStateOf(0) }

    LaunchedEffect(
        enabled, owner, visual.theme, visual.motion, visual.randomGlitches,
        visual.glitchFrequencyMilliHz, visual.glitchDurationMs,
        visual.glitchRandomnessPercent
    ) {
        effect = 0
        strength.snapTo(0f)
        if (!enabled || visual.theme != "Cyberpunk" || !visual.motion ||
            !visual.randomGlitches || visual.glitchFrequencyMilliHz <= 0L
        ) return@LaunchedEffect

        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(GlitchTiming.sampleIntervalMillis(visual.glitchFrequencyMilliHz, visual.glitchRandomnessPercent))
            while (isActive) {
                // Schedule event starts at the configured mean rate. The effect duration is
                // shortened when necessary, so effects never overlap or build up in a queue.
                val untilNext = GlitchTiming.sampleIntervalMillis(
                    visual.glitchFrequencyMilliHz,
                    visual.glitchRandomnessPercent
                )
                effect = Random.nextInt(1, 6)
                seed = Random.nextInt()
                strength.snapTo(1f)
                val duration = visual.glitchDurationMs.coerceAtLeast(1L).coerceAtMost(untilNext)
                strength.animateTo(0f, animationSpec = tween(durationMillis = duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                val remaining = (untilNext - duration).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
            }
        }
    }

    if (enabled && visual.theme == "Cyberpunk" && visual.randomGlitches && visual.glitchFrequencyMilliHz > 0L) {
        Canvas(modifier.fillMaxSize()) {
            val alpha = (strength.value * visual.glitchIntensity.coerceIn(0f, 1f) * visual.intensity.coerceIn(0f, 1f) * .38f)
                .coerceIn(0f, .22f)
            if (alpha > .001f) drawInterference(effect, seed, alpha)
        }
    }
}

private fun DrawScope.drawInterference(effect: Int, seed: Int, alpha: Float) {
    if (size.width <= 0f || size.height <= 0f) return
    val random = Random(seed)
    val cyan = Color(0xFF80F5E7).copy(alpha = alpha)
    val magenta = Color(0xFFFF557C).copy(alpha = alpha * .82f)
    val white = Color(0xFFE8F6F5).copy(alpha = alpha * .56f)
    val narrow = (size.height / 360f).coerceAtLeast(1.5f)

    when (effect) {
        1 -> { // Short RGB ghost bars
            repeat(4) {
                val y = random.nextFloat() * size.height
                val width = size.width * (.12f + random.nextFloat() * .52f)
                val x = random.nextFloat() * (size.width - width).coerceAtLeast(0f)
                drawRect(cyan, Offset(x, y), Size(width, narrow * (1f + random.nextFloat() * 2f)))
                drawRect(magenta, Offset((x + 3f).coerceAtMost(size.width), y + narrow), Size(width * .72f, narrow))
            }
        }
        2 -> { // Brief horizontal signal displacement bands
            repeat(3) {
                val y = random.nextFloat() * size.height
                val height = narrow * (1f + random.nextFloat() * 3f)
                val x = random.nextFloat() * size.width * .28f
                drawRect(if (it % 2 == 0) cyan else magenta, Offset(x, y), Size(size.width - x, height))
            }
        }
        3 -> { // Local scanline burst
            val top = random.nextFloat() * size.height
            val band = (size.height * .075f).coerceAtLeast(10f)
            var y = top
            while (y < (top + band).coerceAtMost(size.height)) {
                drawLine(white, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += 4f
            }
            drawRect(cyan.copy(alpha = alpha * .35f), Offset(0f, top), Size(size.width, band.coerceAtMost(size.height - top)))
        }
        4 -> { // Corner/border signal flicker
            val inset = (size.minDimension * .035f).coerceAtLeast(8f)
            val right = size.width - inset
            val bottom = size.height - inset
            drawLine(cyan, Offset(inset, inset), Offset(right, inset), strokeWidth = narrow * 1.5f)
            drawLine(magenta, Offset(inset, bottom), Offset(right, bottom), strokeWidth = narrow * 1.5f)
            drawLine(white, Offset(inset, inset), Offset(inset, bottom), strokeWidth = narrow)
            drawLine(cyan, Offset(right, inset), Offset(right, bottom), strokeWidth = narrow)
        }
        else -> { // Sparse, restrained signal noise
            repeat(28) {
                val x = random.nextFloat() * size.width
                val y = random.nextFloat() * size.height
                val w = 1.5f + random.nextFloat() * 7f
                val h = 1.5f + random.nextFloat() * 3f
                drawRect(if (it % 2 == 0) cyan else magenta, Offset(x, y), Size(w, h))
            }
        }
    }
}

/** Gamma-distributed gaps keep the configured long-term average while varying event timing. */
internal object GlitchTiming {
    fun sampleIntervalMillis(rateMilliHz: Long, randomnessPercent: Int, random: Random = Random.Default): Long {
        if (rateMilliHz <= 0L) return Long.MAX_VALUE
        val meanMillis = 1_000_000.0 / rateMilliHz
        val randomness = randomnessPercent.coerceIn(0, 100) / 100.0
        if (randomness <= 0.0) return meanMillis.roundToLong().coerceAtLeast(1L)

        // A gamma distribution with shape 1/CV² has unit mean and the requested coefficient
        // of variation. At 100% randomness, shape=1, which is the exponential event process.
        val shape = (1.0 / (randomness * randomness)).coerceIn(1.0, 10_000.0)
        return (meanMillis * gammaWithUnitMean(shape, random)).roundToLong().coerceAtLeast(1L)
    }

    private fun gammaWithUnitMean(shape: Double, random: Random): Double {
        val d = shape - 1.0 / 3.0
        val c = 1.0 / sqrt(9.0 * d)
        repeat(10_000) {
            val u1 = random.nextDouble().coerceAtLeast(Double.MIN_VALUE)
            val u2 = random.nextDouble()
            val normal = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
            val base = 1.0 + c * normal
            if (base <= 0.0) return@repeat
            val v = base * base * base
            val accept = random.nextDouble()
            if (accept < 1.0 - .0331 * normal * normal * normal * normal ||
                ln(accept.coerceAtLeast(Double.MIN_VALUE)) < .5 * normal * normal + d * (1.0 - v + ln(v))
            ) return d * v / shape
        }
        return 1.0
    }
}
