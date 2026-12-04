package app.smradio.ui

import androidx.core.graphics.toColorInt
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.sin
import kotlin.random.Random

// CRT-monitor skin: phosphor green on near-black, amber accents, white-hot peaks — or another palette chosen in the
// hidden menu (D-126). The colours are read from [ThemePalette] every time, so the whole interface changes at once.
object ThemePalette {
    var current by mutableStateOf(UiPalette.GREEN)
}

private val p get() = ThemePalette.current
val Bg: Color get() = Color(p.bg)
val Panel: Color get() = Color(p.panel)
val Panel2: Color get() = Color(p.panel2)
val TextMain: Color get() = Color(p.text)   // pale phosphor
val Muted: Color get() = Color(p.muted)     // dim phosphor
val Line: Color get() = Color(p.line)
/** the classic yellow star of saved lyrics */
val Star = Color(0xFFFFD54A)
val Sand: Color get() = Color(p.sand)       // amber accent
val Lit: Color get() = Color(p.lit)         // bright phosphor
val Dim: Color get() = Color(p.dim)
val Hot: Color get() = Color(p.hot)         // hot yellow
val ErrorRed: Color get() = Color(p.error)

fun parseColor(hex: String, fallback: Color = Lit): Color = try {
    Color(hex.toColorInt())
} catch (e: IllegalArgumentException) {
    fallback
}

/** Screen effects level: 0 off, 1 light, 2 full. Forced to 0 in Car mode (nothing should distract the driver). */
object CrtFx {
    var level by mutableIntStateOf(2)
}

@Composable
fun RetroTheme(content: @Composable () -> Unit) {
    val level = CrtFx.level
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg,
            surface = Panel,
            onBackground = TextMain,
            onSurface = TextMain,
            primary = Lit,
            onPrimary = Bg,
        ),
    ) {
        // terminal font + soft phosphor glow for every text that does not set its own font
        ProvideTextStyle(
            TextStyle(
                fontFamily = FontFamily.Monospace,
                shadow = if (level >= 1) Shadow(Lit.copy(alpha = 0.45f), Offset.Zero, 7f) else null,
            )
        ) {
            // One wrapper whatever the effect level, only its modifier changes: the content keeps its place in the
            // composition, so its state (and the state saved across a rotation) survives switching the level.
            // It used to be movableContentOf, whose saved-state keys change with every new activity (D-126).
            val fx = if (level >= 2 && Build.VERSION.SDK_INT >= 33) crtShaderModifier(level >= 3) else lightCrtModifier(level)
            key("crt-body") {
                Box(Modifier.fillMaxSize().then(fx)) { content() }
            }
        }
    }
}

/** Level 1 (and level 2 on old phones): scan lines and dark corners drawn over the content. */
@Composable
private fun lightCrtModifier(level: Int): Modifier = remember(level) {
    Modifier.drawWithContent {
        drawContent()
        if (level >= 1) {
            val step = 3.dp.toPx()
            val h = 1.dp.toPx()
            var y = 0f
            while (y < size.height) {
                drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(size.width, h))
                y += step
            }
            drawRect(
                Brush.radialGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.38f),
                    center = center,
                    radius = maxOf(size.width, size.height) * 0.75f,
                )
            )
        }
    }
}

/**
 * Levels 2 and 3: the whole screen goes through one AGSL shader: slightly convex glass (edges and corners pulled in by
 * up to ~15 px), vignette, scan lines, a trace of colour fringing, film grain, a faint wobble, and every 15-20 s a
 * short analog "interference" band that rolls down the screen. About 15 frames per second, paused in the background.
 *
 * Level 3 ("hardcore", [hard] = true) is an old monitor: monochrome in two phosphors (the palette's main colour and its accent), coarse grain,
 * heavy scan lines, a slow hum bar, more frequent interference and, now and then, a lost vertical sync: the picture
 * jumps up or down a little and settles back.
 */
@RequiresApi(33)
@Composable
private fun crtShaderModifier(hard: Boolean): Modifier {
    val shader = remember { RuntimeShader(CRT_AGSL) }
    var time by remember { mutableFloatStateOf(0f) }
    var glitch by remember { mutableFloatStateOf(0f) }
    var gpos by remember { mutableFloatStateOf(0f) }
    var roll by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current.density
    val owner = LocalContext.current.findLifecycleOwner()

    LaunchedEffect(hard) {
        val t0 = System.nanoTime()
        fun ms(from: Long, extra: Long) = (from + Random.nextLong(extra)) * 1_000_000L
        fun glitchGap() = if (hard) ms(8_000, 6_000) else ms(15_000, 5_000)
        fun rollGap() = ms(20_000, 25_000)
        var nextGlitch = t0 + glitchGap()
        var glitchStart = -1L
        var nextRoll = t0 + rollGap()
        var rollStart = -1L
        var rollAmp = 0f
        while (true) {
            val visible = owner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true
            // folded away: sleep until the activity is started again (no polling, D-131)
            if (!visible) { owner?.lifecycle?.currentStateFlow?.first { it.isAtLeast(Lifecycle.State.STARTED) }; continue }
            val now = System.nanoTime()
            time = ((now - t0) / 1e9f) % 1000f
            if (glitchStart < 0 && now >= nextGlitch) glitchStart = now
            if (glitchStart >= 0) {
                val p = (now - glitchStart) / 1e9f / 0.9f
                if (p >= 1f) {
                    glitch = 0f; glitchStart = -1; nextGlitch = now + glitchGap()
                } else {
                    glitch = sin(p * Math.PI).toFloat(); gpos = p
                }
            }
            if (hard) {
                if (rollStart < 0 && now >= nextRoll) {
                    rollStart = now
                    rollAmp = (if (Random.nextBoolean()) 1f else -1f) * (15f + Random.nextFloat() * 25f) * density
                }
                if (rollStart >= 0) {
                    val p = (now - rollStart) / 1e9f / 0.7f
                    if (p >= 1f) {
                        roll = 0f; rollStart = -1; nextRoll = now + rollGap()
                    } else {
                        roll = rollAmp * kotlin.math.exp(-5f * p) * kotlin.math.cos(14f * p)
                    }
                }
            } else {
                roll = 0f
            }
            delay(if (glitchStart >= 0 || rollStart >= 0) 33L else 66L)
        }
    }

    return Modifier
            .background(Bg)
            .graphicsLayer {
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("time", time)
                shader.setFloatUniform("glitch", glitch)
                shader.setFloatUniform("gpos", gpos)
                shader.setFloatUniform("density", density)
                shader.setFloatUniform("hard", if (hard) 1f else 0f)
                shader.setFloatUniform("roll", roll)
                // hardcore is monochrome in the colours of the chosen palette (D-127), not always green and amber
                val pal = ThemePalette.current
                shader.setFloatUniform("phos", rgbOf(pal.lit))
                shader.setFloatUniform("accent", rgbOf(pal.sand))
                renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            }
}

private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is LifecycleOwner) return c
        c = c.baseContext
    }
    return null
}

private const val CRT_AGSL = """
uniform shader content;
uniform float2 size;
uniform float time;
uniform float glitch;
uniform float gpos;
uniform float density;
uniform float hard;
uniform float roll;
uniform float3 phos;
uniform float3 accent;

float hash(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

half4 main(float2 fc) {
    float2 uv = fc / size;
    float2 c = uv * 2.0 - 1.0;
    float r2 = dot(c, c);

    // convex glass: sample slightly outside at the edges (about 15 px in the corners), black beyond that
    float2 p = c * (1.0 + 0.03 * r2) / 1.03;
    float2 q = (p * 0.5 + 0.5) * size;

    // faint analog wobble
    q.x += sin(q.y * 0.02 + time * 3.0) * 0.4;

    // interference band rolling down the screen
    float band = 0.0;
    if (glitch > 0.0) {
        band = (1.0 - smoothstep(0.0, 0.07, abs(uv.y - gpos))) * glitch;
        float row = floor(q.y / (3.0 * density));
        q.x += (hash(float2(row, floor(time * 30.0))) - 0.5) * 70.0 * band;
    }

    if (q.x < 0.0 || q.y < 0.0 || q.x >= size.x || q.y >= size.y) {
        return half4(0.0, 0.0, 0.0, 1.0);
    }

    // lost vertical sync (hardcore): the picture rolls up/down and settles, with a dark seam where it wraps
    float seam = 1.0;
    if (hard > 0.5 && abs(roll) > 0.5) {
        q.y = mod(q.y + roll, size.y);
        seam = smoothstep(0.0, 5.0 * density, min(q.y, size.y - q.y)) * 0.65 + 0.35;
    }

    // colour fringing grows towards the edges
    float ca = 1.5 * r2;
    half4 cr = content.eval(q + float2(ca, 0.0));
    half4 cg = content.eval(q);
    half4 cb = content.eval(q - float2(ca, 0.0));
    float3 rgb = float3(cr.r, cg.g, cb.b);

    // hardcore: old phosphor monitor with two phosphors — the palette's main colour and its accent; every pixel
    // takes the one its own hue is closer to (green palette: green and amber, as before)
    float3 tint = float3(1.0);
    if (hard > 0.5) {
        float v = max(rgb.r, max(rgb.g, rgb.b));
        float3 hueN = rgb / max(v, 0.001);
        float3 phosN = phos / max(phos.r, max(phos.g, phos.b));
        float3 accN = accent / max(accent.r, max(accent.g, accent.b));
        float amberish = step(distance(hueN, accN), distance(hueN, phosN));
        tint = mix(phosN, accN, amberish);
        rgb = tint * v;
        rgb *= seam;
    }

    // scan lines (screen fixed)
    float s = 0.5 + 0.5 * cos(fc.y / (3.0 * density) * 6.28318);
    rgb *= hard > 0.5 ? (0.80 + 0.20 * s) : (0.88 + 0.12 * s);

    // film grain: fine normally, coarse blocks in hardcore
    float cell = hard > 0.5 ? 1.5 * density : 1.0;
    float n = hash(floor(fc / cell) + float2(floor(time * 24.0) * 7.31, 0.0));
    rgb += (n - 0.5) * (hard > 0.5 ? 0.10 : 0.045) * tint;

    // slow hum bar rolling down the screen (hardcore)
    if (hard > 0.5) {
        float hum = 0.5 + 0.5 * sin((uv.y - time * 0.08) * 6.28318);
        rgb *= 0.92 + 0.08 * hum;
    }

    // interference: bright noise inside the band
    rgb += band * hash(fc * 0.5 + float2(time * 50.0, 0.0)) * 0.55;
    rgb *= 1.0 + band * 0.25;

    // slow flicker, vignette and soft glass edge
    rgb *= 1.0 + 0.012 * sin(time * 55.0);
    rgb *= 1.0 - 0.38 * smoothstep(0.45, 1.5, r2);
    float edge = min(min(q.x, q.y), min(size.x - q.x, size.y - q.y));
    rgb *= smoothstep(0.0, 6.0, edge);

    return half4(half3(clamp(rgb, 0.0, 1.0)), 1.0);
}
"""

/** an ARGB colour as the three 0..1 floats a shader uniform takes */
private fun rgbOf(argb: Long): FloatArray =
    floatArrayOf(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f)
