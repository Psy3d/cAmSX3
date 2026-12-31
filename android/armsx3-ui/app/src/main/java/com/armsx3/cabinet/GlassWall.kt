package com.armsx3.cabinet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as RectC
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.armsx2.GameInfo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The LED wall as a room (0.0.5, "rounded glass"): a curved LED wall playing the selected game's icon, a rack of
 * glass capsules in front of it, one per game, that open on the selection, and a polished floor that mirrors both.
 *
 * It is one shader, and a heavy one, so it is only worked out while something moves, and then at a lower
 * resolution. At rest it is drawn once in full and kept as a picture ([GlassWall]).
 *
 * All sizes are those of a screen 457 high (480 on 4:3); [GlassPlan] has the numbers and the caller scales.
 */
internal const val GLASS_MAX = 11

/** One of the two screens. [pic]: the picture on the wall (width, height, centre along the curve, centre over the floor). */
internal class GlassPlan(
    val height: Float, val horizon: Float, val pic: FloatArray, val mask: FloatArray, val shade: FloatArray,
    val big: Float, val small: Float, val minSlice: Float, val fonts: List<Int>, val titleWidth: Int, val titleBottom: Int,
) {
    companion object {
        val Wide = GlassPlan(457f, 170f, floatArrayOf(650f, 357.5f, 238f, 222f), floatArrayOf(150f, 440f, 262f, 292f), floatArrayOf(14f, 66f, 398f, 432f), 124f, 88f, 42f, listOf(43, 38, 31), 305, 215)
        val Tall = GlassPlan(480f, 190f, floatArrayOf(540f, 297f, 166f, 219f), floatArrayOf(90f, 300f, 272f, 300f), floatArrayOf(30f, 92f, 424f, 456f), 116f, 86f, 44f, listOf(33, 29, 25), 236, 217)
    }
}

/** The light of a section: the line on the wall and the frame of the selection (linear), and its tab. */
internal class GlassHue(val light: FloatArray, val tab: Color)

internal val CabinetSection.hue: GlassHue
    get() = when (this) {
        CabinetSection.Recent -> VIOLET
        CabinetSection.Arcade -> RED
        CabinetSection.Ps3 -> BLUE
    }
private val VIOLET = GlassHue(floatArrayOf(.27f, .035f, 1f), Color(0xFFB48CFF))
private val RED = GlassHue(floatArrayOf(1f, .012f, .018f), Color(0xFFFF2C34))
private val BLUE = GlassHue(floatArrayOf(.012f, .20f, 1f), Ps3Blue)

/** Where the capsules stand: [b] is centre x, width, height and distance of each, [first] the game of the first one. */
internal class GlassRack(val b: FloatArray, val open: FloatArray, val first: Int, val count: Int)

/**
 * The rack for [open] (0..1, one per game) on a screen [w] wide. A set that does not fit slides, so the
 * selection stays in view; of more than [GLASS_MAX] games only the nearest are placed, and the slices are then
 * wide enough for those to reach both edges of the screen.
 */
internal fun glassRack(plan: GlassPlan, w: Float, lean: Float, open: FloatArray, pull: Float = 0f): GlassRack {
    val n = open.size
    val b = FloatArray(GLASS_MAX * 4)
    val m = FloatArray(GLASS_MAX)
    if (n == 0) return GlassRack(b, m, 0, 0)
    val z0 = 1000f
    val gap = 8f
    val room = w - 56f
    val slant = abs(plan.small * lean)
    val wide = plan.big * 320f / 176f * 1.11f
    var sum = 0f
    var at = 0f
    for (i in 0 until n) { val o = max(0f, open[i]); sum += o; at += i * o }
    val focus = at / max(.01f, sum)
    val slice = if (n > GLASS_MAX) max(plan.minSlice, (w - wide) / (GLASS_MAX - 1) - gap + 2f)
    else min(58f, max(plan.minSlice, (room - slant - wide - gap * (n - 1)) / max(1, n - 1)))
    var total = gap * (n - 1) + slant
    for (o in open) total += slice + (wide - slice) * o
    var x = -(total - slant) / 2f - plan.small * lean / 2f
    if (total > room) {
        val start = -(room - slant) / 2f - plan.small * lean / 2f
        val before = focus * (slice + gap) + wide / 2f
        x = start - min(total - room, max(0f, before - (room - slant) / 2f))
    }
    x += pull
    val first = (focus.roundToInt() - GLASS_MAX / 2).coerceIn(0, max(0, n - GLASS_MAX))
    val count = min(n, GLASS_MAX)
    for (i in 0 until n) {
        val o = open[i]
        val width = slice + (wide - slice) * o
        val k = i - first
        if (k in 0 until count) {
            val far = abs(i - focus)
            val near = exp(-far * far / 5f)
            // Sizes are set at the rack's own distance, then brought forward.
            val z = z0 + 70f * (1f - near) - 100f * o
            b[k * 4] = (x + width / 2f) * z / z0
            b[k * 4 + 1] = max(8f, width * z / z0)
            b[k * 4 + 2] = plan.small + 20f * near * (1f - o) + (plan.big - plan.small) * o
            b[k * 4 + 3] = z
            m[k] = o
        }
        x += width + gap
    }
    return GlassRack(b, m, first, count)
}

private const val FLOOR = -205f
private const val LIFT = 9f

/** Capsule [k] as seen on the screen, without its slant: left, top, right, bottom. */
internal fun GlassRack.onScreen(k: Int, plan: GlassPlan, w: Float, cam: Float): RectC {
    val s = 1000f / b[k * 4 + 3]
    val cx = w / 2f + cam + (b[k * 4] - cam) * s
    val half = b[k * 4 + 1] * s / 2f
    return RectC(cx - half, plan.horizon - (FLOOR + LIFT + b[k * 4 + 2]) * s, cx + half, plan.horizon - (FLOOR + LIFT) * s)
}

/** The game under a finger at [x], [y], or -1. The open capsule stands in front, so it answers first. */
internal fun GlassRack.hit(x: Float, y: Float, plan: GlassPlan, w: Float, cam: Float, lean: Float): Int {
    val order = (0 until count).sortedByDescending { open[it] }
    for (k in order) {
        val r = onScreen(k, plan, w, cam)
        if (y < r.top - 6f || y > r.bottom + 6f) continue
        val at = x - lean * (r.bottom - y)
        if (at >= r.left - 4f && at <= r.right + 4f) return first + k
    }
    return -1
}

/**
 * AGSL: only constants and loop counters may index an array, so a capsule is handed on by value (b, m). Its size
 * limit counts every turn of every loop, so there is no loop over samples here: [GlassWall] lays passes over each other.
 * The atlases hold 4 x 4 icons; sharp, soft and glow are the same icons, each more blurred than the last.
 */
private const val GLASS = """
uniform float2 res; uniform float camX; uniform float lean; uniform float front; uniform float dir;
uniform float power; uniform float fromI; uniform float toI; uniform float horizon;
uniform float2 view; uniform float4 pic; uniform float4 mask; uniform float4 shade4;
uniform float2 jitter; uniform int count;
uniform float4 B[11];
uniform float2 M[11];
uniform float3 RED;
uniform shader sharp; uniform shader soft; uniform shader glow;

const float FLOOR = -205.0;
const float F = 1000.0;
const float R = 1000.0;
const float CZ = 500.0;
const float DEEP = 26.0;
const float LIFT = 9.0;
const float SOFT = 9.5;
const float3 LUMA = float3(.25, .65, .1);

float3 lin(float3 c) { return pow(max(c, float3(0.)), float3(2.2)); }
float2 slot(float i, float2 uv, float2 e) { return float2(mod(i, 4.), floor(i / 4.)) + clamp(uv, e, 1. - e); }
float3 art(float i, float2 uv) { return lin(float3(sharp.eval(slot(i, uv, float2(.004, .007)) * float2(320., 176.)).rgb)); }
float3 artSoft(float i, float2 uv) { return lin(float3(soft.eval(slot(i, uv, float2(.0065, .0115)) * float2(80., 44.)).rgb)); }
float3 artGlow(float i, float2 uv) { return lin(float3(glow.eval(slot(i, uv, float2(.0126, .023)) * float2(40., 22.)).rgb)); }
float hash(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }

// The colour the wall throws into the room at x.
float3 spill(float x, float v) {
  float2 uv = float2((x - pic.z) / pic.x + .5, v);
  float2 q = clamp(uv, .06, .94);
  return mix(artGlow(fromI, q), artGlow(toI, q), smoothstep(.1, .9, front)) * exp(-abs(uv.x - q.x) * 2.6) * smoothstep(.35, 1., power);
}

// u runs along the curve, h is the height over the floor, px one screen pixel in wall units.
float3 wall(float u, float h, float px, float rough) {
  float on = smoothstep(0., .4, power) * step(abs(u), smoothstep(0., .55, power) * 1100.);
  // The light line at the foot of the wall.
  float line = h - 13.;
  float wide = 1.1 + rough * 9.;
  float3 col = RED * on * (1.1 / wide * exp(-line * line / (wide * wide)) + .13 * exp(-abs(line) / 16.));
  if (h < 17.) return col + float3(.0035) * (1. - smoothstep(0., 17., h));

  const float cell = 2.7;
  float2 w = float2(u, h);
  float2 id = floor(w / cell);
  float2 c = (id + .5) * cell;
  float2 m = floor(id / 16.);
  float2 uv = float2((c.x - pic.z) / pic.x + .5, .5 - (c.y - pic.w) / pic.y);
  float across = clamp((u + h * lean) / 1300. + .5, 0., 1.);
  float d = (dir > 0. ? 1. - across : across) + (hash(m) - .5) * .13;
  float slotI = mix(fromI, toI, step(d, front));
  // No frame: towards its edge the picture breaks up into single lamps and is gone.
  float2 e = abs(uv - .5) * pic.xy - pic.xy * .5 + 110.;
  float edge = (length(max(e, 0.)) + min(max(e.x, e.y), 0.) - 110.) / 62. + 1.;
  float3 a = float3(0.);
  if (edge < 1.) {
    a = art(slotI, uv);
    if (rough > 0.) a = mix(a, artSoft(slotI, uv), clamp(rough * 1.6, 0., 1.));
    if (rough > .5) a = mix(a, artGlow(slotI, uv), clamp(rough * 1.4 - .7, 0., 1.));
    a *= 1. - smoothstep(0., 1., clamp(edge, 0., 1.) + (hash(id) - .5) * .55 * smoothstep(0., .3, edge) * (1. - rough));
  }
  // Outside the picture the wall idles in its colours.
  float2 q = clamp(uv, .05, .95);
  float away = length((uv - q) * float2(1.8, 1.));
  float3 g = artGlow(slotI, q);
  float busy = dot(g, LUMA);
  float3 air = g * exp(-away * 1.9) / (1. + 4. * busy);
  a *= 1. / (1. + 3.2 * busy);
  float3 lit = a * 2.5 + air * .42;

  // Fine-pitch lamps, faded to their average before they get smaller than the screen can show.
  float r = length(w - c) / cell;
  float aa = max(.09, px / cell * .75);
  float lum = clamp(dot(a, LUMA), 0., 1.);
  float rad = .34 + .12 * sqrt(lum);
  float lamp = 1. - smoothstep(rad - aa, rad + aa, r);
  float core = 1. - smoothstep(0., .34, r);
  float fine = (1. - smoothstep(.30, .62, px / cell)) * (1. - clamp(rough * 3., 0., 1.));
  float3 dots = lit * lamp * 1.45 + (lit * .5 + lum * .55) * core * lum;
  dots += float3(.0032) * (1. - smoothstep(.25, .45, r));
  col += mix(lit * .82, dots, fine) * smoothstep(0., .5, clamp(power * 1.7 - .55 - hash(m) * .35, 0., 1.));
  // Module joints: barely there.
  float2 j = cell * 8. - abs(fract(w / (cell * 16.)) - .5) * cell * 16.;
  col *= 1. - .30 * (1. - smoothstep(0., .5 + px, min(j.x, j.y))) * (1. - rough);
  // Halation in the cover glass.
  col += air * .20 * smoothstep(.35, 1., power);
  float moving = step(-.04, front) * step(front, 1.12);
  return col + RED * moving * exp(-abs(d - front) * 60.) * .9 * mix(1., lamp, fine);
}

// Outline of a slab seen from the front: a capsule that opens into a wide soft lens. Below 0 is inside.
float outline(float2 q, float4 b, float o) {
  float r = min(min(b.y, b.z) * .5, mix(40., 30., o));
  float2 k = abs(q) - float2(b.y, b.z) * .5 + r;
  return length(max(k, 0.)) + min(max(k.x, k.y), 0.) - r;
}
float3 local(float3 p, float4 b) {
  p.x -= lean * (p.y - FLOOR);
  return p - float3(b.x, FLOOR + LIFT + b.z * .5, b.w + DEEP * .5);
}
float body(float3 p, float4 b, float o) {
  float3 q = local(p, b);
  float2 w = float2(outline(q.xy, b, o) + SOFT, abs(q.z) - DEEP * .5 + SOFT);
  return min(max(w.x, w.y), 0.) + length(max(w, 0.)) - SOFT;
}

// They stand apart, so along any ray only the nearest two boxes matter: the second for a ray that slips past the
// rounded corner of the first.
bool capsules(float3 o, float3 d, float far, out float t, out float3 n, out float4 hb, out float2 hm) {
  t = far; n = float3(0.); hb = float4(0.); hm = float2(0.);
  float3 so = o;
  float3 sd = d;
  so.x -= lean * (o.y - FLOOR);
  sd.x -= lean * d.y;
  float3 inv = (step(float3(0.), sd) * 2. - 1.) / (abs(sd) + 1e-6);
  float2 near1 = float2(far); // where the ray enters and leaves
  float2 near2 = float2(far);
  float4 b1 = float4(0.);
  float4 b2 = float4(0.);
  float2 m1 = float2(0.);
  float2 m2 = float2(0.);
  for (int i = 0; i < 11; i++) {
    if (i >= count) break;
    float4 b = B[i];
    float3 t0 = (float3(b.x - b.y * .5, FLOOR + LIFT, b.w) - so) * inv;
    float3 t1 = (float3(b.x + b.y * .5, FLOOR + LIFT + b.z, b.w + DEEP) - so) * inv;
    float3 a = min(t0, t1);
    float3 z = max(t0, t1);
    float2 r = float2(max(max(max(a.x, a.y), a.z), 1e-3), min(min(z.x, z.y), min(z.z, far)));
    if (r.x < r.y) {
      if (r.x < near1.x) { near2 = near1; b2 = b1; m2 = m1; near1 = r; b1 = b; m1 = M[i]; }
      else if (r.x < near2.x) { near2 = r; b2 = b; m2 = M[i]; }
    }
  }
  if (near1.x >= far) return false;
  float len = length(d);
  float found = 0.;
  for (int c = 0; c < 2; c++) {
    if (near1.x >= far) break;
    float o1 = clamp(m1.y, 0., 1.);
    float s = near1.x;
    for (int k = 0; k < 24; k++) {
      float r = body(o + d * s, b1, o1);
      if (r < .06) { found = 1.; break; }
      s += r * .95 / len;
      if (s > near1.y) break;
    }
    if (found > .5) { t = s; hb = b1; hm = float2(m1.x, o1); break; }
    near1 = near2; b1 = b2; m1 = m2; near2 = float2(far);
  }
  if (found < .5) return false;
  float3 p = o + d * t;
  float2 e = float2(.35, -.35);
  n = normalize(e.xyy * body(p + e.xyy, hb, hm.y) + e.yyx * body(p + e.yyx, hb, hm.y) + e.yxy * body(p + e.yxy, hb, hm.y) + e.xxx * body(p + e.xxx, hb, hm.y));
  return true;
}
// What polished glass sees: a long soft light overhead, a dim one to the left, the wall behind.
float3 studio(float3 r, float3 p) {
  float3 c = float3(1.5, 1.52, 1.6) * smoothstep(.45, .80, r.y) * (1. - smoothstep(.93, 1., r.y));
  c += float3(.34, .35, .38) * smoothstep(.50, .85, -r.x);
  c += spill(p.x * 1.35 + r.x * 160., .6) * 1.6 * smoothstep(-.35, .6, r.z);
  return c + float3(.010);
}

float3 glass(float3 p, float3 n, float3 rd, float4 b, float2 m, float px, float rough) {
  float o = m.y;
  float lights = smoothstep(.5, 1., power);
  float3 q = local(p, b);
  float3 v = normalize(rd);
  float inside = -outline(q.xy, b, o);
  float face = clamp(-n.z, 0., 1.);
  // The art lies under the glass: the curved edge bends it.
  float2 s = q.xy - n.xy * mix(5., 9., o) * (1. - face);
  float2 uv = float2(.5 + s.x / (b.z * 320. / 176.), .5 - s.y / b.z);
  float3 a = art(m.x, uv);
  if (rough > 0.) a = mix(a, artSoft(m.x, uv), clamp(rough * 2., 0., 1.));
  a = mix(mix(float3(dot(a, LUMA)), a, .72) * .40, a * 1.45, o);
  a *= mix(.45 + .55 * smoothstep(-.5, .5, q.y / b.z), 1., o);
  a *= mix(.25, 1., smoothstep(0., 9., inside)) * smoothstep(.05, .8, face);

  float ndv = clamp(-dot(v, n), 0., 1.);
  float fres = .045 + .955 * pow(1. - ndv, 4.);
  float3 col = a * lights + studio(reflect(v, n), p) * fres * mix(.75, 1.1, o) * smoothstep(.3, .9, power);
  // The wall's light comes through the glass and gathers in its edge.
  col += spill(p.x * 1.35, .7) * pow(1. - face, 1.4) * .55;
  // A breath of light over the face.
  col += float3(.010, .0105, .012) * (1. - smoothstep(-.2, .75, length(float2(q.x / b.y + .5, q.y / b.z - .6)))) * face;
  // The selection: one line of light running inside the edge.
  float l = (inside - 4.6) / (.62 + px * .35);
  return col + RED * o * lights * (rough > 0. ? .5 : 1.) * (2.0 * exp(-l * l) + .20 * exp(-abs(inside - 4.6) / 4.));
}

// x: the distance to the wall, y: where along its curve.
float2 toWall(float3 o, float3 d) {
  float A = d.x * d.x + d.z * d.z;
  float K = o.x * d.x + (o.z - CZ) * d.z;
  float C = o.x * o.x + (o.z - CZ) * (o.z - CZ) - R * R;
  float t = (-K + sqrt(max(K * K - A * C, 0.))) / A;
  return float2(t, R * asin(clamp((o.x + d.x * t) / R, -1., 1.)));
}

float3 scene(float2 p) {
  float3 o = float3(camX, 0., 0.);
  float3 d = float3((p.x - view.x * .5 - camX) / F, (horizon - p.y) / F, 1.);
  float dp = view.x / res.x;
  float t;
  float3 n;
  float4 b;
  float2 m;
  float2 w = toWall(o, d);
  float tf = d.y < 0. ? FLOOR / d.y : 1e6;
  // The tallest capsule ends well below the eye: above that line there is only wall.
  if (d.y < -.06 && capsules(o, d, min(w.x, tf), t, n, b, m)) return glass(o + d * t, n, d, b, m, dp * t / F, 0.);
  if (w.x < tf) return wall(w.y, o.y + d.y * w.x - FLOOR, dp * w.x / F, 0.);

  // Polished black stone.
  float3 q = o + d * tf;
  float3 r = float3(d.x, -d.y, d.z);
  float2 grain = float2(hash(floor(q.xz * 1.5)), hash(floor(q.xz * 1.5) + 7.)) - .5;
  r.x += grain.x * .004;
  r.y += grain.y * .006;
  float fres = .06 + .94 * pow(1. + d.y / length(d), 5.);
  fres = min(fres * 1.25, .75);
  float3 col;
  if (capsules(q + float3(0., .01, 0.), r, 1e6, t, n, b, m)) {
    float h = q.y + r.y * t - FLOOR;
    col = glass(q + r * t, n, r, b, m, dp * tf / F, .12 + h / 90.) * exp(-h / 75.) * 1.15;
  } else {
    w = toWall(q, r);
    float h = r.y * w.x;
    col = wall(w.y, h, dp * tf / F, clamp(.10 + h / 210., 0., 1.)) * exp(-h / 330.);
  }
  return col * fres + float3(.0016, .0016, .0019) + spill(q.x, .8) * .035;
}

float3 film(float3 x) { return clamp((x * (2.51 * x + .03)) / (x * (2.43 * x + .59) + .14), 0., 1.); }

half4 main(float2 f) {
  float2 p = (f + jitter) * view.x / res.x;
  float3 s = scene(p);
  s *= mix(.16, 1., smoothstep(shade4.x, shade4.y, p.y));
  s *= 1. - .90 * smoothstep(shade4.z, shade4.w, p.y);
  s *= mix(.20, 1., smoothstep(mask.x, mask.y, p.x + 260. * smoothstep(mask.z, mask.w, p.y)));
  float3 col = pow(film(s * 1.15), float3(1. / 2.2));
  return half4(half3(col + (hash(f * .37 + jitter) - .5) / 200.), 1.);
}"""

/** The icons on the capsules and the wall, in three sheets of 4 x 4: as they are, soft, and as a glow. */
private class GlassArt {
    private val sheets = listOf(320 to 176, 80 to 44, 40 to 22).map { (w, h) -> Bitmap.createBitmap(w * 4, h * 4, Bitmap.Config.ARGB_8888) }
    private val slots = LinkedHashMap<String, Int>(32, .75f, true) // least recently used first
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    var shaders = shaders()
        private set

    fun has(key: String) = slots.containsKey(key)

    /** A game without its icon in the sheets yet shows the black slot 15, which is never given out. */
    fun slot(key: String?): Float = (key?.let { slots[it] } ?: EMPTY).toFloat()

    /** Several at once, then one new set of shaders: a shader keeps a copy of its sheet. */
    fun put(icons: List<Pair<String, Bitmap>>, keep: Set<String>) {
        for ((key, icon) in icons) {
            val i = slots[key] ?: (0 until EMPTY).firstOrNull { it !in slots.values } ?: run {
                val old = slots.keys.firstOrNull { it !in keep } ?: return@run null
                slots.remove(old)
            } ?: continue
            slots[key] = i
            sheets.forEachIndexed { level, sheet ->
                val w = sheet.width / 4
                val h = sheet.height / 4
                var pic = icon
                // Halved step by step, so nothing is skipped on the way down.
                while (pic.width >= w * 2) pic = Bitmap.createScaledBitmap(pic, pic.width / 2, pic.height / 2, true)
                if (level > 0) pic = blurred(pic, if (level == 1) 1.25f else 3.25f)
                Canvas(sheet).drawBitmap(pic, null, Rect(i % 4 * w, i / 4 * h, (i % 4 + 1) * w, (i / 4 + 1) * h), paint)
            }
        }
        shaders = shaders()
    }

    private fun shaders() = sheets.map { s ->
        BitmapShader(s, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }

    /** A gaussian, both ways; past the edge it is black. */
    private fun blurred(src: Bitmap, sigma: Float): Bitmap {
        val w = src.width
        val h = src.height
        var px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        val reach = (sigma * 2.5f).roundToInt()
        val weights = FloatArray(reach * 2 + 1) { exp(-(it - reach) * (it - reach) / (2 * sigma * sigma)) }
        val sum = weights.sum()
        for (across in listOf(true, false)) {
            val out = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var r = 0f; var g = 0f; var b = 0f
                for (k in -reach..reach) {
                    val xx = if (across) x + k else x
                    val yy = if (across) y else y + k
                    if (xx !in 0 until w || yy !in 0 until h) continue
                    val c = px[yy * w + xx]
                    val f = weights[k + reach]
                    r += (c shr 16 and 255) * f; g += (c shr 8 and 255) * f; b += (c and 255) * f
                }
                out[y * w + x] = (255 shl 24) or ((r / sum).roundToInt() shl 16) or ((g / sum).roundToInt() shl 8) or (b / sum).roundToInt()
            }
            px = out
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private companion object { const val EMPTY = 15 }
}

private val GameInfo.key get() = uri.toString()

/** A game's icon cut to 320 x 176, or a dark plate with its name. */
private suspend fun iconOf(context: Context, game: GameInfo): Bitmap {
    val art = game.discIconFile ?: game.coverModel
    val pic = art?.let {
        val request = ImageRequest.Builder(context).data(it).allowHardware(false).size(640, 640).build()
        ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
    }
    val out = Bitmap.createBitmap(320, 176, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(android.graphics.Color.BLACK)
    if (pic != null) {
        val k = max(320f / pic.width, 176f / pic.height)
        val w = pic.width * k
        val h = pic.height * k
        canvas.drawBitmap(pic, null, RectF((320 - w) / 2, (176 - h) / 2, (320 + w) / 2, (176 + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, 176f, 0xFF3A3A42.toInt(), 0xFF101013.toInt(), Shader.TileMode.CLAMP) })
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 30f
            typeface = runCatching { ResourcesCompat.getFont(context, com.armsx2.R.font.russo_one) }.getOrNull()
        }
        val name = game.displayTitle(false)
        val text = StaticLayout.Builder.obtain(name, 0, name.length, ink, 280).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(4)
            .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        canvas.translate(20f, (176 - text.height) / 2f)
        text.draw(canvas)
    }
    return out
}

/** Everything that moves in the room. [frame] changes when it has to be drawn again. */
@RequiresApi(33)
internal class GlassRoom {
    private class Spring(var x: Float = 0f, var v: Float = 0f) {
        /** True while it still moves. */
        fun step(goal: Float, k: Float, c: Float, dt: Float): Boolean {
            repeat(2) { v += ((goal - x) * k - v * c) * dt / 2; x += v * dt / 2 }
            if (abs(goal - x) + abs(v) * .05f > .0008f * max(1f, abs(goal))) return true
            x = goal; v = 0f
            return false
        }
    }

    private class Tween(val a: Float, val b: Float, val ms: Float, val eased: Boolean, val set: (Float) -> Unit) {
        var t = 0f
        fun step(dt: Float): Boolean {
            t += dt * 1000f
            val k = min(1f, t / ms)
            set(a + (b - a) * if (!eased) k else if (k < .5f) 4 * k * k * k else 1 - (2 - 2 * k).let { it * it * it } / 2)
            return k < 1f
        }
    }

    private val art = GlassArt()
    private val shader = RuntimeShader(GLASS)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val tweens = HashMap<String, Tween>()
    private var springs = emptyList<Spring>()
    private val camera = Spring()
    private var games = emptyList<GameInfo>()
    private var at = 0
    private var section: CabinetSection? = null
    private var from: String? = null
    private var to: String? = null
    private var dir = 1
    private var front = 1.2f
    private var power = 1f
    private var hueAt = 1f
    private var hueFrom = RED.light
    private var hueTo = RED.light
    private var pull = 0f

    var frame by mutableIntStateOf(0)
        private set
    var moving by mutableStateOf(false)
        private set
    /** How much of the full resolution a moving picture gets; goes down on a device that cannot keep up. */
    var detail by mutableFloatStateOf(.65f)
        private set

    val cam get() = camera.x
    val lean get() = section?.lean ?: 0f
    fun rack(plan: GlassPlan, w: Float) = glassRack(plan, w, lean, FloatArray(springs.size) { springs[it].x }, pull)

    private fun hue() = FloatArray(3) { hueFrom[it] + (hueTo[it] - hueFrom[it]) * hueAt }
    private fun tween(name: String, a: Float, b: Float, ms: Float, eased: Boolean = true, set: (Float) -> Unit) {
        set(a)
        tweens[name] = Tween(a, b, ms, eased, set)
    }

    fun aim(newSection: CabinetSection, newGames: List<GameInfo>, index: Int, way: Int, still: Boolean) {
        val first = section == null
        val turned = section != newSection
        if (turned) {
            hueFrom = if (first) newSection.hue.light else hue()
            hueTo = newSection.hue.light
            if (!first) tween("hue", 0f, 1f, 620f) { hueAt = it }
        }
        if (turned || newGames.size != games.size) springs = List(newGames.size) { Spring(if (first && it == index) 1f else 0f) }
        section = newSection
        games = newGames
        at = index
        val key = newGames.getOrNull(index)?.key
        if (key != to) {
            from = to ?: key
            to = key
            dir = way
            if (!first) tween("front", -.08f, 1.15f, 680f) { front = it }
        }
        if (first) {
            camera.x = goal()
            // Once per start of the app the room comes up: the line, the wall, the glass.
            if (!lit && !still) tween("power", 0f, 1f, 1900f, eased = false) { power = it }
            lit = true
        }
        if (still) {
            tweens.clear()
            front = 1.2f; hueAt = 1f; power = 1f
            springs.forEachIndexed { i, s -> s.x = if (i == at) 1f else 0f; s.v = 0f }
            camera.x = goal(); camera.v = 0f
        }
        wake.trySend(Unit)
    }

    fun pulled(px: Float) {
        if (px == pull) return
        pull = px
        wake.trySend(Unit)
    }

    private fun goal() = (at / max(1f, games.size - 1f) - .5f) * 150f

    /** Loads what the rack shows now and will show next. */
    suspend fun load(context: Context) = coroutineScope {
        val half = GLASS_MAX / 2 + 2
        val start = (at - half).coerceIn(0, max(0, games.size - GLASS_MAX - 2))
        val near = games.subList(start, min(games.size, start + GLASS_MAX + 2))
        val keep = near.map { it.key }.toSet() + setOfNotNull(from, to)
        // The selection first, alone: it is what the wall shows.
        for (batch in listOf(listOfNotNull(games.getOrNull(at)), near)) {
            val missing = batch.filterNot { art.has(it.key) }
            if (missing.isEmpty()) continue
            art.put(missing.map { g -> async { g.key to iconOf(context, g) } }.awaitAll(), keep)
            frame++
        }
    }

    /** Runs for as long as the room is on screen; between movements it sleeps. */
    suspend fun run() {
        while (true) {
            wake.receive()
            var last = withFrameNanos { it }
            var slow = 0f
            var frames = 0
            var busy = true
            while (busy) {
                var gone = 0f
                withFrameNanos { now ->
                    gone = (now - last) / 1e9f
                    last = now
                    busy = step(min(.033f, gone))
                    moving = busy
                    frame++
                }
                // The first frames also pay for loading and the switch of size.
                if (++frames > 4) slow += ((if (gone > .021f) 1f else 0f) - slow) * .12f
                if (slow > .6f && detail > .4f) { detail -= .1f; slow = 0f }
            }
        }
    }

    private fun step(dt: Float): Boolean {
        var busy = wake.tryReceive().isSuccess
        springs.forEachIndexed { i, s -> busy = s.step(if (i == at) 1f else 0f, 210f, 25f, dt) || busy }
        busy = camera.step(goal(), 60f, 14f, dt) || busy
        val it = tweens.values.iterator()
        while (it.hasNext()) if (it.next().step(dt)) busy = true else it.remove()
        return busy
    }

    /** [jitter]: how far off the middle of a pixel this pass looks. */
    fun brush(plan: GlassPlan, w: Float, pxW: Float, pxH: Float, jitter: Offset = Offset.Zero): ShaderBrush {
        val r = rack(plan, w)
        val m = FloatArray(GLASS_MAX * 2)
        for (k in 0 until r.count) {
            m[k * 2] = art.slot(games.getOrNull(r.first + k)?.key)
            m[k * 2 + 1] = r.open[k]
        }
        with(shader) {
            setFloatUniform("res", pxW, pxH)
            setFloatUniform("view", w, plan.height)
            setFloatUniform("camX", cam)
            setFloatUniform("lean", lean)
            setFloatUniform("front", front)
            setFloatUniform("dir", if (dir >= 0) 1f else -1f)
            setFloatUniform("power", power)
            setFloatUniform("fromI", art.slot(from))
            setFloatUniform("toI", art.slot(to))
            setFloatUniform("horizon", plan.horizon)
            setFloatUniform("pic", plan.pic)
            setFloatUniform("mask", plan.mask)
            setFloatUniform("shade4", plan.shade)
            setFloatUniform("jitter", jitter.x, jitter.y)
            setIntUniform("count", r.count)
            setFloatUniform("B", r.b)
            setFloatUniform("M", m)
            setFloatUniform("RED", hue())
            setInputShader("sharp", art.shaders[0])
            setInputShader("soft", art.shaders[1])
            setInputShader("glow", art.shaders[2])
        }
        return ShaderBrush(shader)
    }

    companion object {
        /** The room has come up once since the app started. */
        private var lit = false
    }
}

/** For the PC previews, and for a player who has animations turned off. */
internal var glassStill = false

@RequiresApi(33)
@Composable
internal fun rememberGlassRoom(section: CabinetSection, games: List<GameInfo>, index: Int, dir: Int, pull: Animatable<Float, AnimationVector1D>, pxPerUnit: Float): GlassRoom {
    val context = LocalContext.current
    val room = remember { GlassRoom() }
    val still = glassStill || !android.animation.ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(room, section, games, index) {
        room.aim(section, games, index, dir, still)
        room.load(context)
    }
    LaunchedEffect(room) { room.run() }
    LaunchedEffect(room, pull, pxPerUnit) { snapshotFlow { pull.value }.collect { room.pulled(it / pxPerUnit) } }
    return room
}

/**
 * The room on the whole of its box. It has a layer of its own: that is kept while the texts over it change, and it
 * can be smaller than the box, which is how a moving picture is drawn in less detail.
 */
@RequiresApi(33)
@Composable
internal fun GlassWall(room: GlassRoom, plan: GlassPlan, modifier: Modifier = Modifier) {
    val k = if (room.moving) room.detail else 1f
    Box(modifier) {
        Box(
            Modifier
                .layout { inner, c ->
                    val w = (c.maxWidth * k).roundToInt().coerceAtLeast(1)
                    val h = (c.maxHeight * k).roundToInt().coerceAtLeast(1)
                    val p = inner.measure(Constraints.fixed(w, h))
                    layout(c.maxWidth, c.maxHeight) {
                        p.placeWithLayer(0, 0) {
                            compositingStrategy = CompositingStrategy.Offscreen
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = c.maxWidth / w.toFloat()
                            scaleY = c.maxHeight / h.toFloat()
                        }
                    }
                }
                .drawBehind {
                    room.frame
                    val w = plan.height * size.width / size.height
                    if (room.moving) drawRect(room.brush(plan, w, size.width, size.height))
                    // At rest four passes, each a little beside the other, make one smooth picture.
                    else PASSES.forEachIndexed { i, off -> drawRect(room.brush(plan, w, size.width, size.height, off), alpha = 1f / (i + 1)) }
                },
        )
        Glint(room, plan)
    }
}

private val PASSES = listOf(Offset(-.375f, -.125f), Offset(.125f, -.375f), Offset(.375f, .125f), Offset(-.125f, .375f))

/** Now and then a light runs over the open capsule. Drawn on top, so the room itself stays the picture it is. */
@RequiresApi(33)
@Composable
private fun Glint(room: GlassRoom, plan: GlassPlan) {
    var at by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(room.moving) {
        at = -1f
        if (room.moving || glassStill || !android.animation.ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        while (true) {
            delay(6_000)
            val start = withFrameNanos { it }
            while (at < 1.4f) withFrameNanos { at = -.3f + (it - start) / 1.5e9f * 1.7f }
            at = -1f
        }
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            if (at < -.5f) return@drawBehind
            val u = size.height / plan.height
            val w = size.width / u
            val rack = room.rack(plan, w)
            val k = (0 until rack.count).maxByOrNull { rack.open[it] } ?: return@drawBehind
            val r = rack.onScreen(k, plan, w, room.cam).let { RectC(it.left * u, it.top * u, it.right * u, it.bottom * u) }.deflate(6f * u)
            val shape = Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(26f * u)))
                // The slant, about the foot of the capsule.
                transform(Matrix().apply { values[Matrix.SkewX] = -room.lean; values[Matrix.TranslateX] = room.lean * r.bottom })
            }
            val span = (r.width + r.height * .5f)
            val x = r.left + at * span
            clipPath(shape) {
                val light = Color.White
                drawRect(
                    Brush.linearGradient(
                        0f to light.copy(alpha = 0f), .3f to light.copy(alpha = .05f), .5f to light.copy(alpha = .16f), .7f to light.copy(alpha = .05f), 1f to light.copy(alpha = 0f),
                        start = Offset(x - span * .13f, r.top), end = Offset(x + span * .10f, r.top + span * .11f),
                    ),
                )
            }
        },
    )
}

/** Rounds the corners of the letters drawn under it, in step with their size: blurred, then cut sharp again. */
@RequiresApi(33)
internal fun roundedLetters(fontPx: Float): androidx.compose.ui.graphics.RenderEffect {
    val cut = RuntimeShader("uniform shader ink; half4 main(float2 p) { half a = half(clamp(ink.eval(p).a * 9.0 - 4.0, 0.0, 1.0)); return half4(a); }")
    val blur = (fontPx * .021f * 1.7f).coerceAtLeast(.6f)
    return RenderEffect.createChainEffect(
        RenderEffect.createRuntimeShaderEffect(cut, "ink"),
        RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL),
    ).asComposeRenderEffect()
}
