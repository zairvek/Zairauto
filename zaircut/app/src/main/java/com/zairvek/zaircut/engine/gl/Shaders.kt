package com.zairvek.zaircut.engine.gl

import com.zairvek.zaircut.core.catalog.Effects

/** Código GLSL (ES 1.00) de ZairCut. Las mismas fuentes se usan en vista previa y exportación. */
object Shaders {
    const val VERTEX_FULL = """
attribute vec2 aPos;
varying vec2 vTexCoord;
void main() {
  gl_Position = vec4(aPos, 0.0, 1.0);
  vTexCoord = aPos * 0.5 + 0.5;
}
"""

    /** Vértices de un elemento gráfico: cuadrado unidad transformado por uQuad (px y-abajo → NDC). */
    const val VERTEX_ITEM = """
attribute vec2 aPos;
uniform mat3 uQuad;
uniform vec2 uOutSize;
varying vec2 vTexCoord;
varying vec2 vScreen;
void main() {
  vec2 unit = aPos * 0.5 + 0.5;            // 0..1
  vec3 p = uQuad * vec3(unit, 1.0);        // píxeles del lienzo, y hacia abajo
  vec2 ndc = vec2(p.x / uOutSize.x * 2.0 - 1.0, 1.0 - p.y / uOutSize.y * 2.0);
  gl_Position = vec4(ndc, 0.0, 1.0);
  vTexCoord = unit;                         // y hacia abajo (bitmap)
  vScreen = vec2(p.x / uOutSize.x, 1.0 - p.y / uOutSize.y); // coordenadas GL del lienzo
}
"""

    private fun fxDefines(): String = Effects.all.mapIndexed { i, e -> "#define FX_${e.id.uppercase()} ${i}.0" }.joinToString("\n")

    private const val COMMON = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
bool isFx(float id, float k) { return abs(id - k) < 0.5; }
"""

    /** Funciones opcionales del shader de clip. Cada clip compila solo las que usa (ver [ClipFeatures]). */
    val CLIP_FEATURES = listOf("F_FX", "F_TRANS", "F_MASK", "F_CHROMA", "F_LUT", "F_DETAIL", "F_REGIONS", "F_CUT", "F_FACE", "F_BG")

    /** Relleno transparente de los huecos de las superposiciones. */
    val TRANSPARENT_FRAGMENT = COMMON + """
varying vec2 vTexCoord;
void main() { gl_FragColor = vec4(0.0); }
"""

    /**
     * Programa de clip: coloca el fotograma en el lienzo y aplica el procesamiento.
     * [features] activa los bloques opcionales; sin ellos el shader es mucho más corto y compila rápido.
     */
    fun clipFragment(features: Set<String> = CLIP_FEATURES.toSet()): String =
        COMMON + features.filter { it in CLIP_FEATURES || it.startsWith("USE_FX_") }.sorted().joinToString("") { "#define $it 1\n" } + fxDefines() + """
varying vec2 vTexCoord;
uniform sampler2D uTex;
uniform vec2 uInSize;
uniform vec2 uOutSize;
uniform mat3 uInvXf;      // píxel del lienzo (y abajo) -> uv del fotograma antes del recorte
uniform mat3 uFillXf;     // píxel del lienzo -> uv para el fondo desenfocado
uniform vec4 uCrop;       // l, t, r, b
uniform float uMode;      // 0 clip, 1 relleno transparente, 2 capa de ajuste (sin transformar)
uniform float uBgMode;    // 0 transparente, 1 color, 2 desenfoque, 3 imagen
uniform vec4 uBgColor;
uniform float uBgBlur;
uniform sampler2D uBgTex;
uniform mat3 uBgImgXf;
uniform float uOpacity;
// máscara
uniform float uMaskShape;
uniform vec4 uMaskRect;
uniform float uMaskRot;
uniform float uMaskFeather;
uniform float uMaskInvert;
uniform float uMaskRound;
uniform sampler2D uMaskTex;
uniform float uAspect;    // ancho/alto del fotograma recortado
// chroma
uniform float uChromaOn;
uniform vec3 uKey;
uniform float uChromaStrength;
uniform float uChromaSoft;
uniform float uChromaSpill;
// color
uniform float uLutOn;
uniform sampler2D uLut;
uniform float uLutSize;
uniform float uLutMix;
uniform float uSharpen;
uniform float uVignette;
uniform float uGrain;
uniform float uTime;
// efectos (hasta 4)
uniform float uFx[4];
uniform float uFxI[4];
uniform float uFxS[4];
// transición y animación
uniform float uTrFade;
uniform vec4 uTrFadeColor;
uniform float uTrBlur;
uniform float uTrPix;
uniform float uTrRgb;
uniform float uTrIris;
uniform float uTrWipe;
// regiones de mosaico / desenfoque
uniform vec4 uReg0;
uniform vec4 uReg1;
uniform vec3 uRegP0;   // tipo (0 nada, 1 mosaico, 2 desenfoque), intensidad, elipse
uniform vec3 uRegP1;
// recorte por segmentación
uniform float uCutOn;
uniform sampler2D uCutTex;
uniform float uCutInvert;
// retoque
uniform float uFaceOn;
uniform vec4 uFace;      // cx, cy, w, h (uv del fotograma original)
uniform vec4 uEyes;      // ojo izq x,y, ojo der x,y
uniform vec4 uMouth;     // cx, cy, w, h
uniform float uSmooth;
uniform float uWhiten;
uniform float uBrightEyes;
uniform float uEnlarge;
uniform float uSlim;
uniform float uNoseSlim;
uniform float uMouthScale;
uniform float uBrowLift;

vec4 texAt(vec2 uvDown) { return texture2D(uTex, vec2(uvDown.x, 1.0 - uvDown.y)); }

#if defined(F_TRANS) || defined(F_FX) || defined(F_FACE) || defined(F_REGIONS)
vec4 blurAt(vec2 uv, float r) {
  if (r <= 0.0001) return texAt(uv);
  vec4 acc = texAt(uv) * 0.2;
  float wsum = 0.2;
  for (int i = 0; i < 12; i++) {
    float a = float(i) * 0.5236 + 0.3;
    float rr = r * (0.5 + 0.5 * mod(float(i), 2.0));
    vec2 o = vec2(cos(a), sin(a)) * rr * vec2(1.0, uAspect);
    acc += texAt(uv + o) * 0.0667;
    wsum += 0.0667;
  }
  return acc / wsum;
}
#endif

#ifdef F_LUT
vec3 lut(vec3 c) {
  float n = uLutSize;
  vec3 s = clamp(c, 0.0, 1.0) * (n - 1.0);
  float b0 = floor(s.b);
  float b1 = min(b0 + 1.0, n - 1.0);
  float f = s.b - b0;
  vec2 uv0 = vec2((b0 * n + s.r + 0.5) / (n * n), (s.g + 0.5) / n);
  vec2 uv1 = vec2((b1 * n + s.r + 0.5) / (n * n), (s.g + 0.5) / n);
  return mix(texture2D(uLut, uv0).rgb, texture2D(uLut, uv1).rgb, f);
}
#endif

#if defined(F_MASK) || defined(F_FX)
float sdHeart(vec2 p) {
  p.x = abs(p.x);
  p.y = -p.y + 0.6;
  if (p.y + p.x > 1.0) return sqrt(dot(p - vec2(0.25, 0.75), p - vec2(0.25, 0.75))) - sqrt(2.0) / 4.0;
  vec2 a = p - vec2(0.0, 1.0);
  vec2 b = p - 0.5 * max(p.x + p.y, 0.0);
  return sqrt(min(dot(a, a), dot(b, b))) * sign(p.x - p.y);
}
#endif

#ifdef F_MASK
float sdStar(vec2 p, float r) {
  // estrella de 5 puntas (aprox. por sectores)
  float an = 3.14159265 / 5.0;
  float a = atan(p.x, p.y);
  float bn = mod(a, 2.0 * an) - an;
  vec2 q = length(p) * vec2(cos(bn), abs(sin(bn)));
  vec2 m = vec2(cos(an), sin(an)) * r;
  vec2 k = vec2(r * 0.45, 0.0);
  vec2 e = m - k;
  vec2 w = q - k;
  float h = clamp(dot(w, e) / dot(e, e), 0.0, 1.0);
  return length(w - e * h) * sign(e.y * w.x - e.x * w.y) * -1.0;
}

float maskAlpha(vec2 uv) {
  if (uMaskShape < -0.5) return 1.0;
  float a;
  if (uMaskShape > 5.5) {
    a = texture2D(uMaskTex, uv).r;
  } else {
    vec2 p = uv - uMaskRect.xy;
    p.x *= uAspect;
    float cs = cos(-uMaskRot), sn = sin(-uMaskRot);
    p = vec2(cs * p.x - sn * p.y, sn * p.x + cs * p.y);
    vec2 hs = vec2(uMaskRect.z * uAspect, uMaskRect.w) * 0.5;
    float d;
    float feather = max(uMaskFeather * 0.25, 0.0005);
    if (uMaskShape < 0.5) {
      float r = uMaskRound * min(hs.x, hs.y);
      vec2 q = abs(p) - hs + r;
      d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    } else if (uMaskShape < 1.5) {
      d = (length(p / hs) - 1.0) * min(hs.x, hs.y);
    } else if (uMaskShape < 2.5) {
      d = p.y;
    } else if (uMaskShape < 3.5) {
      d = abs(p.y) - hs.y;
    } else if (uMaskShape < 4.5) {
      d = sdHeart(p / (hs.y * 1.6)) * hs.y;
    } else {
      d = sdStar(p, hs.y);
    }
    a = 1.0 - smoothstep(-feather, feather, d);
  }
  return uMaskInvert > 0.5 ? 1.0 - a : a;
}
#endif

#ifdef F_CHROMA
vec2 chromaCbCr(vec3 c) { return vec2(-0.169 * c.r - 0.331 * c.g + 0.5 * c.b, 0.5 * c.r - 0.419 * c.g - 0.081 * c.b); }
#endif

#ifdef F_FX
vec2 coordFx(vec2 uv, float id, float k, float sp) {
  vec2 c = uv - 0.5;
  float t = uTime * (0.5 + sp * 2.0);
#if defined(USE_FX_MIRROR)
  if (isFx(id, FX_MIRROR)) { uv.x = uv.x < 0.5 ? uv.x : 1.0 - uv.x; if (k > 0.66) uv.y = uv.y < 0.5 ? uv.y : 1.0 - uv.y; }
#endif
#if defined(USE_FX_KALEIDO)
  if (isFx(id, FX_KALEIDO)) {
    float seg = 3.0 + floor(k * 6.0);
    float a = atan(c.y, c.x) + t * 0.3;
    float r = length(c);
    float s = 6.28318 / seg;
    a = abs(mod(a, s) - s * 0.5);
    uv = vec2(cos(a), sin(a)) * r + 0.5;
  }
#endif
#if defined(USE_FX_FISHEYE)
  if (isFx(id, FX_FISHEYE)) { float r = length(c); uv = 0.5 + c * (1.0 + k * 1.2 * r * r) / (1.0 + k * 0.6); }
#endif
#if defined(USE_FX_SWIRL)
  if (isFx(id, FX_SWIRL)) { float r = length(c); float a = k * 4.0 * max(0.0, 0.5 - r); float cs = cos(a), sn = sin(a); uv = 0.5 + vec2(cs * c.x - sn * c.y, sn * c.x + cs * c.y); }
#endif
#if defined(USE_FX_WAVE)
  if (isFx(id, FX_WAVE)) { uv.x += sin(uv.y * 20.0 + t * 4.0) * 0.015 * k; uv.y += cos(uv.x * 16.0 + t * 3.0) * 0.01 * k; }
#endif
#if defined(USE_FX_SHAKE)
  if (isFx(id, FX_SHAKE)) { float n = floor(t * 18.0); uv += (vec2(hash(vec2(n, 1.3)), hash(vec2(n, 7.1))) - 0.5) * 0.04 * k; }
#endif
#if defined(USE_FX_ZOOM_PULSE)
  if (isFx(id, FX_ZOOM_PULSE)) { float z = 1.0 - k * 0.12 * abs(sin(t * 3.14159)); uv = 0.5 + c * z; }
#endif
#if defined(USE_FX_GLITCH)
  if (isFx(id, FX_GLITCH)) {
    float n = floor(t * 12.0);
    float band = floor(uv.y * 24.0);
    float r = hash(vec2(band, n));
    if (r > 1.0 - k * 0.35) uv.x += (hash(vec2(n, band + 3.0)) - 0.5) * 0.12 * k;
  }
#endif
  return uv;
}

vec3 colorFx(vec3 col, vec2 uv, vec2 src, float id, float k, float sp) {
  float t = uTime * (0.5 + sp * 2.0);
#if defined(USE_FX_VIGNETTE)
  if (isFx(id, FX_VIGNETTE)) { float v = smoothstep(0.85, 0.25, length(uv - 0.5) * 1.35); col *= mix(1.0, v, k); }
#endif
#if defined(USE_FX_GRAIN)
  if (isFx(id, FX_GRAIN)) { col += (hash(uv * uInSize + fract(uTime * 7.0) * 100.0) - 0.5) * 0.25 * k; }
#endif
#if defined(USE_FX_GLOW)
  if (isFx(id, FX_GLOW)) { vec3 b = blurAt(src, 0.012).rgb; col += max(b - 0.55, 0.0) * 1.8 * k; }
#endif
#if defined(USE_FX_LIGHT_LEAK)
  if (isFx(id, FX_LIGHT_LEAK)) {
    vec2 p = uv + vec2(sin(t * 0.7), cos(t * 0.5)) * 0.3;
    float l = smoothstep(0.9, 0.0, length(p - vec2(0.9, 0.1)));
    col += vec3(1.0, 0.55, 0.25) * l * k * 0.9 + vec3(1.0, 0.2, 0.5) * smoothstep(0.8, 0.0, length(p - vec2(0.1, 0.9))) * k * 0.5;
  }
#endif
#if defined(USE_FX_FLASH)
  if (isFx(id, FX_FLASH)) { float f = pow(max(0.0, sin(t * 3.14159)), 12.0); col = mix(col, vec3(1.0), f * k); }
#endif
#if defined(USE_FX_STROBE)
  if (isFx(id, FX_STROBE)) { float s = step(0.5, fract(t * 4.0)); col = mix(col, vec3(s), 0.6 * k * step(0.75, fract(t * 2.0))); }
#endif
#if defined(USE_FX_RGB_SPLIT)
  if (isFx(id, FX_RGB_SPLIT)) { float o = 0.012 * k; col = vec3(texAt(src + vec2(o, 0.0)).r, col.g, texAt(src - vec2(o, 0.0)).b); }
#endif
#if defined(USE_FX_VHS)
  if (isFx(id, FX_VHS)) {
    float o = 0.006 * k + 0.003 * sin(uTime * 2.0 + uv.y * 30.0) * k;
    col = vec3(texAt(src + vec2(o, 0.0)).r, col.g, texAt(src - vec2(o, 0.0)).b);
    col *= 0.9 + 0.1 * sin(uv.y * uOutSize.y * 1.5);
    col += (hash(uv * 300.0 + uTime) - 0.5) * 0.12 * k;
    col = mix(col, col * vec3(1.05, 0.95, 1.1), k);
  }
#endif
#if defined(USE_FX_OLD_FILM)
  if (isFx(id, FX_OLD_FILM)) {
    float l = luma(col);
    vec3 sep = vec3(l * 1.07 + 0.05, l * 0.9 + 0.03, l * 0.7);
    col = mix(col, sep, k);
    col *= 0.92 + 0.08 * hash(vec2(floor(uTime * 24.0), 3.0));
    float sc = step(0.997, hash(vec2(floor(uv.x * 200.0), floor(uTime * 24.0))));
    col = mix(col, vec3(0.9), sc * k * 0.6);
    col += (hash(uv * 500.0 + uTime) - 0.5) * 0.15 * k;
  }
#endif
#if defined(USE_FX_SCANLINES)
  if (isFx(id, FX_SCANLINES)) { col *= 1.0 - k * 0.35 * step(0.5, fract(uv.y * uOutSize.y / 3.0)); }
#endif
#if defined(USE_FX_POSTERIZE)
  if (isFx(id, FX_POSTERIZE)) { float lv = 3.0 + (1.0 - k) * 6.0; col = floor(col * lv + 0.5) / lv; }
#endif
#if defined(USE_FX_SKETCH)
  if (isFx(id, FX_SKETCH)) {
    vec2 px = 1.0 / uInSize;
    float gx = luma(texAt(src + vec2(px.x, 0.0)).rgb) - luma(texAt(src - vec2(px.x, 0.0)).rgb);
    float gy = luma(texAt(src + vec2(0.0, px.y)).rgb) - luma(texAt(src - vec2(0.0, px.y)).rgb);
    float e = 1.0 - clamp(length(vec2(gx, gy)) * 6.0, 0.0, 1.0);
    col = mix(col, vec3(e), k);
  }
#endif
#if defined(USE_FX_DUOTONE)
  if (isFx(id, FX_DUOTONE)) { float l = luma(col); col = mix(col, mix(vec3(0.12, 0.05, 0.35), vec3(1.0, 0.55, 0.4), l), k); }
#endif
#if defined(USE_FX_INVERT)
  if (isFx(id, FX_INVERT)) { col = mix(col, 1.0 - col, k); }
#endif
#if defined(USE_FX_HALFTONE)
  if (isFx(id, FX_HALFTONE)) {
    float cells = mix(120.0, 40.0, k);
    vec2 g = uv * vec2(cells * uAspect, cells);
    vec2 f = fract(g) - 0.5;
    float l = luma(col);
    float dot_ = step(length(f), (1.0 - l) * 0.7);
    col = mix(col, vec3(1.0 - dot_), k);
  }
#endif
#if defined(USE_FX_PIXELATE)
  if (isFx(id, FX_PIXELATE)) { }
#endif
#if defined(USE_FX_SNOW) || defined(USE_FX_RAIN) || defined(USE_FX_SPARKLES) || defined(USE_FX_HEARTS) || defined(USE_FX_BOKEH)
  if (isFx(id, FX_SNOW) || isFx(id, FX_RAIN) || isFx(id, FX_SPARKLES) || isFx(id, FX_HEARTS) || isFx(id, FX_BOKEH)) {
    float acc = 0.0;
    vec3 tint = vec3(1.0);
    for (int layer = 0; layer < 3; layer++) {
      float fl = float(layer);
      float sc = 10.0 + fl * 8.0;
      vec2 p = uv * vec2(sc * uAspect, sc);
      float fall = isFx(id, FX_RAIN) ? 6.0 : (isFx(id, FX_SPARKLES) || isFx(id, FX_BOKEH) ? 0.2 : 1.0);
      p.y -= t * fall * (1.0 + fl * 0.5);
      vec2 cell = floor(p);
      vec2 f = fract(p) - 0.5;
      float h = hash(cell + fl * 17.0);
      if (h > 1.0 - k * 0.6) {
        vec2 o = vec2(hash(cell + 3.1) - 0.5, hash(cell + 9.7) - 0.5) * 0.6;
        vec2 q = f - o;
        if (isFx(id, FX_RAIN)) acc += smoothstep(0.04, 0.0, abs(q.x)) * smoothstep(0.35, 0.0, abs(q.y));
        else if (isFx(id, FX_SPARKLES)) { float tw = 0.5 + 0.5 * sin(uTime * 6.0 + h * 40.0); acc += (smoothstep(0.05, 0.0, abs(q.x)) * smoothstep(0.25, 0.0, abs(q.y)) + smoothstep(0.05, 0.0, abs(q.y)) * smoothstep(0.25, 0.0, abs(q.x))) * tw; tint = vec3(1.0, 0.95, 0.7); }
        else if (isFx(id, FX_HEARTS)) { acc += 1.0 - smoothstep(0.0, 0.03, sdHeart(q * 4.0) / 4.0); tint = vec3(1.0, 0.3, 0.45); }
        else if (isFx(id, FX_BOKEH)) { acc += smoothstep(0.3, 0.22, length(q)) * 0.5; tint = vec3(1.0, 0.8 + 0.2 * h, 0.6); }
        else acc += smoothstep(0.12 - fl * 0.03, 0.0, length(q));
      }
    }
    col = mix(col, tint, clamp(acc, 0.0, 1.0) * (0.6 + 0.4 * k));
  }
#endif
  return col;
}
#endif

vec4 background(vec2 px) {
  if (uBgMode < 0.5) return vec4(0.0);
  if (uBgMode < 1.5) return uBgColor;
#ifdef F_BG
  if (uBgMode < 2.5) {
    vec3 q = uFillXf * vec3(px, 1.0);
    vec2 uv = q.xy;
    vec4 acc = vec4(0.0);
    float r = 0.02 + uBgBlur * 0.06;
    for (int i = 0; i < 16; i++) {
      float a = float(i) * 2.39996;
      float rr = r * sqrt((float(i) + 0.5) / 16.0);
      acc += texAt(clamp(uv + vec2(cos(a), sin(a)) * rr * vec2(1.0, uAspect), 0.0, 1.0));
    }
    return vec4(acc.rgb / 16.0 * 0.85, 1.0);
  }
  vec3 q = uBgImgXf * vec3(px, 1.0);
  return vec4(texture2D(uBgTex, clamp(q.xy, 0.0, 1.0)).rgb, 1.0);
#else
  return uBgColor;
#endif
}

void main() {
  vec2 px = vec2(vTexCoord.x, 1.0 - vTexCoord.y) * uOutSize;
  if (uMode > 0.5 && uMode < 1.5) { gl_FragColor = vec4(0.0); return; }
  vec2 uv;
  if (uMode > 1.5) uv = px / uOutSize; else uv = (uInvXf * vec3(px, 1.0)).xy;
#ifdef F_FX
  for (int i = 0; i < 4; i++) if (uFx[i] >= 0.0) uv = coordFx(uv, uFx[i], uFxI[i], uFxS[i]);
#endif
  vec4 bg = background(px);
  // barrido e iris en espacio del lienzo
  vec2 cuv = px / uOutSize;
  float trMask = 1.0;
#ifdef F_TRANS
  if (uTrWipe > 0.0) trMask *= step(uTrWipe, cuv.x);
  if (uTrWipe < 0.0) trMask *= step(cuv.x, 1.0 + uTrWipe);
  if (uTrIris < 0.999) { vec2 d = (cuv - 0.5) * vec2(uOutSize.x / uOutSize.y, 1.0); trMask *= 1.0 - smoothstep(uTrIris * 0.9, uTrIris * 0.9 + 0.01, length(d)); }
#endif

  bool inside = uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
  if (!inside || trMask <= 0.0) {
    vec4 o = bg;
#ifdef F_TRANS
    o.rgb = mix(o.rgb, uTrFadeColor.rgb, uTrFade * o.a);
#endif
    gl_FragColor = o;
    return;
  }
  vec2 src = uCrop.xy + uv * (uCrop.zw - uCrop.xy);
  // retoque: deformaciones locales (ojos, rostro)
#ifdef F_FACE
  if (uFaceOn > 0.5) {
    if (uEnlarge > 0.0) {
      for (int e = 0; e < 2; e++) {
        vec2 ec = e == 0 ? uEyes.xy : uEyes.zw;
        float rad = uFace.z * 0.18;
        vec2 d = (src - ec) * vec2(uAspect, 1.0);
        float r = length(d) / rad;
        if (r < 1.0) src = ec + (src - ec) * (1.0 - uEnlarge * 0.25 * (1.0 - r * r));
      }
    }
    if (uSlim > 0.0) {
      vec2 d = (src - uFace.xy) / max(uFace.zw * 0.5, 0.001);
      float below = smoothstep(-0.2, 0.6, d.y);
      float w = (1.0 - smoothstep(0.6, 1.3, length(d))) * below;
      src.x = uFace.x + (src.x - uFace.x) * (1.0 + uSlim * 0.12 * w);
    }
    vec2 eyeMid = (uEyes.xy + uEyes.zw) * 0.5;
    if (uNoseSlim != 0.0) {
      vec2 noseC = mix(eyeMid, uMouth.xy, 0.55);
      vec2 d = (src - noseC) / max(vec2(uFace.z * 0.16, uFace.w * 0.22), 0.001);
      float w = 1.0 - smoothstep(0.4, 1.0, length(d));
      src.x = noseC.x + (src.x - noseC.x) * (1.0 + uNoseSlim * 0.25 * w);
    }
    if (uMouthScale != 0.0) {
      vec2 d = (src - uMouth.xy) / max(uMouth.zw * 0.9, 0.001);
      float r = length(d);
      if (r < 1.0) src = uMouth.xy + (src - uMouth.xy) * (1.0 - uMouthScale * 0.2 * (1.0 - r * r));
    }
    if (uBrowLift != 0.0) {
      for (int e = 0; e < 2; e++) {
        vec2 ec = e == 0 ? uEyes.xy : uEyes.zw;
        vec2 browC = ec + vec2(0.0, -uFace.w * 0.12);
        vec2 d = (src - browC) / max(vec2(uFace.z * 0.2, uFace.w * 0.1), 0.001);
        float w = 1.0 - smoothstep(0.5, 1.0, length(d));
        src.y += uBrowLift * uFace.w * 0.04 * w;
      }
    }
  }
#endif
  vec4 c;
#if defined(F_TRANS) || defined(F_FX)
  // pixelado (efecto o transición)
  float pix = uTrPix;
  float fxBlur = 0.0;
#ifdef F_FX
  for (int i = 0; i < 4; i++) if (isFx(uFx[i], FX_PIXELATE)) pix = max(pix, uFxI[i]);
  for (int i = 0; i < 4; i++) if (isFx(uFx[i], FX_BLUR)) fxBlur = max(fxBlur, uFxI[i]);
#endif
  if (pix > 0.001) { vec2 cells = mix(uInSize, vec2(12.0 * uAspect, 12.0), pix * 0.92); src = (floor(src * cells) + 0.5) / cells; }
  c = blurAt(src, uTrBlur * 0.025 + fxBlur * 0.02);
  if (uTrRgb > 0.001) { float o = 0.02 * uTrRgb; c.r = texAt(src + vec2(o, 0.0)).r; c.b = texAt(src - vec2(o, 0.0)).b; }
#else
  c = texAt(src);
#endif

  // regiones de mosaico/desenfoque
#ifdef F_REGIONS
  for (int r = 0; r < 2; r++) {
    vec4 R = r == 0 ? uReg0 : uReg1;
    vec3 P = r == 0 ? uRegP0 : uRegP1;
    if (P.x < 0.5) continue;
    vec2 d = abs(src - R.xy) / max(R.zw * 0.5, 0.0001);
    bool inR = P.z > 0.5 ? length(d) <= 1.0 : (d.x <= 1.0 && d.y <= 1.0);
    if (!inR) continue;
    if (P.x < 1.5) { float cells = mix(60.0, 8.0, P.y); vec2 cs = vec2(cells * uAspect, cells) / max(R.w, 0.05); vec2 s2 = (floor(src * cs) + 0.5) / cs; c = texAt(s2); }
    else c = blurAt(src, 0.01 + P.y * 0.04);
  }
#endif

  // retoque: piel, dientes, ojos
#ifdef F_FACE
  if (uFaceOn > 0.5) {
    vec2 fd = (src - uFace.xy) / max(uFace.zw * 0.55, 0.001);
    float inFace = 1.0 - smoothstep(0.8, 1.1, length(fd));
    if (uSmooth > 0.0 && inFace > 0.0) {
      vec3 b = blurAt(src, 0.006).rgb;
      float skin = smoothstep(0.02, 0.12, c.r - c.b) * smoothstep(0.0, 0.08, c.r - c.g + 0.06);
      float diff = 1.0 - smoothstep(0.03, 0.12, length(b - c.rgb));
      c.rgb = mix(c.rgb, b, uSmooth * 0.85 * inFace * skin * diff);
    }
    if (uWhiten > 0.0) {
      vec2 md = (src - uMouth.xy) / max(uMouth.zw * 0.5, 0.001);
      float inMouth = 1.0 - smoothstep(0.7, 1.0, length(md));
      float l = luma(c.rgb);
      vec3 white = mix(c.rgb, vec3(l * 1.08), 0.7);
      c.rgb = mix(c.rgb, white, uWhiten * inMouth * smoothstep(0.35, 0.6, l));
    }
    if (uBrightEyes > 0.0) {
      for (int e = 0; e < 2; e++) {
        vec2 ec = e == 0 ? uEyes.xy : uEyes.zw;
        float d = length((src - ec) * vec2(uAspect, 1.0)) / max(uFace.z * 0.12, 0.001);
        c.rgb += (1.0 - smoothstep(0.5, 1.0, d)) * uBrightEyes * 0.12;
      }
    }
  }
#endif

  float a = c.a;
  // chroma key
#ifdef F_CHROMA
  if (uChromaOn > 0.5) {
    float d = distance(chromaCbCr(c.rgb), chromaCbCr(uKey));
    float lo = uChromaStrength * 0.35;
    float ka = smoothstep(lo, lo + 0.005 + uChromaSoft * 0.25, d);
    a *= ka;
    float l = luma(c.rgb);
    c.rgb = mix(c.rgb, vec3(l), (1.0 - ka * 0.6) * uChromaSpill * (1.0 - smoothstep(lo, lo + 0.3, d)));
  }
#endif
  // color
#ifdef F_LUT
  if (uLutOn > 0.5) c.rgb = mix(c.rgb, lut(c.rgb), uLutMix);
#endif
#ifdef F_DETAIL
  if (uSharpen > 0.0) {
    vec2 o = 1.0 / uInSize;
    vec3 n = (texAt(src + vec2(o.x, 0.0)).rgb + texAt(src - vec2(o.x, 0.0)).rgb + texAt(src + vec2(0.0, o.y)).rgb + texAt(src - vec2(0.0, o.y)).rgb) * 0.25;
    c.rgb += (c.rgb - n) * uSharpen * 1.5;
  }
  if (uVignette != 0.0) { float v = smoothstep(0.85, 0.2, length(uv - 0.5) * 1.35); c.rgb *= mix(1.0, v, clamp(uVignette, 0.0, 1.0)); }
  if (uGrain > 0.0) c.rgb += (hash(src * uInSize + fract(uTime * 7.0) * 100.0) - 0.5) * 0.2 * uGrain;
#endif
#ifdef F_FX
  for (int i = 0; i < 4; i++) if (uFx[i] >= 0.0) c.rgb = colorFx(c.rgb, uv, src, uFx[i], uFxI[i], uFxS[i]);
#endif
  c.rgb = clamp(c.rgb, 0.0, 1.0);

  // alfa: opacidad, máscara, segmentación, transición
  a *= uOpacity * trMask;
#ifdef F_MASK
  a *= maskAlpha(uv);
#endif
#ifdef F_CUT
  if (uCutOn > 0.5) { float m = texture2D(uCutTex, src).r; a *= uCutInvert > 0.5 ? 1.0 - m : m; }
#endif
  float oa = a + bg.a * (1.0 - a);
  vec3 orgb = oa > 0.0001 ? (c.rgb * a + bg.rgb * bg.a * (1.0 - a)) / oa : vec3(0.0);
#ifdef F_TRANS
  orgb = mix(orgb, uTrFadeColor.rgb, uTrFade);
#endif
  gl_FragColor = vec4(orgb, oa);
}
"""

    /** Copia simple. */
    val COPY_FRAGMENT = COMMON + """
varying vec2 vTexCoord;
uniform sampler2D uTex;
void main() { gl_FragColor = texture2D(uTex, vTexCoord); }
"""

    /** Elemento gráfico (texto, sticker, imagen) con opacidad y mezcla normal (blending GL). */
    val ITEM_FRAGMENT = COMMON + """
varying vec2 vTexCoord;
varying vec2 vScreen;
uniform sampler2D uTex;
uniform float uOpacity;
void main() {
  vec4 c = texture2D(uTex, vTexCoord);
  gl_FragColor = vec4(c.rgb, c.a * uOpacity);
}
"""

    /** Elemento con modo de mezcla: lee el fondo (uBg, coordenadas GL) y compone. */
    val BLEND_FRAGMENT = COMMON + """
varying vec2 vTexCoord;
varying vec2 vScreen;
uniform sampler2D uTex;
uniform sampler2D uBg;
uniform float uOpacity;
uniform float uBlend;
vec3 ov(vec3 b, vec3 s) { return mix(2.0 * b * s, 1.0 - 2.0 * (1.0 - b) * (1.0 - s), step(0.5, b)); }
vec3 blendf(vec3 b, vec3 s) {
  if (uBlend < 0.5) return s;
  if (uBlend < 1.5) return b * s;
  if (uBlend < 2.5) return 1.0 - (1.0 - b) * (1.0 - s);
  if (uBlend < 3.5) return ov(b, s);
  if (uBlend < 4.5) return min(b, s);
  if (uBlend < 5.5) return max(b, s);
  if (uBlend < 6.5) return min(b + s, 1.0);
  if (uBlend < 7.5) return abs(b - s);
  if (uBlend < 8.5) return mix(2.0 * b * s + b * b * (1.0 - 2.0 * s), sqrt(b) * (2.0 * s - 1.0) + 2.0 * b * (1.0 - s), step(0.5, s));
  if (uBlend < 9.5) return ov(s, b);
  if (uBlend < 10.5) return min(b / max(1.0 - s, 0.001), 1.0);
  return 1.0 - min((1.0 - b) / max(s, 0.001), 1.0);
}
void main() {
  vec4 s = texture2D(uTex, vTexCoord);
  vec4 b = texture2D(uBg, vScreen);
  float a = s.a * uOpacity;
  gl_FragColor = vec4(mix(b.rgb, blendf(b.rgb, s.rgb), a), b.a);
}
"""
}
