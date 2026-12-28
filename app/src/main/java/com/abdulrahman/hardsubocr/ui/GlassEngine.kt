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
uniform float  uCssPx;
uniform float2 uCenter;
uniform float2 uHalf;
uniform float  uRadius;
uniform float  uBand;
uniform float  uFieldRadius;
uniform float  uBevel;
uniform float  uRefract;
uniform float  uMag;
uniform float  uDisp;
uniform float  uBendCurve;
uniform float  uEdgeBand;
uniform float2 uRadial;
uniform float  uSaturation;
uniform float  uSoftC;
uniform float  uSoftE;
uniform float  uTextured;
uniform float  uFrost;
uniform float  uFrostBlur;
uniform float  uFrostMix;
uniform float  uFrostRim;
uniform float  uFrostEven;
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
uniform float4 uBorder;
uniform float  uBorderWidth;
uniform float4 uOutline;
uniform float  uOutlineWidth;
uniform float  uBezelShine;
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
float radialRatio(float d) {
    return clamp(1.0 - abs(d) / max(min(uHalf.x, uHalf.y) * uEdgeBand / 0.35, 1e-3), 0.0, 1.0);
}
float2 radialBend(float2 q, float d) {
    float k = pow(radialRatio(d), uBendCurve) * smoothstep(1.5 * uCssPx, -0.5 * uCssPx, d);
    return -q / max(length(q), 1e-4) * k * uRadial;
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
    float edge = 1.0 - smoothstep(0.0, uBevel * uEdgeBand, -dist);
    float2 dir = normalize(float2(shape(local + float2(e, 0.0)) - dist, shape(local + float2(0.0, e)) - dist) + float2(1e-6));

    float3 glass;
    if (uTextured > 0.5 && (uRadial.x > 0.0 || uRadial.y > 0.0)) {
        // Radial bend (GlassCard / GlassDialog: engine.ts radialBend).
        float2 rb = radialBend(local, dist);
        float2 at = uCenter + local + rb;
        if (uFrostBlur > 0.5) {
            float3 fr = softAt(at * uUnit);
            glass = uFrostMix < 0.999 ? mix(sharpAt(at * uUnit), fr, uFrostMix) : fr;
        } else {
            glass = sharpAt(at * uUnit);
        }
        if (uSaturation != 1.0) {
            glass = max(mix(float3(dot(glass, float3(0.2126, 0.7152, 0.0722))), glass, uSaturation), float3(0.0));
        }
    } else if (uTextured > 0.5) {
        // Refraction: magnify the middle, bend inwards at the rim, split colours slightly.
        float bendEdge = edge;
        float2 bendDir = dir;
        if (uBand > 0.0) {
            float fd = field(local);
            bendDir = normalize(float2(field(local + float2(e, 0.0)) - fd, field(local + float2(0.0, e)) - fd) + float2(1e-6));
            bendEdge = 1.0 - smoothstep(0.0, uBand, -fd);
        }
        float2 magnified = local / (uMag * h + 1.0);
        float2 bend = -bendDir * uRefract * pow(bendEdge, uBendCurve);
        float split = uDisp * 0.35;
        float soft = mix(uSoftC, uSoftE, pow(bendEdge, 1.3));
        float2 at = uCenter + magnified;
        if (uFrostBlur > 0.5) {
            float3 fr = softAt((at + bend) * uUnit);
            if (uFrostRim > 0.0) {
                // the frost thins towards the rim, which bends the page as clear glass does
                float3 clear = float3(
                    sharpAt((at + bend * (1.0 + split)) * uUnit).r,
                    sharpAt((at + bend) * uUnit).g,
                    sharpAt((at + bend * (1.0 - split)) * uUnit).b);
                glass = mix(fr, clear, uFrostRim * smoothstep(0.02, 0.5, bendEdge));
            } else {
                glass = uFrostMix < 0.999 ? mix(backAt(at + bend, soft), fr, uFrostMix) : fr;
            }
        } else {
            glass = float3(
                backAt(at + bend * (1.0 + split), soft).r,
                backAt(at + bend, soft).g,
                backAt(at + bend * (1.0 - split), soft).b);
        }
        if (uSaturation != 1.0) {
            glass = max(mix(float3(dot(glass, float3(0.2126, 0.7152, 0.0722))), glass, uSaturation), float3(0.0));
        }
    } else {
        // Tinted glass: its own colour in the middle, thinning towards the rim.
        glass = mix(uSurface, uFrostCenter, 1.0 - edge * uEdgeClear);
    }

    // Top reflection.
    float top = (1.0 - smoothstep(-0.05, 0.75, ny)) * (1.0 - nx * 0.12) * uTopRefl * 0.6 + uTopBase;
    glass *= dim3(float3(1.0) - float3(1.0, 1.0, 0.72) * top);
    // Frost: a still lens is its flat highlight colour.
    if (uTextured > 0.5) {
        float3 cover = mix(uFrostCenter, uFrostEdge, pow(depth, 1.6));
        // what is far from the glass's own light is covered more: words on it are read over a black film as over the page
        float off = abs(dot(glass - cover, float3(0.2126, 0.7152, 0.0722)));
        glass = mix(glass, cover, uFrost + (1.0 - uFrost) * uFrostEven * smoothstep(0.25, 1.0, off));
    }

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
    } else if (uRim > 0.001 || uMirror.x + uMirror.y > 0.0) {
        // The engine's rim: white where the light lands; the far side and the bottom take the colour
        // of what lies around the glass, which the rim also mirrors.
        float into = clamp(-dist / max(uMirror.z, 1e-3), 0.0, 1.0);
        float look = uReach * (1.0 - into);
        float2 rimAt = uCenter + local - dir * dist;
        float inside = min(uHalf.x, uHalf.y);
        float3 seen = float3(0.0);
        float3 below = float3(0.0);
        if (uStripB > 0.0 && look > 0.0) {
            for (int i = 0; i < 3; i++) {
                float wgt = i == 0 ? 0.25 : (i == 1 ? 0.35 : 0.4);
                float ahead = look * (0.4 + 0.3 * float(i));
                seen += around(rimAt + dir * ahead) * wgt;
                below += around(rimAt - dir * min(ahead, inside)) * wgt;
            }
        } else {
            seen = uSurface;
            below = uSurface;
        }
        float3 lies = abs(below - uSurface);
        under = mix(uSurface, below, smoothstep(0.08, 0.24, max3(lies)));
        float seenMax = max3(seen);
        float3 bounce = mix(float3(1.0), seen / max(seenMax, 1e-3), smoothstep(0.08, 0.5, seenMax) * uBounceTint);
        rimCol = mix(float3(1.0), bounce, down * 0.6);
        rimCol = mix(rimCol, bounce * 0.6, left * 0.85);
        if (uMirror.x + uMirror.y > 0.0 && uStripB > 0.0) {
            float3 differs = (seen - under) * 1.8;
            float much = max(max(abs(differs.r), abs(differs.g)), abs(differs.b));
            hue = differs / max(much, 1e-4);
            much = min(much, 1.0);
            float band = (1.0 - into) * uMirror.y * smoothstep(0.0, rimW * 1.8, -dist);
            mirror = min(max(rimLine * uMirror.x, band), 1.0) * much;
        }
    } else {
        rimCol = float3(1.0);
    }
    glass += rimCol * (rimLine * rimDir * uRim + fresnel * right * uFresnel * step(0.001, uRim));
    if (mirror > 0.0) {
        glass *= float3(1.0) - max(-hue, float3(0.0)) * mirror * uMirror.w;
        glass += max(clamp(under + hue, 0.0, 1.0) - glass, float3(0.0)) * mirror;
    }

    // Glow: light let in at one point, fading smoothly with distance (engine.ts GLOW).
    // Taper smoothly on near-black pixels (OLED dark mode / faint chromatic fringes) so black stays
    // black and refracted dark edges never blow up into neon rainbow rings.
    if (uGlow.w > 0.0) {
        float glassL = max(dot(glass, float3(0.2126, 0.7152, 0.0722)), 1e-4);
        float2 gd = (local - uGlow.xy) / max(uGlow.z, 1.0);
        float glowHere = uGlow.w * exp(-dot(gd, gd)) * smoothstep(0.015, 0.14, glassL);
        glass *= pow(glassL, 1.0 / (1.0 + glowHere)) / glassL;
    }
    // Pointer light: white laid over the glass, strongest where the press landed (engine.ts LIGHT).
    if (uLight.w > 0.0) {
        float d = clamp(1.0 - length(local - uLight.xy) / max(uLight.z, 1e-3), 0.0, 1.0);
        float white = uLight.w * d * d * (3.0 - 2.0 * d);
        glass = mix(glass, float3(1.0), min(white, 1.0));
    }
    // Caustic: warm light gathering inside the bottom edge.
    glass += float3(1.0, 0.92, 0.86) * smoothstep(0.72, 0.98, depth) * down * uCaustic;

    // Border line just inside the edge (GlassCard / GlassDialog).
    if (uBorderWidth > 0.0 && uBorder.a > 0.0) {
        glass = mix(glass, uBorder.rgb, smoothstep(-uBorderWidth - aa, -uBorderWidth + aa, dist) * uBorder.a);
    }
    // Outer edge outline over that line.
    if (uOutlineWidth > 0.0 && uOutline.a > 0.0) {
        glass = mix(glass, uOutline.rgb, smoothstep(-uOutlineWidth - aa, -uOutlineWidth + aa, dist) * uOutline.a);
    }
    // Directional specular rim shine (Glisse / iOS 26 bezel): upper-left & lower-right echo.
    if (uBezelShine > 0.0) {
        float toLight = abs(dir.x + dir.y);
        float along = max(-dist, 0.0) / max(1.22 * uCssPx * sqrt(max(1.0, toLight)), 1e-4);
        if (along < 1.0) {
            glass = mix(glass, float3(1.0), uBezelShine * pow(min(1.0, toLight), 1.5) * (1.0 - pow(along, 1.5)));
        }
    }

    float4 col = mix(outsideCol, float4(clamp(glass, 0.0, 1.0), 1.0), mask);
    return half4(col * uAlpha);
}
"""

/**
 * 3.0.57: the frame of what opens over the page (the kit's version 4: faceFinish, faceHairline), laid over its glass: a sheen inside
 * the top and the bottom, a fine line of light on the rim, from straight above, and a fine dark line just outside it. How light the
 * glass and the page are is told ([uSeen]), and what is laid over them brings them to what the kit makes of them.
 *
 * A small program of its own. In the glass's own it made that half as long again to compile, and every phone's first page waits for it.
 */
internal const val KIT_FRAME_SKSL = """
uniform float2 uAt;
uniform float2 uHalf;
uniform float  uRadius;
uniform float  uDp;
uniform float4 uFrame;
uniform float2 uSeen;
uniform float  uAlpha;

float cover(float d) { return 1.0 - smoothstep(-0.8 / uDp, 0.8 / uDp, d); }
float line(float d, float width) {
    float l = 7.0 * (cover(d - width * 0.173) + cover(d - width * 0.827)) + 16.0 * cover(d - width * 0.5);
    return max(l / 30.0 - cover(d), 0.0);
}

half4 main(float2 coord) {
    float2 p = (coord - uAt) / uDp;
    float2 q = abs(p) - uHalf + float2(uRadius);
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - uRadius;
    if (d <= -18.0 || d >= 3.0) { return half4(0.0); }
    // how much the edge here looks up or down
    float up = q.x > 0.0 && q.y > 0.0 ? q.y / max(length(q), 1e-4) : (q.y >= q.x ? 1.0 : 0.0);
    float shine = up * up * up;
    float deep = max(-d, 0.0);
    float bump = deep < 7.0 ? smoothstep(0.0, 7.0, deep) : 1.0 - smoothstep(7.0, 18.0, deep);
    float glass = uSeen.x * (1.0 - 0.019 * ((p.y < 0.0 ? up : 0.0) * bump + (1.0 - up) * (1.0 - smoothstep(5.0, 17.0, deep))));
    glass += (1.0 - glass) * uFrame.y * shine * max(1.0 - deep / 6.0, 0.0);
    glass = min(glass + uFrame.x * shine * line(-d, 1.02) / max(cover(d), 1e-4), 1.0);
    float page = uSeen.y * (1.0 - line(d, 0.85) * min(uFrame.z * mix(uFrame.w, 1.0, 1.0 - up) / max(uSeen.y, 0.65), 0.9));
    float mask = 1.0 - smoothstep(-1.0 / uDp, 1.0 / uDp, d);
    float was = mix(uSeen.y, uSeen.x, mask);
    float by = mix(page, glass, mask) - was;
    float a = clamp(by > 0.0 ? by / max(1.0 - was, 0.02) : -by / max(was, 0.02), 0.0, 1.0) * uAlpha;
    return half4(half3(by > 0.0 ? a : 0.0), a);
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
private data class GlowTune(
    val amount: Float,
    val reach: Float,
    val spread: Float,
    val select: Float,
    val selectReach: Float,
    val selectSpread: Float,
    val hold: Float,
    val rise: Float,
    val fade: Float,
    val spreadSpeed: Float
)

private val GLOW = GlowTune(3.55f, 1.65f, 3f, 0.45f, 1.6f, 1.2f, 0.2f, 60f, 5.5f, 5f)
private val GLOW_SMALL = GLOW.copy(reach = 0.7f, spread = 0.7f, rise = 24f)
private fun GlowTune.brief() = copy(hold = 0.05f, rise = 90f, fade = 11f, spreadSpeed = 10f)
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

/** Pull physics constants for held buttons (engine.ts PULL). */
object Pull {
    const val SMALL_UNTIL_DP = 72f
    const val SMALL_REACH_DP = 4f
    const val SMALL_REACH_PER_DP = 0.15f
    const val REACH_DP = 3f
    const val REACH_PER_DP = 0.04f
    const val REACH_MAX_DP = 10f
    const val RESISTANCE = 0.55f
    const val FOLLOW = 0.18f
    const val FOLLOW_PER_DP = 5e-4f
    const val RELEASE = 0.5f
    const val RELEASE_BOUNCE = 0.42f
    const val STRETCH = 0.5f
    const val SMALL_STRETCH_MAX = 0.2f
    const val STRETCH_MAX = 0.12f
}

/**
 * The life of one glass under a finger, as the kit's engine keeps it (engine.ts):
 * - A button takes both GLOW (brightening what lies in the glass from the press point) and LIGHT
 *   (soft white light beneath the press) plus the press spring ([buttonDown]).
 * - A surface (bar, tab lens, switch, slider, checkbox, card, dialog) takes LIGHT alone while held
 *   ([surfaceDown]), never button GLOW.
 * - A surface landing on a choice or holding a choice pressed inside it takes a soft, wide choice
 *   flash (`select = 0.45`, [choiceFlash]).
 * - Per upstream rule (`engine.ts` LIGHT), press light stays fixed where the press landed and never
 *   tracks the moving pointer.
 */
@Stable
class GlassTouch {
    private val pressS = KitSpring()
    private val glowS = KitSpring()
    private val spreadS = KitSpring()
    private val lightS = KitSpring()
    private var hold = 0f
    private var level = 0f
    private var pressing = false
    private var glowing = false
    private var choice = false
    private var brief = false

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

    /** True while any press (including underdamped spring undershoot), glow, or pointer light is still active or settling. */
    val active: Boolean
        get() = held || hold > 0f || kotlin.math.abs(press) > 0.001f || glow > 0.0008f || light > 0.0008f

    /** Each change wakes the clock that moves the springs. */
    internal var wakes by mutableIntStateOf(0)
        private set

    /** Button press: press spring + LIGHT + button GLOW anchored at [point]. */
    fun buttonDown(point: Offset) = down(point, pressIt = true, button = true)

    /** Surface press: LIGHT alone anchored at [point], no button GLOW (engine.ts surface rule). */
    fun surfaceDown(point: Offset) = down(point, pressIt = false, button = false)

    /**
     * Pressed at [point] (px from the glass's centre).
     * [pressIt]: drive the press swell spring. [button]: emit button GLOW (defaults to [pressIt]
     * so surfaces calling `down(point, pressIt = false)` obey the surface rule automatically).
     */
    fun down(point: Offset, pressIt: Boolean = true, button: Boolean = pressIt) {
        at = point
        held = true
        pressing = pressIt
        glowing = button
        choice = false
        brief = false
        if (button) {
            if (glowS.x < 0.08f) spreadS.snap(0f)
            level = min(max(glowS.x, 0f) + 1f, GLOW_STACK)
            hold = GLOW.hold
        }
        wakes++
    }

    /**
     * Kept for source compatibility; per upstream `engine.ts` LIGHT/GLOW rules, press light stays
     * anchored where the press landed ("it follows nothing").
     */
    @Suppress("UNUSED_PARAMETER")
    fun moveTo(point: Offset) {
        // intentionally fixed at landing point
    }

    fun up() {
        held = false
        wakes++
    }

    /**
     * Soft choice light (`GLOW.select = 0.45`, `selectReach = 1.6`, `selectSpread = 1.2`) for a lens
     * arriving on an option (`brief = true` -> `GLOW_BRIEF`) or a choice tapped inside a surface.
     */
    fun choiceFlash(point: Offset = Offset.Zero, brief: Boolean = true) {
        at = point
        held = false
        pressing = false
        glowing = true
        choice = true
        this.brief = brief
        if (glowS.x < 0.08f) spreadS.snap(0f)
        level = min(max(glowS.x, 0f) + GLOW.select, GLOW_STACK)
        hold = if (brief) GLOW.brief().hold else GLOW.hold
        wakes++
    }

    /** A press that lands with no finger (a tap, a key): soft brief choice flash. */
    fun flash(point: Offset = Offset.Zero) = choiceFlash(point, brief = true)

    /** Advances everything by [dt] s; false once all of it rests. */
    internal fun step(dt: Float, small: Boolean): Boolean {
        val base = if (small) GLOW_SMALL else GLOW
        val t = if (brief) base.brief() else base
        val lit = (held && glowing) || hold > 0f
        val holding = hold > 0f
        hold = max(0f, hold - dt)
        val a = pressS.step(if (held && pressing) 1f else 0f, Springs.Press.first, Springs.Press.second, dt)
        val b = glowS.step(if (lit) level else 0f, if (lit) t.rise else t.fade, 1f, dt)
        val c = spreadS.step(if (lit || glowS.x > 0.0008f) 1f else 0f, t.spreadSpeed, 1f, dt)
        val d = if (held) lightS.step(1f, (2f * PI.toFloat()) / Light.RISE, min(1f, max(0.05f, 1f - Light.RISE_BOUNCE)), dt)
        else lightS.step(0f, (2f * PI.toFloat()) / Light.FADE, 1f, dt)
        press = pressS.x
        glow = max(0f, glowS.x)
        spread = spreadS.x.coerceIn(0f, 1f)
        light = lightS.x.coerceIn(0f, 1f)
        val glowMoving = holding || b || (c && glowS.x > 0.0008f)
        if (!glowMoving && !held) {
            brief = false
            choice = false
            glowing = false
        }
        return a || glowMoving || d
    }

    /** The glow's shape for the shader: centre and radius in design units of [unitPx], and its amount. */
    internal fun glowOf(unitPx: Float, heightPx: Float, small: Boolean): FloatArray? {
        if (glow <= 0.0008f || !com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) return null
        val base = if (small) GLOW_SMALL else GLOW
        val reach = if (choice) base.selectReach + base.selectSpread * spread else base.reach + base.spread * spread
        val r = heightPx * reach
        return floatArrayOf(at.x / unitPx, at.y / unitPx, r / unitPx, glow * base.amount)
    }

    /** The light under the finger for the shader: centre and radius in design units, and how white. */
    internal fun lightOf(unitPx: Float, halfW: Float, halfH: Float, density: Float, surface: Color): FloatArray? {
        if (light <= 0.0008f || !com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) return null
        val span = (Light.SIZE * 2f * max(halfW, halfH) / density).coerceIn(Light.SIZE_MIN, Light.SIZE_MAX) * density
        val strength = lerpF(Light.STRENGTH_DARK, Light.STRENGTH, smoothstep(0.25f, 0.6f, surface.luminance()))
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
    /** Exponent for how sharply rim bend falls off inwards (1.6 edge controls, 12 cards/dialogs). */
    val bendCurve: Float = 1.6f,
    /** Edge bend band share of bevel / half-size (0.35 default; 0.245 for bendDepth 0.7 cards/dialogs). */
    val edgeBand: Float = 0.35f,
    /** Radial rim pull per axis in dp (GlassCard / GlassDialog); 0 uses edge refraction. */
    val radialDpX: Float = 0f,
    val radialDpY: Float = 0f,
    /** Backdrop colour saturation multiplier (1.0 controls, 1.5 cards/dialogs). */
    val saturation: Float = 1f,
    /** The soft reading of the page in the middle and at the rim (the kit's mip levels). */
    val blurCenter: Float = 0.35f,
    val blurEdge: Float = 2.2f,
    /** How much the frost colour covers (0 clear to 1 a flat highlight). */
    val frost: Float = 0f,
    /** Frosted glass: the page under it blurred this much (design units; 0: none). */
    val frostBlur: Float = 0f,
    /** How much of the frosted blur covers the sharp bent picture (1.0 card, 0.89 dialog). */
    val frostMix: Float = 1f,
    /** 3.0.54: how clear the rim of a frosted glass stays (0: frosted all over): soft in the middle, bending and clear at its edges. */
    val frostRim: Float = 0f,
    /** 3.0.58: how much more of the frost lies over what is far from its own light, a black film under white glass (0: the same everywhere). */
    val frostEven: Float = 0f,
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
    /** Inner hairline border (GlassCard / GlassDialog). */
    val borderColor: Color = Color.Transparent,
    val borderWidthDp: Float = 0f,
    /** Outer hairline outline layered over borderColor. */
    val outlineColor: Color = Color.Transparent,
    val outlineWidthDp: Float = 0f,
    /** Directional specular rim shine along upper-left & lower-right corners (Glisse / iOS 26 bezel). */
    val bezelShine: Float = 0f,
    /** 3.0.57: the frame of what opens over the page (the kit's version 4), in place of a border. */
    val frame: GlassFrame? = null,
    val shadow: Float = 0f,
    val shadowSoftness: Float = 34f,
    val shadowOffset: Float = 22f,
    /** Corner radius in design units; null: a pill. */
    val radius: Float? = null
)

/** The light on the rim of a surface that opens, and the fine dark line outside it (glass-surface.tsx FROSTED): shares. */
@Immutable
class GlassFrame(val shine: Float, val sheen: Float, val hairline: Float, val cap: Float) {
    companion object {
        val Dark = GlassFrame(0.275f, 0.0825f, 0.46f, 0f)
        val Light = GlassFrame(0.198f, 0.099f, 0.38f, 0.3f)
        fun of(dark: Boolean) = if (dark) Dark else Light
    }
}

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
class GlassParts internal constructor(
    private val enableShader: Boolean,
    val sampler: GraphicsLayer,
    val soft: GraphicsLayer?,
    val wide: GraphicsLayer?
) {
    internal val shader: Any? by lazy {
        if (enableShader && Build.VERSION.SDK_INT >= 33 && GlassShader.available) RuntimeShader(KIT_GLASS_SOURCE) else null
    }
    /** The program of the frame laid over it, for a glass that has one. */
    internal val frame: RuntimeShader? by lazy { if (enableShader && Build.VERSION.SDK_INT >= 33 && GlassShader.available) RuntimeShader(KIT_FRAME_SKSL) else null }
    internal val frameBrush by lazy { frame?.let { androidx.compose.ui.graphics.ShaderBrush(it) } }
    internal val values = HashMap<String, FloatArray>()
    internal var changed = true
    internal var effect: androidx.compose.ui.graphics.RenderEffect? = null

    // 3.0.45: Sets [name] on the shader when its value differs from the last, with nothing allocated: a glass
    // sets some fifty uniforms each time it draws, and the vararg form made an array for each (and a copy of each
    // that changed) — thousands of small arrays a second while a bar or a lens moves, collected by the GC on the
    // phone's threads. One array per uniform now, kept and written in place; the shader told by the overloads
    // of one to four floats. Same values, same calls to the shader when they change.
    private fun slot(name: String, n: Int): FloatArray =
        values[name]?.takeIf { it.size == n } ?: FloatArray(n) { Float.NaN }.also { values[name] = it }

    internal fun set(name: String, a: Float) {
        val v = slot(name, 1)
        if (v[0] == a) return
        v[0] = a
        changed = true
        (shader as RuntimeShader).setFloatUniform(name, a)
    }

    internal fun set(name: String, a: Float, b: Float) {
        val v = slot(name, 2)
        if (v[0] == a && v[1] == b) return
        v[0] = a; v[1] = b
        changed = true
        (shader as RuntimeShader).setFloatUniform(name, a, b)
    }

    internal fun set(name: String, a: Float, b: Float, c: Float) {
        val v = slot(name, 3)
        if (v[0] == a && v[1] == b && v[2] == c) return
        v[0] = a; v[1] = b; v[2] = c
        changed = true
        (shader as RuntimeShader).setFloatUniform(name, a, b, c)
    }

    internal fun set(name: String, a: Float, b: Float, c: Float, d: Float) {
        val v = slot(name, 4)
        if (v[0] == a && v[1] == b && v[2] == c && v[3] == d) return
        v[0] = a; v[1] = b; v[2] = c; v[3] = d
        changed = true
        (shader as RuntimeShader).setFloatUniform(name, a, b, c, d)
    }
}

@Composable
fun rememberGlassParts(needsSoft: Boolean = true, needsWide: Boolean = true): GlassParts {
    val sampler = rememberGraphicsLayer()
    val soft = if (needsSoft) rememberGraphicsLayer() else null
    val wide = if (needsWide) rememberGraphicsLayer() else null
    return remember(sampler, soft, wide) {
        GlassParts(enableShader = Build.VERSION.SDK_INT >= 33, sampler = sampler, soft = soft, wide = wide)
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

/** Full page backdrop (safe for overlays, floating controls, bars, and dialogs sitting over the page). */
val LocalBackdrop = androidx.compose.runtime.compositionLocalOf<Backdrop?> { null }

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
 * resting height / 120). [under] draws what lies beneath, in this scope's coordinates; [around]
 * optionally supplies the surroundings mirrored by the rim (defaults to [under] — a lens passes the
 * page alone so it never mirrors its own icons); [surface] is the page's colour where nothing is drawn.
 * [touch]: its press light, if it has one. Returns where its layer was drawn (null where drawn plain).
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
    around: (DrawScope.() -> Unit)? = null,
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
    val band = if (pill) 0f else bevel * optics.edgeBand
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
    val softLayer = parts.soft
    val wideLayer = parts.wide
    val radial = optics.radialDpX > 0f || optics.radialDpY > 0f
    val textured = optics.textured
    val mirrors = wideLayer != null && textured && !optics.kitRim && optics.mirror > 0f
    val reachCss = (box.height / density * 0.55f).coerceIn(24f, 96f)
    val reach = if (mirrors) reachCss * density / unit else 0f
    val shadowSide = if (big.shadow > 0f || optics.shadow > 0f) big.shadowSoftness * 1.5f else 0f
    val shadowTop = if (big.shadow > 0f || optics.shadow > 0f) max(big.shadowSoftness - big.shadowOffset, 0f) else 0f
    val padX = ceil(max(shadowSide, if (big.shadow > 0f || optics.shadow > 0f) 6f else 2f) * unit + 2f)
    val padTop = ceil(max(shadowTop, if (big.shadow > 0f || optics.shadow > 0f) 6f else 2f) * unit + 2f)
    val padBottom = ceil(max(if (big.shadow > 0f || optics.shadow > 0f) big.shadowOffset * 1.6f + big.shadowSoftness * 1.5f else 2f, 2f) * unit + 2f)
    // to steps of 24 px, as the kit keeps its canvases: a glass a little larger is the same layer
    val step = 24
    val w = ((ceil(box.width + padX * 2f).toInt() + step - 1) / step) * step
    val h = ((ceil(box.height + padTop + padBottom).toInt() + step - 1) / step) * step
    // The kit's soft readings: a mip level k is about 2^k px wide; blurShift brings the levels to this
    // glass's scale (one design unit is unit px; the kit's reference is 2.27 px).
    val blurShift = (ln(max(unit / 2.27f, 1e-3f)) / ln(2f))
    val lodC = max(optics.blurCenter + blurShift, 0f)
    val lodE = max(optics.blurEdge + blurShift, 0f)
    val frosted = optics.frostBlur > 0f
    val needsSoft = softLayer != null && textured && optics.frost < 0.999f && (frosted || (!radial && lodE > 0.01f))
    val softW = 0.5f
    val wideW = 0.25f
    val softRow = if (needsSoft) h + 1 else 0
    val softH = if (needsSoft) ceil(h * softW).toInt() + 2 else 0
    // the wide copy: the glass and what lies round it as far as its rim looks, from (-ext, -ext)
    val ext = if (mirrors) ceil(reach * unit + 2f) else 0f
    val wideFullW = w + 2f * ext
    val wideFullH = h + 2f * ext
    val wideRow = if (mirrors) (if (needsSoft) softRow + softH + 1 else h + 1) else 0
    val wideH = if (mirrors) ceil(wideFullH * wideW).toInt() + 2 else 0
    val total = h + softH + wideH + 3
    val layerW = max(w, if (mirrors) ceil(wideFullW * wideW).toInt() + 1 else 0)
    // the layer's corner: the room's, less the shadow's room (the spare of the steps falls at its far sides)
    val left = box.left - padX
    val topY = box.top - padTop
    val plain = Density(density, fontScale)
    val softSigma = if (frosted) optics.frostBlur * unit else max(0.45f * pow2(lodE), 0.6f)
    val softC = if (frosted || lodE <= 0.01f) 1f else (lodC / lodE).coerceIn(0f, 1f)
    val softE = if (lodE <= 0.01f) 0f else 1f
    val wideSigma = max(reach * unit * 0.5f, 6f)
    val drawUnder: DrawScope.() -> Unit = {
        drawRect(surface)
        if (under != null) translate(-left, -topY) { under() }
    }
    val drawAround: DrawScope.() -> Unit = {
        drawRect(surface)
        val src = around ?: under
        if (src != null) translate(-left, -topY) { src() }
    }
    if (needsSoft && softLayer != null) {
        softLayer.renderEffect = BlurEffect(softSigma * softW, softSigma * softW, TileMode.Clamp)
        softLayer.record(plain, layoutDirection, IntSize(ceil(w * softW).toInt() + 1, softH)) {
            scale(softW, softW, pivot = Offset.Zero) { drawUnder() }
        }
    }
    if (wideRow > 0 && wideLayer != null) {
        wideLayer.renderEffect = BlurEffect(wideSigma * wideW, wideSigma * wideW, TileMode.Clamp)
        wideLayer.record(plain, layoutDirection, IntSize(ceil(wideFullW * wideW).toInt() + 1, wideH)) {
            scale(wideW, wideW, pivot = Offset.Zero) { translate(ext, ext) { drawAround() } }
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
    s.set("uCssPx", density / unit)
    s.set("uCenter", (center.x - left) / unit, (center.y - topY) / unit)
    s.set("uHalf", hx, hy)
    s.set("uRadius", radius)
    s.set("uBand", band)
    s.set("uFieldRadius", fieldRadius)
    s.set("uBevel", bevel)
    s.set("uRefract", optics.refract)
    s.set("uMag", optics.magnify)
    s.set("uDisp", optics.dispersion)
    s.set("uBendCurve", max(0.05f, optics.bendCurve))
    s.set("uEdgeBand", max(0.01f, optics.edgeBand))
    s.set("uRadial", max(0f, optics.radialDpX) * density / unit, max(0f, optics.radialDpY) * density / unit)
    s.set("uSaturation", max(0f, optics.saturation))
    s.set("uSoftC", softC)
    s.set("uSoftE", softE)
    s.set("uTextured", if (textured) 1f else 0f)
    s.set("uFrost", optics.frost.coerceIn(0f, 1f))
    s.set("uFrostBlur", if (frosted) 1f else 0f)
    s.set("uFrostMix", optics.frostMix.coerceIn(0f, 1f))
    s.set("uFrostRim", optics.frostRim.coerceIn(0f, 1f))
    s.set("uFrostEven", optics.frostEven.coerceIn(0f, 1f))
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
    val mirror = if (mirrors) optics.mirror.coerceIn(0f, 1f) else 0f
    s.set("uMirror", 1f * mirror, 0.7f * mirror, deep, 0.65f)
    s.set("uReach", reach)
    s.set("uBounceTint", if (mirrors) 1f else 0f)
    val light = touch?.lightOf(unit, half.width, half.height, density, surface)
    if (light != null) s.set("uLight", light[0], light[1], light[2], light[3]) else s.set("uLight", 0f, 0f, 1f, 0f)
    val glow = touch?.glowOf(unit, half.height * 2f, small)
    if (glow != null) s.set("uGlow", glow[0], glow[1], glow[2], glow[3]) else s.set("uGlow", 0f, 0f, 1f, 0f)
    val outlined = if (optics.outlineColor.alpha > 0f && optics.outlineWidthDp > 0f) optics.outlineWidthDp else 0f
    val borderW = if (optics.borderColor.alpha > 0f && optics.borderWidthDp > 0f) (optics.borderWidthDp + outlined) * density / unit else 0f
    s.set("uBorder", optics.borderColor.red, optics.borderColor.green, optics.borderColor.blue, optics.borderColor.alpha)
    s.set("uBorderWidth", borderW)
    s.set("uOutline", optics.outlineColor.red, optics.outlineColor.green, optics.outlineColor.blue, if (outlined > 0f) optics.outlineColor.alpha else 0f)
    s.set("uOutlineWidth", outlined * density / unit)
    s.set("uBezelShine", optics.bezelShine.coerceIn(0f, 1f))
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
            clipRect(0f, 0f, w.toFloat(), h.toFloat()) { drawUnder() }
            if (softRow > 0 && softLayer != null) within(0f, softRow.toFloat(), softLayer.size.width.toFloat(), softH.toFloat()) { drawLayer(softLayer) }
            if (wideRow > 0 && wideLayer != null) within(0f, wideRow.toFloat(), wideLayer.size.width.toFloat(), wideH.toFloat()) { drawLayer(wideLayer) }
        } else {
            // tinted glass reads nothing under it, but its picture must hold something: an empty one is
            // skipped by the renderer, effect and all (3.0.39's first build drew no main button)
            drawRect(surface)
        }
    }
    within(left, topY, w.toFloat(), h.toFloat()) { drawLayer(parts.sampler) }
    optics.frame?.let { drawFrame(parts, center, half, radius * unit, it, optics, surface, alpha) }
    return Offset(left, topY)
}

/** The frame of what opens over the page, on its glass. */
@RequiresApi(33)
internal fun DrawScope.drawFrame(parts: GlassParts, center: Offset, half: Size, radius: Float, f: GlassFrame, optics: GlassOptics, surface: Color, alpha: Float) {
    val s = parts.frame ?: return
    val brush = parts.frameBrush ?: return
    fun light(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    val page = light(surface)
    val room = 3f * density
    s.setFloatUniform("uAt", half.width + room, half.height + room)
    s.setFloatUniform("uHalf", half.width / density, half.height / density)
    s.setFloatUniform("uRadius", radius / density)
    s.setFloatUniform("uDp", density)
    s.setFloatUniform("uFrame", f.shine, f.sheen, f.hairline, f.cap)
    s.setFloatUniform("uSeen", page + (light(optics.frostEdge) - page) * optics.frost.coerceIn(0f, 1f), page)
    s.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
    translate(center.x - half.width - room, center.y - half.height - room) { drawRect(brush, Offset.Zero, Size((half.width + room) * 2f, (half.height + room) * 2f)) }
}

/**
 * Draws [content] at ([x], [y]), nothing of it past [w] by [h]. 3.0.55: Android runs a layer's effect over all of the room it may
 * draw in, not over the layer: every glass, a small button too, had its shader run for the whole screen, on every frame drawn,
 * to come out empty everywhere but on itself. Told where it ends, it is run there alone.
 */
private inline fun DrawScope.within(x: Float, y: Float, w: Float, h: Float, crossinline content: DrawScope.() -> Unit) =
    translate(x, y) { clipRect(0f, 0f, w, h) { content() } }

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
    // 3.0.54: a frosted pane (a sheet, a dialog, the bar) cannot blur what lies under it here: it covers it instead,
    // or the page's letters would run through its own
    val covers = optics.frostBlur > 0f && (optics.frostRim > 0f || optics.shadow > 0f)
    val bodyAlpha = if (!optics.textured) 1f else if (covers) 0.96f else lerpF(0.12f, 0.94f, optics.frost.coerceIn(0f, 1f))
    if (optics.textured) {
        val body = if (optics.frost < 0.05f) Color.White.copy(alpha = if (dark) 0.85f else 1f)
        else {
            val cover = (0.58f + 0.42f * optics.frost).coerceIn(0f, 1f)
            androidx.compose.ui.graphics.lerp(surface, optics.frostCenter, cover)
        }
        val edgeCol = if (optics.frost < 0.05f) body.copy(alpha = 0.45f)
        else androidx.compose.ui.graphics.lerp(body, optics.frostEdge, optics.frost)
        drawRoundRect(Brush.verticalGradient(listOf(body, edgeCol), tl.y, tl.y + size.height), tl, size, r, alpha = alpha * bodyAlpha)
    } else {
        // Rich liquid-glass tinted body: luminous upper crown, true tint middle, deeper grounded base.
        val topCol = androidx.compose.ui.graphics.lerp(optics.frostCenter, Color.White, 0.10f)
        val botCol = androidx.compose.ui.graphics.lerp(optics.frostCenter, Color.Black, 0.12f)
        drawRoundRect(Brush.verticalGradient(listOf(topCol, optics.frostCenter, botCol), tl.y, tl.y + size.height), tl, size, r, alpha = alpha)
        // Subtle lower rim internal caustic reflection.
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.14f)), tl.y + size.height * 0.68f, tl.y + size.height),
            tl, size, r, alpha = alpha
        )
    }
    // the top reflection: the upper half a touch lighter
    if (optics.topRefl > 0.001f || optics.rim > 0.001f) {
        val sheenA = if (optics.textured) (0.08f + optics.topRefl * 0.22f) else (0.14f + optics.topRefl * 0.28f)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = sheenA.coerceAtMost(0.45f)), Color.Transparent), tl.y, tl.y + size.height * 0.52f),
            tl, size, r, alpha = alpha
        )
    }
    val press = if (com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight) touch?.light ?: 0f else 0f
    if (press > 0.004f) {
        val at = center + (touch?.at ?: Offset.Zero)
        val strength = lerpF(Light.STRENGTH_DARK, Light.STRENGTH, smoothstep(0.25f, 0.6f, surface.luminance()))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = strength * press), Color.Transparent), at, max(half.width, half.height)),
            max(half.width, half.height), at, alpha = alpha
        )
    }
    if (optics.borderColor.alpha > 0f && optics.borderWidthDp > 0f) {
        val bw = max(1f, optics.borderWidthDp * density)
        drawRoundRect(
            optics.borderColor,
            Offset(tl.x + bw / 2f, tl.y + bw / 2f), Size(size.width - bw, size.height - bw), CornerRadius(max(r.x - bw / 2f, 0f)),
            style = Stroke(bw), alpha = alpha
        )
    }
    optics.frame?.let { f ->
        val bw = max(1f, 0.85f * density)
        drawRoundRect(Color.Black.copy(alpha = f.hairline * 0.55f), Offset(tl.x - bw / 2f, tl.y - bw / 2f), Size(size.width + bw, size.height + bw), CornerRadius(r.x + bw / 2f), style = Stroke(bw), alpha = alpha)
        val lit = Color.White.copy(alpha = (f.shine * 1.3f).coerceAtMost(1f))
        drawRoundRect(
            Brush.verticalGradient(0f to lit, 0.12f to lit.copy(alpha = lit.alpha * 0.3f), 0.5f to Color.Transparent, 0.88f to lit.copy(alpha = lit.alpha * 0.3f), 1f to lit, startY = tl.y, endY = tl.y + size.height),
            Offset(tl.x + bw / 2f, tl.y + bw / 2f), Size(size.width - bw, size.height - bw), CornerRadius(max(r.x - bw / 2f, 0f)), style = Stroke(bw), alpha = alpha
        )
    }
    if (optics.bezelShine > 0f) {
        val bw = max(1f, 1.15f * density)
        val s = optics.bezelShine
        drawRoundRect(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = s * 0.85f), Color.White.copy(alpha = s * 0.06f), Color.White.copy(alpha = s * 0.45f)),
                tl, Offset(tl.x + size.width, tl.y + size.height)
            ),
            Offset(tl.x + bw / 2f, tl.y + bw / 2f), Size(size.width - bw, size.height - bw), CornerRadius(max(r.x - bw / 2f, 0f)),
            style = Stroke(bw), alpha = alpha
        )
    }
    if (optics.rim > 0.001f) {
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
}

/** The kit's clear glass of a button or a bar (glass-layer.tsx), [pc] pressed; over a page of colour [page]. */
fun buttonGlass(pc: Float, page: Color, tint: Float = 0.6f, frostBlur: Float = 0f, radius: Float? = null, frostRim: Float = 0f): GlassOptics {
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
        frostRim = frostRim,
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
fun tintedGlass(pc: Float, color: Color, radius: Float? = null): GlassOptics {
    val p = pc.coerceIn(0f, 1f)
    return GlassOptics(
        textured = false,
        bevel = lerpF(DESIGN_HEIGHT * 0.42f, 62f, p),
        frostCenter = color,
        edgeClear = 0.2f,
        shadow = 0.12f * lerpF(0.55f, 1f, p),
        shadowSoftness = 34f * lerpF(0.6f, 1f, p),
        shadowOffset = 22f * lerpF(0.5f, 1f, p),
        radius = radius
    )
}

/**
 * The kit's card glass (glass-card.tsx): radial rim pull (`bendCurve = 12`, `bendDepth = 0.7`),
 * 1.5× backdrop saturation, subtle translucent fill over the app's background, crisp dark/light rim,
 * and directional Glisse specular bezel shine. Zero extra blur/mirror passes when [frostBlurUnits] == 0.
 */
fun cardGlass(
    dark: Boolean,
    cardColor: Color,
    radiusUnits: Float,
    frostBlurUnits: Float = 0f,
    tint: Float? = null
): GlassOptics = GlassOptics(
    textured = true,
    bevel = 42f,
    bendCurve = 12f,
    edgeBand = 0.245f,
    radialDpX = 25f,
    radialDpY = 54f,
    saturation = 1.5f,
    blurCenter = 0f,
    blurEdge = 0f,
    frost = tint ?: if (dark) 0.74f else 0.80f,
    frostBlur = frostBlurUnits,
    frostMix = 1f,
    frostCenter = cardColor,
    frostEdge = cardColor,
    rim = 0f,
    caustic = 0f,
    inner = 0f,
    topRefl = if (dark) 0.05f else 0.10f,
    topBase = 0f,
    fresnel = 0f,
    mirror = 0f,
    borderColor = if (dark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.78f),
    borderWidthDp = 0.95f,
    outlineColor = if (dark) Color.Black.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.06f),
    outlineWidthDp = 0.25f,
    bezelShine = if (dark) 0.22f else 0.42f,
    shadow = 0f,
    radius = radiusUnits
)

/**
 * The kit's dialog glass (glass-dialog.tsx): deeper frosted pane (`frostMix = 0.89`, `saturation = 1.5`,
 * radial rim pull, the kit's frame of light + drop shadow) so text stays effortless to read over any page.
 */
fun dialogGlass(
    dark: Boolean,
    paneColor: Color,
    radiusUnits: Float,
    frostBlurUnits: Float
): GlassOptics = GlassOptics(
    textured = true,
    bevel = 42f,
    bendCurve = 12f,
    edgeBand = 0.245f,
    radialDpX = 25f,
    radialDpY = 54f,
    saturation = 1.5f,
    blurCenter = 0f,
    blurEdge = 0f,
    frost = if (dark) 0.72f else 0.74f,
    frostBlur = frostBlurUnits,
    frostMix = 0.89f,
    frostCenter = paneColor,
    frostEdge = paneColor,
    rim = 0f,
    caustic = 0f,
    inner = 0f,
    topRefl = 0f,
    topBase = 0f,
    fresnel = 0f,
    mirror = 0f,
    // 3.0.57: the frame every opened surface has in the kit's version 4: light from straight above, a fine dark line outside
    frame = GlassFrame.of(dark),
    shadow = 0.16f,
    shadowSoftness = 40f,
    shadowOffset = 22f,
    radius = radiusUnits
)

/**
 * 3.0.57: the glass of what a button opens (glass-popup.tsx CARD, with the frame of the kit's version 4): the page under it
 * blurred past reading, in the grey of the buttons round it, light along its rim from straight above and a fine dark line outside.
 */
fun popupGlass(dark: Boolean, pane: Color, radiusUnits: Float, frostBlurUnits: Float, tint: Float = if (dark) 0.70f else 0.72f): GlassOptics = GlassOptics(
    textured = true,
    bevel = 42f,
    bendCurve = 12f,
    edgeBand = 0.245f,
    radialDpX = 25f,
    radialDpY = 54f,
    saturation = 1.5f,
    blurCenter = 0f,
    blurEdge = 0f,
    frost = tint,
    frostBlur = frostBlurUnits,
    frostMix = 1f,
    frostEven = 0.72f,
    frostCenter = pane,
    frostEdge = pane,
    rim = 0f,
    caustic = 0f,
    inner = 0f,
    topRefl = 0f,
    topBase = 0f,
    fresnel = 0f,
    mirror = 0f,
    frame = GlassFrame.of(dark),
    shadow = if (dark) 0.20f else 0.13f,
    shadowSoftness = 40f,
    shadowOffset = 22f,
    radius = radiusUnits
)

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
    val restShadow = if (frostAtRest > 0.5f) 0.10f else 0.04f
    val restRim = if (frostAtRest > 0.5f) 0.28f else 0.24f
    val restBezel = if (frostAtRest > 0.5f) 0.26f else 0.34f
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
        rim = lerpF(restRim, 0.55f, clear),
        caustic = 0.08f * clear,
        inner = 0.1f * clear,
        topRefl = 0.3f * clear,
        topBase = 0.02f,
        kitRim = true,
        bezelShine = lerpF(restBezel, 0.42f, pc),
        shadow = lerpF(restShadow, 0.12f, pc),
        shadowSoftness = lerpF(16f * k, 34f * k, pc),
        shadowOffset = lerpF(7f * k, 22f * k, pc)
    )
}

internal fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Cubic Hermite smoothstep (0 below [a], 1 above [b]). */
internal fun smoothstep(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Upstream scroll-view rubber band (controls/glass/physics.ts). */
fun rubberBand(offset: Float, limit: Float, resistance: Float = Pull.RESISTANCE): Float {
    if (limit <= 0f || offset == 0f) return 0f
    val a = kotlin.math.abs(offset)
    val v = (1f - 1f / ((a * resistance) / limit + 1f)) * limit
    return if (offset < 0f) -v else v
}

/** The kit's page tokens (controls/glass/tokens.ts). */
object GlassTokens {
    fun track(dark: Boolean) = if (dark) Color(0xFF34353B) else Color(0xFFC6C5C9)
    fun well(dark: Boolean) = if (dark) Color(0xFF28282C) else Color(0xFFD9D8DC)
    fun surface(dark: Boolean) = if (dark) Color(0xFF17181C) else Color(0xFFDEDFE2)
    /** The resting lens of a choice (glass-tabs.tsx: `bg-white dark:bg-neutral-700`). */
    fun highlight(dark: Boolean) = if (dark) Color(0xFF404040) else Color.White
}

/** A distance in px between two offsets. */
internal fun Offset.distanceTo(o: Offset) = hypot(x - o.x, y - o.y)
