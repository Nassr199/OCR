package com.abdulrahman.hardsubocr.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================ liquid glass (3.0.39)
//
// The liquid glass of the whole app is a port of Bilal Abdullah Gürşen's liquid-glass kit
// (github.com/bilalgursen/liquid-glass, liquidglass.onemorethink.dev, MIT License): its WebGL2 shader
// (engine.ts and controls/glass/runtime.ts) rewritten in AGSL and run by Android's GPU renderer as a
// RenderEffect (Android 13+), with the kit's own numbers — its design units (a glass 120 units tall),
// its height field and normal, its refraction, magnification and colour split, its frost, its top
// reflection, inner shading, rim light and fresnel, the rim that mirrors what lies around the glass,
// the light of a press (GLOW, LIGHT), its caustic and its drop shadow — and its springs (SPRINGS).
//
// What differs is only what Android has no other way to do: WebGL reads the page's picture at a mip
// level for a soft reading; here the glass records the page twice more, blurred (a soft copy at half
// size for the bend's rim, a wide one at a quarter for what the rim mirrors), and mixes those.
// Where the shader cannot run (Android 8–12, a picture drawn in software) the glass is drawn with its
// colours, its rim and its shadow on the canvas (drawGlassFallback).

/** The kit's shader in AGSL. Every length is in the kit's design units unless it says px. */
internal const val KIT_GLASS_SKSL = """
uniform shader content;
uniform float2 uSize;
uniform float  uStrip;
uniform float  uWide;
uniform float  uStripB;
uniform float  uWideB;
uniform float2 uWideOrigin;
uniform float2 uWideSize;
uniform float  uUnit;
uniform float  uDevicePx;
uniform float2 uCenter;
uniform float2 uHalf;
uniform float  uRadius;
uniform float  uBand;
uniform float  uFieldRadius;
uniform float  uBevel;
uniform float  uRefract;
uniform float  uMag;
uniform float  uDisp;
uniform float  uSoftC;
uniform float  uSoftE;
uniform float  uTextured;
uniform float  uFrost;
uniform float  uFrostBlur;
uniform float3 uFrostCenter;
uniform float3 uFrostEdge;
uniform float3 uSurface;
uniform float  uEdgeClear;
uniform float  uTopRefl;
uniform float  uTopBase;
uniform float  uInner;
uniform float  uRim;
uniform float  uFresnel;
uniform float  uCaustic;
uniform float  uKitRim;
uniform float4 uMirror;
uniform float  uReach;
uniform float  uBounceTint;
uniform float4 uLight;
uniform float4 uGlow;
uniform float  uShadow;
uniform float  uShSoft;
uniform float  uShOff;
uniform float  uAlpha;

float3 sharpAt(float2 px) {
    half4 c = content.eval(clamp(px, float2(0.5), uSize - float2(0.5)));
    return float3(c.rgb) + (1.0 - float(c.a)) * uSurface;
}
float3 softAt(float2 px) {
    if (uStrip <= 0.0) { return sharpAt(px); }
    float2 lim = uSize * uWide;
    float2 q = clamp(px * uWide, float2(0.5), lim - float2(0.5));
    half4 c = content.eval(float2(q.x, uStrip + q.y));
    return float3(c.rgb) + (1.0 - float(c.a)) * uSurface;
}
float3 around(float2 d) {
    if (uStripB <= 0.0) { return uSurface; }
    float2 lim = uWideSize * uWideB;
    float2 q = clamp((d * uUnit - uWideOrigin) * uWideB, float2(0.5), lim - float2(0.5));
    half4 c = content.eval(float2(q.x, uStripB + q.y));
    return float3(c.rgb) + (1.0 - float(c.a)) * uSurface;
}
float3 backAt(float2 d, float soft) {
    float2 px = d * uUnit;
    if (soft <= 0.004) { return sharpAt(px); }
    if (soft >= 0.996) { return softAt(px); }
    return mix(sharpAt(px), softAt(px), soft);
}
float roundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}
float shape(float2 p) { return roundRect(p, uHalf, uRadius); }
float field(float2 p) { return roundRect(p, uHalf, uFieldRadius); }
float dim1(float k) { return pow(clamp(k, 0.0, 1.0), 1.0 / 2.2); }
float3 dim3(float3 k) { return pow(clamp(k, float3(0.0), float3(1.0)), float3(1.0 / 2.2)); }
float height(float2 p) {
    float t = pow(clamp(-shape(p) / uBevel, 0.0, 1.0), 1.0 / 1.4);
    return sqrt(1.0 - (1.0 - t) * (1.0 - t));
}
float max3(float3 v) { return max(max(v.r, v.g), v.b); }

half4 main(float2 coord) {
    if (coord.y >= uSize.y) { return half4(0.0); }
    float2 local = coord / uUnit - uCenter;
    float dist = shape(local);
    float ny = local.y / uHalf.y;
    float nx = local.x / uHalf.x;

    // Drop shadow: tight + ambient, kept near the glass, faded before the layer's edge.
    float vFade = smoothstep(-0.1, 0.9, ny) * 0.92 + 0.08;
    float outside = smoothstep(-4.0, 14.0, dist);
    float nearS = 1.0 - smoothstep(-6.0, uShSoft, shape(local - float2(0.0, uShOff)));
    float farS = 1.0 - smoothstep(-10.0, uShSoft * 1.5, shape(local - float2(0.0, uShOff * 1.6)));
    float border = min(min(coord.x, coord.y), min(uSize.x - coord.x, uSize.y - coord.y));
    float sh = clamp((nearS + farS) * uShadow * vFade * outside, 0.0, 0.85) * smoothstep(0.0, 14.0, border);
    float4 outsideCol = float4(0.0, 0.0, 0.0, 1.0 - dim1(1.0 - sh));

    float aa = uDevicePx;
    float mask = 1.0 - smoothstep(-aa, aa, dist);
    if (mask <= 0.0) { return half4(outsideCol * uAlpha); }

    // Surface normal from the bevel height field.
    float e = 1.25;
    float h = height(local);
    float2 grad = float2(height(local + float2(e, 0.0)) - h, height(local + float2(0.0, e)) - h) / e;
    float3 normal = normalize(float3(-grad * 42.0, 1.0));
    float depth = clamp(1.0 - h, 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.0, uBevel * 0.35, -dist);
    float2 dir = normalize(float2(shape(local + float2(e, 0.0)) - dist, shape(local + float2(0.0, e)) - dist) + float2(1e-6));

    float3 glass;
    if (uTextured > 0.5) {
        // Refraction: magnify the middle, bend inwards at the rim, split colours slightly.
        float bendEdge = edge;
        float2 bendDir = dir;
        if (uBand > 0.0) {
            float fd = field(local);
            bendDir = normalize(float2(field(local + float2(e, 0.0)) - fd, field(local + float2(0.0, e)) - fd) + float2(1e-6));
            bendEdge = 1.0 - smoothstep(0.0, uBand, -fd);
        }
        float2 magnified = local / (uMag * h + 1.0);
        float2 bend = -bendDir * uRefract * pow(bendEdge, 1.6);
        float split = uDisp * 0.35;
        float soft = mix(uSoftC, uSoftE, pow(bendEdge, 1.3));
        float2 at = uCenter + magnified;
        if (uFrostBlur > 0.5) {
            glass = softAt((at + bend) * uUnit);
        } else {
            glass = float3(
                backAt(at + bend * (1.0 + split), soft).r,
                backAt(at + bend, soft).g,
                backAt(at + bend * (1.0 - split), soft).b);
        }
    } else {
        // Tinted glass: its own colour in the middle, thinning towards the rim.
        glass = mix(uSurface, uFrostCenter, 1.0 - edge * uEdgeClear);
    }

    // Top reflection.
    float top = (1.0 - smoothstep(-0.05, 0.75, ny)) * (1.0 - nx * 0.12) * uTopRefl * 0.6 + uTopBase;
    glass *= dim3(float3(1.0) - float3(1.0, 1.0, 0.72) * top);
    // Frost: a still lens is its flat highlight colour.
    if (uTextured > 0.5) { glass = mix(glass, mix(uFrostCenter, uFrostEdge, pow(depth, 1.6)), uFrost); }

    // Inner shading: just inside the rim, a wide band on the left, a deep ring.
    float up = clamp(-dir.y, 0.0, 1.0);
    float right = clamp(dir.x, 0.0, 1.0);
    float left = clamp(-dir.x, 0.0, 1.0);
    float down = clamp(dir.y, 0.0, 1.0);
    float innerBand = smoothstep(uBevel * -0.19, uBevel * -0.024, dist);
    glass *= dim1(1.0 - innerBand * (up + left * 0.6 + right * 0.3 + down * 0.15) * uInner * 2.2);
    float deepBand = smoothstep(uBevel * -0.73, uBevel * -0.13, dist);
    glass *= dim1(1.0 - deepBand * left * uInner * 2.0);
    float hx = (dist + uBevel * 0.45) / (uBevel * 0.26);
    float ring = exp(-hx * hx);
    glass *= dim1(1.0 - ring * (right * 0.9 + up * 0.5 + left * 0.4 + down * 0.3) * uInner * 1.5);

    // Rim light + fresnel (studio lighting: a finger leaves no cursor to lean towards).
    float fresnel = pow(clamp(1.0 - normal.z, 0.0, 1.0), 6.0);
    float rimW = max(uDevicePx * 1.1, 1.0);
    float rimLine = 1.0 - smoothstep(0.0, rimW * 1.6, abs(dist + rimW * 1.8));
    float fall = exp(-(local.y / 30.0) * (local.y / 30.0));
    float rimDir = right * right * fall * 0.9 + down * down * 0.2 + left * left * 0.55;
    float3 rimCol;
    float mirror = 0.0;
    float3 hue = float3(0.0);
    float3 under = uSurface;
    if (uKitRim > 0.5) {
        // The controls' rim: cool and warm where it turns down, blue on the far side.
        rimCol = mix(float3(1.0), mix(float3(0.82, 0.9, 1.08), float3(1.2, 0.95, 0.78), 1.0 - smoothstep(-0.5, 0.1, nx)), down * 0.6);
        rimCol = mix(rimCol, float3(0.12, 0.6, 1.2), left * 0.85);
    } else {
        // The engine's rim: white where the light lands; the far side and the bottom take the colour
        // of what lies around the glass, which the rim also mirrors.
        float into = clamp(-dist / max(uMirror.z, 1e-3), 0.0, 1.0);
        float look = uReach * (1.0 - into);
        float2 rimAt = uCenter + local - dir * dist;
        float inside = min(uHalf.x, uHalf.y);
        float3 seen = float3(0.0);
        float3 below = float3(0.0);
        for (int i = 0; i < 3; i++) {
            float wgt = i == 0 ? 0.25 : (i == 1 ? 0.35 : 0.4);
            float ahead = look * (0.4 + 0.3 * float(i));
            seen += around(rimAt + dir * ahead) * wgt;
            below += around(rimAt - dir * min(ahead, inside)) * wgt;
        }
        float3 lies = abs(below - uSurface);
        under = mix(uSurface, below, smoothstep(0.08, 0.24, max3(lies)));
        float seenMax = max3(seen);
        float3 bounce = mix(float3(1.0), seen / max(seenMax, 1e-3), smoothstep(0.08, 0.5, seenMax) * uBounceTint);
        rimCol = mix(float3(1.0), bounce, down * 0.6);
        rimCol = mix(rimCol, bounce * 0.6, left * 0.85);
        if (uMirror.x + uMirror.y > 0.0) {
            float3 differs = (seen - under) * 1.8;
            float much = max(max(abs(differs.r), abs(differs.g)), abs(differs.b));
            hue = differs / max(much, 1e-4);
            much = min(much, 1.0);
            float band = (1.0 - into) * uMirror.y * smoothstep(0.0, rimW * 1.8, -dist);
            mirror = min(max(rimLine * uMirror.x, band), 1.0) * much;
        }
    }
    glass += rimCol * (rimLine * rimDir * uRim + fresnel * right * uFresnel * step(0.001, uRim));
    if (mirror > 0.0) {
        glass *= float3(1.0) - max(-hue, float3(0.0)) * mirror * uMirror.w;
        glass += max(clamp(under + hue, 0.0, 1.0) - glass, float3(0.0)) * mirror;
    }

    // Glow: light let in at one point, fading smoothly with distance.
    if (uGlow.w > 0.0) {
        float glassL = max(dot(glass, float3(0.2126, 0.7152, 0.0722)), 1e-4);
        float2 gd = (local - uGlow.xy) / max(uGlow.z, 1.0);
        float glowHere = uGlow.w * exp(-dot(gd, gd));
        glass *= pow(glassL, 1.0 / (1.0 + glowHere)) / glassL;
    }
    // Pointer light: white laid over the glass, strongest where the press landed.
    if (uLight.w > 0.0) {
        float white = uLight.w * max(1.0 - length(local - uLight.xy) / max(uLight.z, 1e-3), 0.0);
        glass = mix(glass, float3(1.0), min(white, 1.0));
    }
    // Caustic: warm light gathering inside the bottom edge.
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * uCaustic;

    float4 col = mix(outsideCol, float4(clamp(glass, 0.0, 1.0), 1.0), mask);
    return half4(col * uAlpha);
}
"""

/**
 * The source the app compiles. The JVM tests run Robolectric's older Skia, which only knows
 * `sample(content, p)`: with the system property `hsocr.legacySksl` (set by the test task only) the
 * same shader is compiled in that form, so the tests compile the real material.
 */
internal val KIT_GLASS_SOURCE: String
    get() = if (System.getProperty("hsocr.legacySksl") == "1") KIT_GLASS_SKSL.replace("content.eval(", "sample(content, ")
    else KIT_GLASS_SKSL

/** Counts for the device test: frames the glass's springs asked for, and glass drawn (what keeps the screen busy). */
internal object GlassDebug {
    @Volatile var springFrames = 0
    @Volatile var glassDraws = 0
    @Volatile var effectsMade = 0
}

/** The kit's design height: every glass is drawn as if it were 120 units tall (engine.ts DESIGN_HEIGHT). */
const val DESIGN_HEIGHT = 120f

/** The kit's spring (physics.ts stepSpring): [omega] its speed, [zeta] its damping (1 = critical). */
class KitSpring(var x: Float = 0f, var v: Float = 0f) {
    /** One step of [dt] seconds towards [target]; false once it has settled there. */
    fun step(target: Float, omega: Float, zeta: Float, dt: Float): Boolean {
        val d = x - target
        if (zeta > 0.9995f) {
            val b = v + omega * d
            val e = exp(-omega * dt)
            x = target + (d + b * dt) * e
            v = (v - omega * b * dt) * e
        } else {
            val wd = omega * sqrt(1f - zeta * zeta)
            val b = (v + zeta * omega * d) / wd
            val e = exp(-zeta * omega * dt)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            val nx = (d * c + b * s) * e
            x = target + nx
            v = e * wd * (b * c - d * s) - zeta * omega * nx
        }
        val settled = kotlin.math.abs(x - target) < 5e-4f * max(1f, kotlin.math.abs(target)) && kotlin.math.abs(v) < 0.005f
        if (settled) {
            x = target
            v = 0f
        }
        return !settled
    }

    fun snap(to: Float) {
        x = to
        v = 0f
    }
}

/** The kit's springs (engine.ts SPRINGS, physics.ts): speed and damping. */
object Springs {
    val Press = 16f to 0.6f
    val Slide = 14f to 0.75f
    val Drag = 40f to 0.999f
    val HoverX = 17f to 0.42f
    val HoverY = 12f to 0.34f
}

/** The light of a press (engine.ts GLOW; GLOW_SMALL for a button no wider than about twice its height). */
private data class GlowTune(val amount: Float, val reach: Float, val spread: Float, val hold: Float, val rise: Float, val fade: Float, val spreadSpeed: Float)

private val GLOW = GlowTune(3.55f, 1.65f, 3f, 0.2f, 60f, 5.5f, 5f)
private val GLOW_SMALL = GlowTune(3.55f, 0.7f, 0.7f, 0.2f, 24f, 5.5f, 5f)
private const val GLOW_STACK = 3f

/** The white light under a press (engine.ts LIGHT). */
private object Light {
    const val STRENGTH = 0.3f
    const val STRENGTH_DARK = 0.16f
    const val SIZE = 0.9f
    const val SIZE_MIN = 36f
    const val SIZE_MAX = 180f
    const val RISE = 0.24f
    const val RISE_BOUNCE = 0.2f
    const val FADE = 0.42f
}

/**
 * The life of one glass under a finger, as the kit's engine keeps it: how pressed it is (the press
 * spring), the light let in where it was pressed (GLOW: it rises fast, holds a moment, fades, and
 * spreads as it goes) and the white light under the finger (LIGHT). Read only while drawing, so a
 * change redraws the glass and nothing else.
 */
@Stable
class GlassTouch {
    private val pressS = KitSpring()
    private val glowS = KitSpring()
    private val spreadS = KitSpring()
    private val lightS = KitSpring()
    private var hold = 0f
    private var level = 0f

    /** How pressed: 0 to 1 (a spring: it goes a little past both ends). */
    var press by mutableFloatStateOf(0f)
        private set
    var glow by mutableFloatStateOf(0f)
        private set
    var spread by mutableFloatStateOf(0f)
        private set
    var light by mutableFloatStateOf(0f)
        private set

    /** Where it was pressed, px from the glass's centre. */
    var at by mutableStateOf(Offset.Zero)
        private set
    var held by mutableStateOf(false)
        private set

    /** Each change wakes the clock that moves the springs. */
    internal var wakes by mutableIntStateOf(0)
        private set

    /** Pressed at [point] (px from the glass's centre); [pressIt]: the press spring too (a button), or the light alone. */
    fun down(point: Offset, pressIt: Boolean = true) {
        at = point
        held = true
        if (glowS.x < 0.08f) spreadS.snap(0f)
        level = min(max(glowS.x, 0f) + 1f, GLOW_STACK)
        hold = GLOW.hold
        pressing = pressIt
        wakes++
    }

    fun moveTo(point: Offset) {
        at = point
    }

    fun up() {
        held = false
        wakes++
    }

    private var pressing = true

    /** A press that lands with no finger (a tap, a key): the light flashes and fades. */
    fun flash(point: Offset = Offset.Zero) {
        down(point, pressIt = false)
        held = false
    }

    /** Advances everything by [dt] s; false once all of it rests. */
    internal fun step(dt: Float, small: Boolean): Boolean {
        val t = if (small) GLOW_SMALL else GLOW
        val lit = held || hold > 0f
        val holding = hold > 0f
        hold = max(0f, hold - dt)
        val a = pressS.step(if (held && pressing) 1f else 0f, Springs.Press.first, Springs.Press.second, dt)
        val b = glowS.step(if (lit) level else 0f, if (lit) t.rise else t.fade, 1f, dt)
        val c = spreadS.step(if (lit || glowS.x > 0.004f) 1f else 0f, t.spreadSpeed, 1f, dt)
        val d = if (held) lightS.step(1f, (2f * PI.toFloat()) / Light.RISE, min(1f, max(0.05f, 1f - Light.RISE_BOUNCE)), dt)
        else lightS.step(0f, (2f * PI.toFloat()) / Light.FADE, 1f, dt)
        press = pressS.x
        glow = max(0f, glowS.x)
        spread = spreadS.x.coerceIn(0f, 1f)
        light = lightS.x.coerceIn(0f, 1f)
        return holding || a || b || (c && glowS.x > 0.004f) || d
    }

    /** The glow's shape for the shader: centre and radius in design units of [unitPx], and its amount. */
    internal fun glowOf(unitPx: Float, heightPx: Float, small: Boolean): FloatArray? {
        if (glow <= 0.004f || !com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) return null
        val t = if (small) GLOW_SMALL else GLOW
        val r = heightPx * (t.reach + t.spread * spread)
        return floatArrayOf(at.x / unitPx, at.y / unitPx, r / unitPx, glow * t.amount)
    }

    /** The light under the finger for the shader: centre and radius in design units, and how white. */
    internal fun lightOf(unitPx: Float, halfW: Float, halfH: Float, density: Float, dark: Boolean): FloatArray? {
        if (light <= 0.004f || !com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) return null
        val span = (Light.SIZE * 2f * max(halfW, halfH) / density).coerceIn(Light.SIZE_MIN, Light.SIZE_MAX) * density
        val strength = if (dark) Light.STRENGTH_DARK else Light.STRENGTH
        return floatArrayOf(at.x / unitPx, at.y / unitPx, span / unitPx, light * strength)
    }
}

/** Runs [touch]'s springs while anything of it moves. [small]: a button about as wide as tall. */
@Composable
fun GlassTouchClock(touch: GlassTouch, small: Boolean) {
    androidx.compose.runtime.LaunchedEffect(touch, touch.wakes) {
        var last = -1L
        var moving = true
        while (moving) {
            withFrameNanos { now ->
                // the springs are solved exactly: a slow frame moves them as far as its time, never further
                val dt = if (last < 0) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
                GlassDebug.springFrames++
                moving = touch.step(dt, small)
            }
        }
    }
}

/**
 * How a piece of glass looks, in the kit's terms and design units. [textured]: clear glass that bends
 * what lies under it; tinted glass ([textured] false) is its own colour, [frostCenter].
 */
@Immutable
data class GlassOptics(
    val textured: Boolean,
    val bevel: Float,
    val refract: Float = 0f,
    val magnify: Float = 0f,
    val dispersion: Float = 0f,
    /** The soft reading of the page in the middle and at the rim (the kit's mip levels). */
    val blurCenter: Float = 0.35f,
    val blurEdge: Float = 2.2f,
    /** How much the frost colour covers (0 clear to 1 a flat highlight). */
    val frost: Float = 0f,
    /** Frosted glass: the page under it blurred this much (design units; 0: none). */
    val frostBlur: Float = 0f,
    val frostCenter: Color = Color.White,
    val frostEdge: Color = frostCenter,
    val edgeClear: Float = 0.2f,
    val rim: Float = 0.55f,
    val caustic: Float = 0.08f,
    val inner: Float = 0.1f,
    val topRefl: Float = 0.3f,
    val topBase: Float = 0.02f,
    val fresnel: Float = 0.02f,
    /** The controls' coloured rim (runtime.ts) instead of the engine's white one that mirrors the page. */
    val kitRim: Boolean = false,
    /** How much the rim mirrors what lies around the glass (MIRROR; 0: none). */
    val mirror: Float = 0f,
    val shadow: Float = 0f,
    val shadowSoftness: Float = 34f,
    val shadowOffset: Float = 22f,
    /** Corner radius in design units; null: a pill. */
    val radius: Float? = null
)

/** Whether the real material runs here: Android 13+ and the shader compiled on this device. */
internal object GlassShader {
    /** Why the shader is not in use on this device (null when it is, or on Android 12 and older). */
    @Volatile
    var failure: Throwable? = null
        private set

    val available: Boolean by lazy {
        Build.VERSION.SDK_INT >= 33 && runCatching { probe() }.onFailure { failure = it }.isSuccess
    }

    @RequiresApi(33)
    private fun probe() {
        val s = RuntimeShader(KIT_GLASS_SOURCE)
        s.setFloatUniform("uUnit", 1f)
        android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content")
    }
}

/**
 * What one glass keeps between frames: its shader, the layers it samples, and the effect last made
 * with the values it was made with — a new effect only when a value changes (a still glass hands its
 * layer the same effect, so nothing of it is redone).
 */
@Stable
class GlassParts internal constructor(internal val shader: Any?, val sampler: GraphicsLayer, val soft: GraphicsLayer, val wide: GraphicsLayer) {
    internal val values = HashMap<String, FloatArray>()
    internal var changed = true
    internal var effect: androidx.compose.ui.graphics.RenderEffect? = null

    /** Sets [name] on the shader when its value differs from the last. */
    internal fun set(name: String, vararg v: Float) {
        val old = values[name]
        if (old != null && old.contentEquals(v)) return
        values[name] = v.copyOf()
        changed = true
        (shader as RuntimeShader).setFloatUniform(name, v)
    }
}

@Composable
fun rememberGlassParts(): GlassParts {
    val sampler = rememberGraphicsLayer()
    val soft = rememberGraphicsLayer()
    val wide = rememberGraphicsLayer()
    return remember(sampler, soft, wide) {
        val shader = if (Build.VERSION.SDK_INT >= 33 && GlassShader.available) RuntimeShader(KIT_GLASS_SOURCE) else null
        GlassParts(shader, sampler, soft, wide)
    }
}

/**
 * What glass shows through: content recorded once per frame ([backdropSource]) and where it sits on
 * the screen. Several sources draw in the order they were made (the page, then a control over it).
 */
@Stable
class Backdrop(internal val under: Backdrop? = null) {
    internal var layer: GraphicsLayer? by mutableStateOf(null)
    internal var origin by mutableStateOf(Offset.Zero)

    /** Draws what this backdrop holds, in the coordinates of an element whose top-left is at [at] (root coordinates). */
    fun drawAt(scope: DrawScope, at: Offset) {
        under?.drawAt(scope, at)
        val l = layer ?: return
        val o = origin - at
        scope.translate(o.x, o.y) { drawLayer(l) }
    }

}

@Composable
fun rememberBackdrop(): Backdrop = remember { Backdrop() }

/** Records the content it wraps, for the glass drawn over it. */
@Composable
fun Modifier.backdropSource(backdrop: Backdrop): Modifier {
    val layer = rememberGraphicsLayer()
    SideEffect { backdrop.layer = layer }
    return this
        .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            // a software canvas (a View drawn into a Bitmap) cannot hold a recorded layer: plain drawing there
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawContent()
                return@drawWithContent
            }
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** The tint of clear glass: white over a light page, black over a dark one (glass-layer.tsx). */
fun clearTint(page: Color): Color = if (page.luminance() > 0.5f) Color.White else Color.Black

/**
 * Draws one piece of the kit's glass in this scope. [center] and [half] are px in this scope (the
 * glass as it is drawn now: grown, pressed, stretched); [unit] is px per design unit (the glass's
 * resting height / 120). [under] draws what lies beneath, in this scope's coordinates; [surface] is
 * the page's colour where nothing is drawn. [touch]: its press light, if it has one. Returns where its
 * layer was drawn (null where the glass is drawn plain).
 *
 * [room]: where the glass can be while it moves, swells or folds, and [roomOptics] its look at its
 * largest (its shadow): the layer keeps that size, so a glass that changes size changes only what its
 * shader is told — no frame makes the layer and its effect anew (the kit keeps its canvases to steps of
 * 24 px for the same reason; a layer without a room keeps to such steps too).
 */
fun DrawScope.drawKitGlass(
    parts: GlassParts,
    center: Offset,
    half: Size,
    unit: Float,
    optics: GlassOptics,
    surface: Color,
    dark: Boolean,
    alpha: Float = 1f,
    touch: GlassTouch? = null,
    small: Boolean = false,
    room: androidx.compose.ui.geometry.Rect? = null,
    roomOptics: GlassOptics? = null,
    under: (DrawScope.() -> Unit)? = null
): Offset? {
    if (half.width < 1f || half.height < 1f || alpha <= 0.002f || unit <= 0f) return null
    GlassDebug.glassDraws++
    val hx = half.width / unit
    val hy = half.height / unit
    val radius = min(optics.radius ?: 999f, min(hx, hy) - 0.5f / unit).coerceAtLeast(0f)
    val pill = optics.radius == null
    // Shading bands deeper than a square corner would meet in diagonal seams: the bevel stays within it.
    val bevel = max(if (pill) optics.bevel else min(optics.bevel, radius * 1.2f), 2f)
    val band = if (pill) 0f else bevel * 0.35f
    val fieldRadius = min(max(radius, band), max(0f, min(hx, hy) - 0.5f / unit))
    val shader = parts.shader
    val hardware = drawContext.canvas.nativeCanvas.isHardwareAccelerated
    if (shader == null || !hardware || Build.VERSION.SDK_INT < 33) {
        drawGlassFallback(center, half, radius * unit, optics, surface, dark, alpha, touch, unit)
        return null
    }
    // The room the glass keeps around itself for its shadow: below it and at its sides (above it the
    // shadow is all but faded). What its rim mirrors lies further out: the wide copy reaches that far.
    val box = room ?: androidx.compose.ui.geometry.Rect(center.x - half.width, center.y - half.height, center.x + half.width, center.y + half.height)
    val big = roomOptics ?: optics
    val reachCss = (box.height / density * 0.55f).coerceIn(24f, 96f)
    val reach = if (optics.textured && !optics.kitRim) reachCss * density / unit else 0f
    val shadowSide = if (big.shadow > 0f || optics.shadow > 0f) big.shadowSoftness * 1.5f else 0f
    val shadowTop = if (big.shadow > 0f || optics.shadow > 0f) max(big.shadowSoftness - big.shadowOffset, 0f) else 0f
    val padX = ceil(max(shadowSide, 6f) * unit + 2f)
    val padTop = ceil(max(shadowTop, 6f) * unit + 2f)
    val padBottom = ceil(max(if (big.shadow > 0f || optics.shadow > 0f) big.shadowOffset * 1.6f + big.shadowSoftness * 1.5f else 0f, 6f) * unit + 2f)
    // to steps of 24 px, as the kit keeps its canvases: a glass a little larger is the same layer
    val step = 24
    val w = ((ceil(box.width + padX * 2f).toInt() + step - 1) / step) * step
    val h = ((ceil(box.height + padTop + padBottom).toInt() + step - 1) / step) * step
    val textured = optics.textured
    val softW = 0.5f
    val wideW = 0.25f
    val softRow = if (textured) h + 1 else 0
    val softH = if (textured) ceil(h * softW).toInt() + 2 else 0
    val mirrors = textured && !optics.kitRim
    // the wide copy: the glass and what lies round it as far as its rim looks, from (-ext, -ext)
    val ext = if (mirrors) ceil(reach * unit + 2f) else 0f
    val wideFullW = w + 2f * ext
    val wideFullH = h + 2f * ext
    val wideRow = if (mirrors) softRow + softH + 1 else 0
    val wideH = if (mirrors) ceil(wideFullH * wideW).toInt() + 2 else 0
    val total = h + softH + wideH + 3
    val layerW = max(w, if (mirrors) ceil(wideFullW * wideW).toInt() + 1 else 0)
    // the layer's corner: the room's, less the shadow's room (the spare of the steps falls at its far sides)
    val left = box.left - padX
    val topY = box.top - padTop
    val plain = Density(density, fontScale)
    // The kit's soft readings: a mip level k is about 2^k px wide; blurShift brings the levels to this
    // glass's scale (one design unit is unit px; the kit's reference is 2.27 px).
    val blurShift = (ln(max(unit / 2.27f, 1e-3f)) / ln(2f))
    val lodC = max(optics.blurCenter + blurShift, 0f)
    val lodE = max(optics.blurEdge + blurShift, 0f)
    val frosted = optics.frostBlur > 0f
    val softSigma = if (frosted) optics.frostBlur * unit else max(0.45f * pow2(lodE), 0.6f)
    val softC = if (frosted || lodE <= 0.01f) 1f else (lodC / lodE).coerceIn(0f, 1f)
    val softE = if (lodE <= 0.01f) 0f else 1f
    val wideSigma = max(reach * unit * 0.5f, 6f)
    val draw: DrawScope.() -> Unit = {
        drawRect(surface)
        if (under != null) translate(-left, -topY) { under() }
    }
    if (textured) {
        parts.soft.renderEffect = BlurEffect(softSigma * softW, softSigma * softW, TileMode.Clamp)
        parts.soft.record(plain, layoutDirection, IntSize(ceil(w * softW).toInt() + 1, softH)) {
            scale(softW, softW, pivot = Offset.Zero) { draw() }
        }
        if (wideRow > 0) {
            parts.wide.renderEffect = BlurEffect(wideSigma * wideW, wideSigma * wideW, TileMode.Clamp)
            parts.wide.record(plain, layoutDirection, IntSize(ceil(wideFullW * wideW).toInt() + 1, wideH)) {
                scale(wideW, wideW, pivot = Offset.Zero) { translate(ext, ext) { draw() } }
            }
        }
    }
    val s = parts
    s.set("uSize", w.toFloat(), h.toFloat())
    s.set("uStrip", softRow.toFloat())
    s.set("uWide", softW)
    s.set("uStripB", wideRow.toFloat())
    s.set("uWideB", wideW)
    s.set("uWideOrigin", -ext, -ext)
    s.set("uWideSize", wideFullW, wideFullH)
    s.set("uUnit", unit)
    s.set("uDevicePx", 1f / unit)
    s.set("uCenter", (center.x - left) / unit, (center.y - topY) / unit)
    s.set("uHalf", hx, hy)
    s.set("uRadius", radius)
    s.set("uBand", band)
    s.set("uFieldRadius", fieldRadius)
    s.set("uBevel", bevel)
    s.set("uRefract", optics.refract)
    s.set("uMag", optics.magnify)
    s.set("uDisp", optics.dispersion)
    s.set("uSoftC", softC)
    s.set("uSoftE", softE)
    s.set("uTextured", if (textured) 1f else 0f)
    s.set("uFrost", optics.frost.coerceIn(0f, 1f))
    s.set("uFrostBlur", if (frosted) 1f else 0f)
    s.set("uFrostCenter", optics.frostCenter.red, optics.frostCenter.green, optics.frostCenter.blue)
    s.set("uFrostEdge", optics.frostEdge.red, optics.frostEdge.green, optics.frostEdge.blue)
    s.set("uSurface", surface.red, surface.green, surface.blue)
    s.set("uEdgeClear", optics.edgeClear)
    s.set("uTopRefl", optics.topRefl)
    s.set("uTopBase", optics.topBase)
    s.set("uInner", optics.inner)
    s.set("uRim", optics.rim)
    s.set("uFresnel", optics.fresnel)
    s.set("uCaustic", optics.caustic)
    s.set("uKitRim", if (optics.kitRim) 1f else 0f)
    val deep = max(0.58f * max(1f, min(min(half.width, half.height), reachCss * density)), 1f) / unit
    val mirror = if (textured && !optics.kitRim) optics.mirror.coerceIn(0f, 1f) else 0f
    s.set("uMirror", 1f * mirror, 0.7f * mirror, deep, 0.65f)
    s.set("uReach", reach)
    s.set("uBounceTint", if (textured) 1f else 0f)
    val light = touch?.lightOf(unit, half.width, half.height, density, dark)
    if (light != null) s.set("uLight", light[0], light[1], light[2], light[3]) else s.set("uLight", 0f, 0f, 1f, 0f)
    val glow = touch?.glowOf(unit, half.height * 2f, small)
    if (glow != null) s.set("uGlow", glow[0], glow[1], glow[2], glow[3]) else s.set("uGlow", 0f, 0f, 1f, 0f)
    s.set("uShadow", optics.shadow)
    s.set("uShSoft", optics.shadowSoftness)
    s.set("uShOff", optics.shadowOffset)
    s.set("uAlpha", alpha.coerceIn(0f, 1f))
    if (parts.changed || parts.effect == null) {
        parts.effect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader as RuntimeShader, "content").asComposeRenderEffect()
        parts.changed = false
        GlassDebug.effectsMade++
    }
    parts.sampler.renderEffect = parts.effect
    parts.sampler.record(plain, layoutDirection, IntSize(layerW, total)) {
        if (textured) {
            clipRect(0f, 0f, w.toFloat(), h.toFloat()) { draw() }
            translate(0f, softRow.toFloat()) { drawLayer(parts.soft) }
            if (wideRow > 0) translate(0f, wideRow.toFloat()) { drawLayer(parts.wide) }
        } else {
            // tinted glass reads nothing under it, but its picture must hold something: an empty one is
            // skipped by the renderer, effect and all (3.0.39's first build drew no main button)
            drawRect(surface)
        }
    }
    translate(left, topY) { drawLayer(parts.sampler) }
    return Offset(left, topY)
}

private fun pow2(x: Float): Float = Math.pow(2.0, x.toDouble()).toFloat()

/**
 * The glass where the shader cannot run (Android 8–12, a picture drawn in software): the kit's
 * colours laid flat — the frost or the tint, lighter at the top as its reflection, its rim lit on the
 * light's side — with its drop shadow.
 */
internal fun DrawScope.drawGlassFallback(
    center: Offset,
    half: Size,
    radiusPx: Float,
    optics: GlassOptics,
    surface: Color,
    dark: Boolean,
    alpha: Float,
    touch: GlassTouch?,
    unit: Float
) {
    val tl = Offset(center.x - half.width, center.y - half.height)
    val size = Size(half.width * 2f, half.height * 2f)
    val r = CornerRadius(min(radiusPx, min(half.width, half.height)))
    if (optics.shadow > 0f) {
        val soft = optics.shadowSoftness * unit
        val off = optics.shadowOffset * unit
        for (k in 1..4) {
            val grow = soft * 0.18f * k
            drawRoundRect(
                Color.Black.copy(alpha = (optics.shadow * 0.55f / k).coerceIn(0f, 0.3f) * alpha),
                Offset(tl.x - grow * 0.5f, tl.y + off * 0.45f - grow * 0.3f), Size(size.width + grow, size.height + grow * 0.6f),
                CornerRadius(r.x + grow * 0.5f)
            )
        }
    }
    val body = if (optics.textured) {
        // what shows through is not read here: the frost colour over the page's, as solid as the glass reads
        val cover = (0.62f + 0.38f * optics.frost).coerceIn(0f, 1f)
        androidx.compose.ui.graphics.lerp(surface, optics.frostCenter, cover)
    } else optics.frostCenter
    val edgeCol = if (optics.textured) androidx.compose.ui.graphics.lerp(body, optics.frostEdge, optics.frost)
    else androidx.compose.ui.graphics.lerp(optics.frostCenter, surface, optics.edgeClear * 0.5f)
    drawRoundRect(Brush.verticalGradient(listOf(body, edgeCol), tl.y, tl.y + size.height), tl, size, r, alpha = alpha)
    // the top reflection: the upper half a touch lighter
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.1f + optics.topRefl * 0.2f), Color.Transparent), tl.y, tl.y + size.height * 0.6f),
        tl, size, r, alpha = alpha
    )
    val press = if (com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) touch?.light ?: 0f else 0f
    if (press > 0.004f) {
        val at = center + (touch?.at ?: Offset.Zero)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = (if (dark) 0.16f else 0.3f) * press), Color.Transparent), at, max(half.width, half.height)),
            max(half.width, half.height), at, alpha = alpha
        )
    }
    val w = max(1f, density * 1.1f)
    val rimStrength = (optics.rim / 0.55f).coerceIn(0f, 1.4f)
    drawRoundRect(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = (if (dark) 0.3f else 0.75f) * rimStrength), Color.White.copy(alpha = (if (dark) 0.06f else 0.22f) * rimStrength)),
            tl.y, tl.y + size.height
        ),
        Offset(tl.x + w / 2, tl.y + w / 2), Size(size.width - w, size.height - w), CornerRadius(max(r.x - w / 2, 0f)),
        style = Stroke(w), alpha = alpha
    )
}

/** The kit's clear glass of a button or a bar (glass-layer.tsx), [pc] pressed; over a page of colour [page]. */
fun buttonGlass(pc: Float, page: Color, tint: Float = 0.6f, frostBlur: Float = 0f, radius: Float? = null): GlassOptics {
    val p = pc.coerceIn(0f, 1f)
    val col = clearTint(page)
    return GlassOptics(
        textured = true,
        bevel = lerpF(DESIGN_HEIGHT * 0.42f, 62f, p),
        refract = lerpF(44f, 37f, p),
        dispersion = 0.12f,
        blurCenter = 0.35f,
        blurEdge = 2.2f,
        frost = tint,
        frostBlur = frostBlur,
        frostCenter = col,
        frostEdge = col,
        mirror = 1f,
        shadow = 0.12f * lerpF(0.55f, 1f, p),
        shadowSoftness = 34f * lerpF(0.6f, 1f, p),
        shadowOffset = 22f * lerpF(0.5f, 1f, p),
        radius = radius
    )
}

/** The kit's tinted glass (a button of a colour of its own: glass-button.tsx `tinted`). */
fun tintedGlass(pc: Float, color: Color): GlassOptics {
    val p = pc.coerceIn(0f, 1f)
    return GlassOptics(
        textured = false,
        bevel = lerpF(DESIGN_HEIGHT * 0.42f, 62f, p),
        frostCenter = color,
        edgeClear = 0.2f,
        shadow = 0.12f * lerpF(0.55f, 1f, p),
        shadowSoftness = 34f * lerpF(0.6f, 1f, p),
        shadowOffset = 22f * lerpF(0.5f, 1f, p)
    )
}

/**
 * The kit's lens of a choice (glass-lens.tsx): at rest a frosted pill of [highlight], pressed or
 * travelling a clear lens that magnifies what it passes over. [pc] how pressed; [optionUnits] the
 * option's design height (80 in the kit; its optics scaled to the slider's 120-unit lens).
 */
fun choiceLens(pc: Float, highlight: Color, optionUnits: Float = 80f, radius: Float? = null): GlassOptics {
    val p = pc.coerceIn(0f, 1f)
    val optics = optionUnits * 1.35f / 120f
    val frost = 1f - p
    return GlassOptics(
        textured = true,
        bevel = lerpF(optionUnits * 0.42f, 62f * optics, p),
        refract = lerpF(6f, 37f, p) * optics * lerpF(0.06f, 1f, p),
        magnify = 0.12f * p,
        dispersion = 0.12f * p,
        blurCenter = lerpF(0.35f, 4f, frost),
        blurEdge = lerpF(2.2f, 4f, frost),
        frost = frost,
        frostCenter = highlight,
        frostEdge = highlight,
        edgeClear = 0f,
        rim = 0.55f * p,
        caustic = 0.08f * p,
        inner = 0.1f * p,
        topRefl = 0.3f * p,
        topBase = 0.02f * p,
        mirror = p,
        shadow = 0.12f * lerpF(0.55f, 1f, p) * p,
        shadowSoftness = 34f * lerpF(0.6f, 1f, p),
        shadowOffset = 22f * lerpF(0.5f, 1f, p),
        radius = radius
    )
}

/**
 * The controls' lens (controls/glass/physics.ts pressedLens with the slider's optics, scaled by
 * [k]): a frosted pill of [frostCenter] → [frostEdge] at rest, swelling into a clear lens as [press]
 * goes to 1. [restHeight] the resting knob's height (design units); [frostAtRest] how frosted it
 * rests; [refraction] the switch's own bend (26).
 */
fun controlLens(press: Float, k: Float, restHeight: Float, frostAtRest: Float = 1f, refraction: Float = 37f, frostCenter: Color = Color.White, frostEdge: Color = Color(0xFFE9EBEF)): GlassOptics {
    val pc = press.coerceIn(0f, 1f)
    val frost = frostAtRest * (1f - pc)
    val clear = 1f - frost
    return GlassOptics(
        textured = true,
        bevel = max(lerpF(restHeight * 0.42f, 62f * k, pc), 2f),
        refract = lerpF(6f * k, refraction, pc) * lerpF(0.06f, 1f, clear),
        dispersion = 0.12f * clear,
        blurCenter = lerpF(0.35f, 4f, frost),
        blurEdge = lerpF(2.2f, 4f, frost),
        frost = frost,
        frostCenter = frostCenter,
        frostEdge = frostEdge,
        rim = 0.55f * lerpF(0.04f, 1f, clear),
        caustic = 0.08f * clear,
        inner = 0.1f * clear,
        topRefl = 0.3f * clear,
        topBase = 0.02f,
        kitRim = true,
        shadow = 0.12f * lerpF(0.55f, 1f, pc) * clear,
        shadowSoftness = 34f * k * lerpF(0.6f, 1f, pc),
        shadowOffset = 22f * k * lerpF(0.5f, 1f, pc)
    )
}

internal fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The kit's page tokens (controls/glass/tokens.ts). */
object GlassTokens {
    fun track(dark: Boolean) = if (dark) Color(0xFF34353B) else Color(0xFFC6C5C9)
    fun surface(dark: Boolean) = if (dark) Color(0xFF17181C) else Color(0xFFDEDFE2)
    /** The resting lens of a choice (glass-tabs.tsx: `bg-white dark:bg-neutral-700`). */
    fun highlight(dark: Boolean) = if (dark) Color(0xFF404040) else Color.White
}

/** A distance in px between two offsets. */
internal fun Offset.distanceTo(o: Offset) = hypot(x - o.x, y - o.y)
