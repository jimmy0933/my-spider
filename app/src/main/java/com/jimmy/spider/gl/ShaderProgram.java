package com.jimmy.spider.gl;

import android.opengl.GLES30;
import android.util.Log;

public final class ShaderProgram {
    private static final String TAG = "SpiderShader";
    public final int programId;

    public ShaderProgram(String vertSrc, String fragSrc) {
        int vs = compile(GLES30.GL_VERTEX_SHADER, vertSrc);
        int fs = compile(GLES30.GL_FRAGMENT_SHADER, fragSrc);
        programId = GLES30.glCreateProgram();
        GLES30.glAttachShader(programId, vs);
        GLES30.glAttachShader(programId, fs);
        GLES30.glLinkProgram(programId);
        int[] status = new int[1];
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            String err = GLES30.glGetProgramInfoLog(programId);
            Log.e(TAG, "Program link error: " + err);
            GLES30.glDeleteProgram(programId);
            throw new RuntimeException("Shader link error: " + err);
        }
        GLES30.glDeleteShader(vs);
        GLES30.glDeleteShader(fs);
    }

    private static int compile(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] status = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String err = GLES30.glGetShaderInfoLog(s);
            Log.e(TAG, "Shader compile error: " + err);
            GLES30.glDeleteShader(s);
            throw new RuntimeException("Shader compile error: " + err);
        }
        return s;
    }

    public void use() {
        GLES30.glUseProgram(programId);
    }

    public int loc(String name) {
        return GLES30.glGetUniformLocation(programId, name);
    }

    public void destroy() {
        GLES30.glDeleteProgram(programId);
    }

    /* ==================== 1. PBR 寫實主場景 Shader（含高度 AO、水面波紋反射、微法線細節） ==================== */
    public static final String PBR_VERT =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "layout(location=0) in vec3 aPos;\n" +
        "layout(location=1) in vec3 aNorm;\n" +
        "layout(location=2) in vec2 aUV;\n" +
        "uniform mat4 uMVP;\n" +
        "uniform mat4 uModel;\n" +
        "uniform mat4 uLightVP;\n" +
        "out vec3 vWorldPos;\n" +
        "out vec3 vNorm;\n" +
        "out vec2 vUV;\n" +
        "out vec4 vLightSpacePos;\n" +
        "void main() {\n" +
        "  vec4 wp = uModel * vec4(aPos, 1.0);\n" +
        "  vWorldPos = wp.xyz;\n" +
        "  vNorm = normalize(mat3(uModel) * aNorm);\n" +
        "  vUV = aUV;\n" +
        "  vLightSpacePos = uLightVP * wp;\n" +
        "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
        "}\n";

    public static final String PBR_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "in vec3 vWorldPos;\n" +
        "in vec3 vNorm;\n" +
        "in vec2 vUV;\n" +
        "in vec4 vLightSpacePos;\n" +
        "out vec4 fragColor;\n" +

        "uniform sampler2D uAlbedoMap;\n" +
        "uniform sampler2D uEmissiveMap;\n" +
        "uniform sampler2D uShadowMap;\n" +
        "uniform vec4 uBaseColor;\n" +
        "uniform vec3 uEmissiveColor;\n" +
        "uniform float uRoughness;\n" +
        "uniform float uMetalness;\n" +
        "uniform float uEmissiveInt;\n" +
        "uniform float uUseTex;\n" +
        "uniform float uUseEmiMap;\n" +
        "uniform float uReceiveShadow;\n" +
        "uniform float uWaterMode;\n" +
        "uniform float uTime;\n" +

        "uniform vec3 uCamPos;\n" +
        "uniform vec3 uSunDir;\n" +
        "uniform vec3 uSunColor;\n" +
        "uniform vec3 uHemiSky;\n" +
        "uniform vec3 uHemiGnd;\n" +
        "uniform vec3 uRimColor;\n" +
        "uniform vec3 uFogColor;\n" +
        "uniform float uFogNear;\n" +
        "uniform float uFogFar;\n" +
        "uniform float uExposure;\n" +
        "uniform vec3 uSkyZenith;\n" +
        "uniform vec3 uSkyHorizon;\n" +

        "float calcShadow(vec4 lsPos, vec3 N, vec3 L) {\n" +
        "  if (uReceiveShadow < 0.5) return 1.0;\n" +
        "  vec3 proj = lsPos.xyz / lsPos.w;\n" +
        "  proj = proj * 0.5 + 0.5;\n" +
        "  if (proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99 || proj.z > 0.995) return 1.0;\n" +
        "  float bias = max(0.0016 * (1.0 - dot(N, L)), 0.0005);\n" +
        "  float shadow = 0.0;\n" +
        "  vec2 texel = vec2(1.0 / 2048.0);\n" +
        "  for (int x = -1; x <= 1; x++) {\n" +
        "    for (int y = -1; y <= 1; y++) {\n" +
        "      float d = texture(uShadowMap, proj.xy + vec2(x, y) * texel).r;\n" +
        "      shadow += (proj.z - bias > d) ? 0.0 : 1.0;\n" +
        "    }\n" +
        "  }\n" +
        "  return shadow / 9.0;\n" +
        "}\n" +

        "vec3 acesToneMap(vec3 x) {\n" +
        "  const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;\n" +
        "  return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);\n" +
        "}\n" +

        "void main() {\n" +
        "  vec4 texCol = (uUseTex > 0.5) ? texture(uAlbedoMap, vUV) : vec4(1.0);\n" +
        "  vec3 albedo = pow(texCol.rgb, vec3(2.2)) * uBaseColor.rgb;\n" +
        "  float alpha = texCol.a * uBaseColor.a;\n" +
        "  vec3 N = normalize(vNorm);\n" +

        "  // 動態水面波紋法線擾動（哈德遜河面與中央廣場噴水池）\n" +
        "  if (uWaterMode > 0.5) {\n" +
        "    vec2 wp = vWorldPos.xz * 0.14;\n" +
        "    float w1 = sin(wp.x * 1.9 + uTime * 1.6) * cos(wp.y * 1.4 - uTime * 1.2);\n" +
        "    float w2 = sin(wp.x * 4.3 - wp.y * 3.1 + uTime * 2.4) * 0.45;\n" +
        "    N = normalize(vec3((w1 + w2) * 0.075, 1.0, (w1 - w2) * 0.075));\n" +
        "  }\n" +

        "  vec3 V = normalize(uCamPos - vWorldPos);\n" +
        "  vec3 L = normalize(uSunDir);\n" +
        "  vec3 H = normalize(V + L);\n" +

        "  float NdotL = max(dot(N, L), 0.0);\n" +
        "  float NdotV = max(dot(N, V), 0.001);\n" +
        "  float NdotH = max(dot(N, H), 0.0);\n" +
        "  float shadow = calcShadow(vLightSpacePos, N, L);\n" +

        "  // 街道接地環境遮蔽（Height AO），讓摩天大樓底部與地面產生真實接觸陰影\n" +
        "  float streetAO = mix(0.68, 1.0, smoothstep(0.0, 9.5, vWorldPos.y));\n" +
        "  if (uWaterMode > 0.5) streetAO = 1.0;\n" +

        "  // 半球環境光\n" +
        "  vec3 hemi = mix(uHemiGnd, uHemiSky, N.y * 0.5 + 0.5) * streetAO;\n" +
        "  vec3 diff = albedo * (1.0 - uMetalness * 0.72) * (hemi * 0.58 + uSunColor * NdotL * shadow);\n" +

        "  // PBR 鏡面高光與菲涅爾環境天空反射（玻璃帷幕、水面波光與戰衣高光）\n" +
        "  float rough = clamp(uRoughness, 0.05, 0.98);\n" +
        "  float shininess = mix(220.0, 6.0, rough * rough);\n" +
        "  float specPow = pow(NdotH, shininess) * mix(2.0, 0.08, rough);\n" +
        "  vec3 F0 = mix(vec3(0.04), albedo, uMetalness);\n" +
        "  vec3 F = F0 + (1.0 - F0) * pow(1.0 - NdotV, 4.0);\n" +
        "  vec3 spec = uSunColor * specPow * F * shadow * 1.55;\n" +

        "  // 寫實天空與地平線城市反光（IBL）\n" +
        "  vec3 R = reflect(-V, N);\n" +
        "  float upMix = smoothstep(-0.1, 0.65, R.y);\n" +
        "  vec3 envRefl = mix(uSkyHorizon * 0.85, uSkyZenith, upMix);\n" +
        "  float sunGlint = pow(max(dot(R, L), 0.0), mix(96.0, 5.0, rough));\n" +
        "  envRefl += uSunColor * sunGlint * 0.68;\n" +
        "  vec3 ibl = envRefl * F * (1.0 - rough * 0.78) * 1.28 * streetAO;\n" +

        "  // 輪廓補光（Rim Light）\n" +
        "  float rim = pow(1.0 - NdotV, 3.2) * (0.35 + 0.65 * max(dot(N, -L), 0.0));\n" +
        "  vec3 rimCol = uRimColor * rim * 0.36;\n" +

        "  // 夜間窗光、霓虹看板與招牌自發光\n" +
        "  vec3 emi = uEmissiveColor * uEmissiveInt;\n" +
        "  if (uUseEmiMap > 0.5) {\n" +
        "    vec3 emiTex = pow(texture(uEmissiveMap, vUV).rgb, vec3(2.2));\n" +
        "    emi += emiTex * uEmissiveInt * 1.95;\n" +
        "  }\n" +

        "  vec3 color = diff + spec + ibl + rimCol + emi;\n" +

        "  // 高度與距離大氣透視霧\n" +
        "  float dist = length(uCamPos - vWorldPos);\n" +
        "  float fogF = clamp((dist - uFogNear) / max(1.0, uFogFar - uFogNear), 0.0, 1.0);\n" +
        "  fogF *= clamp(1.16 - vWorldPos.y * 0.0020, 0.42, 1.0);\n" +
        "  color = mix(color, uFogColor, fogF * fogF * 0.90);\n" +

        "  color = acesToneMap(color * uExposure);\n" +
        "  color = pow(color, vec3(1.0 / 2.2));\n" +
        "  fragColor = vec4(color, alpha);\n" +
        "}\n";

    /* ==================== 2. 陰影深度圖 Shader ==================== */
    public static final String SHADOW_VERT =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "layout(location=0) in vec3 aPos;\n" +
        "uniform mat4 uLightMVP;\n" +
        "void main() {\n" +
        "  gl_Position = uLightMVP * vec4(aPos, 1.0);\n" +
        "}\n";

    public static final String SHADOW_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "void main() {}\n";

    /* ==================== 3. 大氣天空球 + 立體雙層雲海 + 都市地平線光暈 + 星空 ==================== */
    public static final String SKY_VERT =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "layout(location=0) in vec3 aPos;\n" +
        "uniform mat4 uVP;\n" +
        "out vec3 vDir;\n" +
        "void main() {\n" +
        "  vDir = normalize(aPos);\n" +
        "  vec4 p = uVP * vec4(aPos, 1.0);\n" +
        "  gl_Position = p.xyww;\n" +
        "}\n";

    public static final String SKY_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "in vec3 vDir;\n" +
        "out vec4 fragColor;\n" +
        "uniform vec3 uZenith, uMid, uHorizon, uSunDir, uSunCol;\n" +
        "uniform float uStarAlpha, uTime, uExposure;\n" +

        "float hash21(vec2 p) {\n" +
        "  p = fract(p * vec2(123.34, 456.21));\n" +
        "  p += dot(p, p + 45.32);\n" +
        "  return fract(p.x * p.y);\n" +
        "}\n" +
        "float noise(vec2 p) {\n" +
        "  vec2 i = floor(p), f = fract(p);\n" +
        "  f = f * f * (3.0 - 2.0 * f);\n" +
        "  return mix(mix(hash21(i), hash21(i + vec2(1,0)), f.x),\n" +
        "             mix(hash21(i + vec2(0,1)), hash21(i + vec2(1,1)), f.x), f.y);\n" +
        "}\n" +
        "float fbm(vec2 p) {\n" +
        "  float v = 0.0, a = 0.5;\n" +
        "  for (int i = 0; i < 5; i++) { v += a * noise(p); p *= 2.04; a *= 0.5; }\n" +
        "  return v;\n" +
        "}\n" +
        "void main() {\n" +
        "  vec3 d = normalize(vDir);\n" +
        "  float h = clamp(d.y, 0.0, 1.0);\n" +
        "  vec3 col = mix(uHorizon, uMid, smoothstep(0.0, 0.24, h));\n" +
        "  col = mix(col, uZenith, smoothstep(0.20, 0.85, h));\n" +

        "  // 地平線都市大氣散射光暈\n" +
        "  float horBand = exp(-abs(d.y) * 9.0);\n" +
        "  col += uHorizon * horBand * 0.24;\n" +

        "  // 太陽本體與米氏散射光暈\n" +
        "  float sd = max(dot(d, normalize(uSunDir)), 0.0);\n" +
        "  col += uSunCol * pow(sd, 9.0) * 0.34;\n" +
        "  col += uSunCol * pow(sd, 160.0) * 1.75;\n" +

        "  // 雙層立體積雲（亮部受陽面 + 暗部雲底陰影）\n" +
        "  if (d.y > 0.025) {\n" +
        "    vec2 cuv = d.xz / (d.y + 0.16) * 1.55 + vec2(uTime * 0.007, uTime * 0.0025);\n" +
        "    float n1 = fbm(cuv);\n" +
        "    float n2 = fbm(cuv + normalize(uSunDir).xz * 0.12);\n" +
        "    float c = smoothstep(0.46, 0.78, n1);\n" +
        "    float lit = clamp((n1 - n2) * 2.4 + 0.58, 0.18, 1.0);\n" +
        "    vec3 cloudDark = mix(uMid * 0.68, uHorizon * 0.75, 0.4);\n" +
        "    vec3 cloudLit = mix(uHorizon * 1.25, uSunCol * 1.35, pow(sd, 2.5) * 0.72);\n" +
        "    vec3 cloudCol = mix(cloudDark, cloudLit, lit);\n" +
        "    col = mix(col, cloudCol, c * smoothstep(0.025, 0.20, d.y) * (1.0 - uStarAlpha * 0.76) * 0.68);\n" +
        "  }\n" +

        "  // 夜晚閃爍繁星與微弱銀河感\n" +
        "  if (uStarAlpha > 0.02 && d.y > 0.06) {\n" +
        "    vec2 sg = floor(d.xz / (d.y + 0.42) * 190.0);\n" +
        "    float st = hash21(sg);\n" +
        "    if (st > 0.990) {\n" +
        "      float tw = 0.55 + 0.45 * sin(uTime * 3.2 + st * 900.0);\n" +
        "      col += vec3(0.88, 0.94, 1.0) * uStarAlpha * tw * smoothstep(0.06, 0.30, d.y) * 1.45;\n" +
        "    }\n" +
        "  }\n" +

        "  col = col * uExposure;\n" +
        "  col = col / (col + vec3(1.0));\n" +
        "  col = pow(col, vec3(1.0 / 2.2));\n" +
        "  fragColor = vec4(col, 1.0);\n" +
        "}\n";
}
