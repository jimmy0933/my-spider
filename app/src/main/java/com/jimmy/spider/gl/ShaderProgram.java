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

    /* ==================== 1. Cook-Torrance GGX PBR + 法線貼圖 + 水波反射 + 軟陰影 Shader ==================== */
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
        "uniform sampler2D uNormalMap;\n" +
        "uniform vec4 uBaseColor;\n" +
        "uniform vec3 uEmissiveColor;\n" +
        "uniform float uRoughness;\n" +
        "uniform float uMetalness;\n" +
        "uniform float uEmissiveInt;\n" +
        "uniform float uUseTex;\n" +
        "uniform float uUseEmiMap;\n" +
        "uniform float uUseNormMap;\n" +
        "uniform float uReceiveShadow;\n" +
        "uniform float uWaterMode;\n" +
        "uniform float uTime;\n" +
        "uniform float uLinearOutput;\n" +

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

        "const float PI = 3.14159265;\n" +

        "// 透過螢幕空間導數建構切線空間法線（無須額外頂點屬性即可呈現真實 3D 凹凸立體感）\n" +
        "vec3 perturbNormal(vec3 N, vec3 p, vec2 uv) {\n" +
        "  vec3 mapN = texture(uNormalMap, uv).xyz * 2.0 - 1.0;\n" +
        "  vec3 dp1 = dFdx(p);\n" +
        "  vec3 dp2 = dFdy(p);\n" +
        "  vec2 duv1 = dFdx(uv);\n" +
        "  vec2 duv2 = dFdy(uv);\n" +
        "  vec3 dp2perp = cross(dp2, N);\n" +
        "  vec3 dp1perp = cross(N, dp1);\n" +
        "  vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;\n" +
        "  vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;\n" +
        "  float invmax = inversesqrt(max(dot(T, T), dot(B, B)) + 1e-6);\n" +
        "  return normalize(mat3(T * invmax, B * invmax, N) * mapN);\n" +
        "}\n" +

        "float calcShadow(vec4 lsPos, vec3 N, vec3 L) {\n" +
        "  if (uReceiveShadow < 0.5) return 1.0;\n" +
        "  vec3 proj = lsPos.xyz / lsPos.w;\n" +
        "  proj = proj * 0.5 + 0.5;\n" +
        "  if (proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99 || proj.z > 0.995) return 1.0;\n" +
        "  float bias = max(0.0015 * (1.0 - dot(N, L)), 0.00045);\n" +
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

        "// Cook-Torrance GGX 微表面物理高光分佈\n" +
        "float distGGX(float NdotH, float rough) {\n" +
        "  float a = rough * rough;\n" +
        "  float a2 = a * a;\n" +
        "  float d = NdotH * NdotH * (a2 - 1.0) + 1.0;\n" +
        "  return a2 / (PI * d * d + 1e-5);\n" +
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

        "  if (uWaterMode > 0.5) {\n" +
        "    vec2 wp = vWorldPos.xz * 0.15;\n" +
        "    float w1 = sin(wp.x * 1.9 + uTime * 1.6) * cos(wp.y * 1.4 - uTime * 1.2);\n" +
        "    float w2 = sin(wp.x * 4.5 - wp.y * 3.3 + uTime * 2.5) * 0.45;\n" +
        "    N = normalize(vec3((w1 + w2) * 0.07, 1.0, (w1 - w2) * 0.07));\n" +
        "  } else if (uUseNormMap > 0.5) {\n" +
        "    N = perturbNormal(N, vWorldPos, vUV);\n" +
        "  }\n" +

        "  vec3 V = normalize(uCamPos - vWorldPos);\n" +
        "  vec3 L = normalize(uSunDir);\n" +
        "  vec3 H = normalize(V + L);\n" +

        "  float NdotL = max(dot(N, L), 0.0);\n" +
        "  float NdotV = max(dot(N, V), 0.001);\n" +
        "  float NdotH = max(dot(N, H), 0.0);\n" +
        "  float HdotV = max(dot(H, V), 0.0);\n" +
        "  float shadow = calcShadow(vLightSpacePos, normalize(vNorm), L);\n" +

        "  // 依據真實貼圖亮度微調局部粗糙度（暗色玻璃窗面光滑反光、淺色石材/磚牆霧面）\n" +
        "  float lum = dot(texCol.rgb, vec3(0.299, 0.587, 0.114));\n" +
        "  float rough = clamp(uRoughness, 0.05, 0.96);\n" +
        "  if (uUseTex > 0.5 && uMetalness > 0.45) {\n" +
        "    rough = clamp(uRoughness + smoothstep(0.45, 0.85, lum) * 0.35, 0.06, 0.85);\n" +
        "  }\n" +

        "  float streetAO = (uWaterMode > 0.5) ? 1.0 : mix(0.66, 1.0, smoothstep(0.0, 10.0, vWorldPos.y));\n" +

        "  // Cook-Torrance GGX 鏡面反射 + 菲涅爾\n" +
        "  vec3 F0 = mix(vec3(0.04), albedo, uMetalness);\n" +
        "  vec3 F = F0 + (1.0 - F0) * pow(1.0 - HdotV, 5.0);\n" +
        "  float D = distGGX(NdotH, rough);\n" +
        "  float k = (rough + 1.0) * (rough + 1.0) / 8.0;\n" +
        "  float G = (NdotV / (NdotV * (1.0 - k) + k)) * (NdotL / (NdotL * (1.0 - k) + k));\n" +
        "  vec3 spec = (D * G * F) / (4.0 * NdotV * NdotL + 0.001) * uSunColor * NdotL * shadow;\n" +
        "  vec3 kD = (vec3(1.0) - F) * (1.0 - uMetalness);\n" +

        "  vec3 hemi = mix(uHemiGnd, uHemiSky, N.y * 0.5 + 0.5) * streetAO;\n" +
        "  vec3 diff = kD * albedo * (hemi * 0.62 + (uSunColor / PI) * NdotL * shadow * 1.45);\n" +

        "  // 寫實天空與地平線城市環境反射（IBL）\n" +
        "  vec3 R = reflect(-V, N);\n" +
        "  float upMix = smoothstep(-0.12, 0.65, R.y);\n" +
        "  vec3 envRefl = mix(uSkyHorizon * 0.88, uSkyZenith, upMix);\n" +
        "  float sunGlint = pow(max(dot(R, L), 0.0), mix(110.0, 5.0, rough));\n" +
        "  envRefl += uSunColor * sunGlint * 0.72;\n" +
        "  vec3 Fview = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(1.0 - NdotV, 5.0);\n" +
        "  vec3 ibl = envRefl * Fview * (1.0 - rough * 0.72) * 1.25 * streetAO;\n" +

        "  float rim = pow(1.0 - NdotV, 3.2) * (0.35 + 0.65 * max(dot(N, -L), 0.0));\n" +
        "  vec3 rimCol = uRimColor * rim * 0.34;\n" +

        "  vec3 emi = uEmissiveColor * uEmissiveInt;\n" +
        "  if (uUseEmiMap > 0.5) {\n" +
        "    vec3 emiTex = pow(texture(uEmissiveMap, vUV).rgb, vec3(2.2));\n" +
        "    emi += emiTex * uEmissiveInt * 2.15;\n" +
        "  }\n" +

        "  vec3 color = diff + spec + ibl + rimCol + emi;\n" +

        "  float dist = length(uCamPos - vWorldPos);\n" +
        "  float fogF = clamp((dist - uFogNear) / max(1.0, uFogFar - uFogNear), 0.0, 1.0);\n" +
        "  fogF *= clamp(1.16 - vWorldPos.y * 0.0020, 0.42, 1.0);\n" +
        "  color = mix(color, uFogColor, fogF * fogF * 0.90);\n" +

        "  if (uLinearOutput > 0.5) {\n" +
        "    fragColor = vec4(color * uExposure, alpha);\n" +
        "  } else {\n" +
        "    color = acesToneMap(color * uExposure);\n" +
        "    color = pow(color, vec3(1.0 / 2.2));\n" +
        "    fragColor = vec4(color, alpha);\n" +
        "  }\n" +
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

    /* ==================== 3. 大氣天空球 + 立體雙層雲海 + 繁星 Shader ==================== */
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
        "uniform float uStarAlpha, uTime, uExposure, uLinearOutput;\n" +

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
        "  col += uHorizon * exp(-abs(d.y) * 9.0) * 0.24;\n" +

        "  float sd = max(dot(d, normalize(uSunDir)), 0.0);\n" +
        "  col += uSunCol * pow(sd, 9.0) * 0.34;\n" +
        "  col += uSunCol * pow(sd, 160.0) * 1.95;\n" +

        "  if (d.y > 0.025) {\n" +
        "    vec2 cuv = d.xz / (d.y + 0.16) * 1.55 + vec2(uTime * 0.007, uTime * 0.0025);\n" +
        "    float n1 = fbm(cuv);\n" +
        "    float n2 = fbm(cuv + normalize(uSunDir).xz * 0.12);\n" +
        "    float c = smoothstep(0.46, 0.78, n1);\n" +
        "    float lit = clamp((n1 - n2) * 2.4 + 0.58, 0.18, 1.0);\n" +
        "    vec3 cloudDark = mix(uMid * 0.68, uHorizon * 0.75, 0.4);\n" +
        "    vec3 cloudLit = mix(uHorizon * 1.25, uSunCol * 1.35, pow(sd, 2.5) * 0.72);\n" +
        "    col = mix(col, mix(cloudDark, cloudLit, lit), c * smoothstep(0.025, 0.20, d.y) * (1.0 - uStarAlpha * 0.76) * 0.68);\n" +
        "  }\n" +

        "  if (uStarAlpha > 0.02 && d.y > 0.06) {\n" +
        "    vec2 sg = floor(d.xz / (d.y + 0.42) * 190.0);\n" +
        "    float st = hash21(sg);\n" +
        "    if (st > 0.990) {\n" +
        "      float tw = 0.55 + 0.45 * sin(uTime * 3.2 + st * 900.0);\n" +
        "      col += vec3(0.88, 0.94, 1.0) * uStarAlpha * tw * smoothstep(0.06, 0.30, d.y) * 1.45;\n" +
        "    }\n" +
        "  }\n" +

        "  if (uLinearOutput > 0.5) {\n" +
        "    fragColor = vec4(col * uExposure, 1.0);\n" +
        "  } else {\n" +
        "    col = col * uExposure;\n" +
        "    col = col / (col + vec3(1.0));\n" +
        "    col = pow(col, vec3(1.0 / 2.2));\n" +
        "    fragColor = vec4(col, 1.0);\n" +
        "  }\n" +
        "}\n";

    /* ==================== 4. 電影級 HDR Bloom 後處理管線 Shaders ==================== */
    public static final String POST_VERT =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "const vec2 POS[3] = vec2[3](vec2(-1.0, -1.0), vec2(3.0, -1.0), vec2(-1.0, 3.0));\n" +
        "out vec2 vUV;\n" +
        "void main() {\n" +
        "  vec2 p = POS[gl_VertexID];\n" +
        "  vUV = p * 0.5 + 0.5;\n" +
        "  gl_Position = vec4(p, 0.0, 1.0);\n" +
        "}\n";

    public static final String BLOOM_EXTRACT_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "in vec2 vUV;\n" +
        "out vec4 fragColor;\n" +
        "uniform sampler2D uSceneTex;\n" +
        "void main() {\n" +
        "  vec3 c = texture(uSceneTex, vUV).rgb;\n" +
        "  float b = dot(c, vec3(0.2126, 0.7152, 0.0722));\n" +
        "  float k = smoothstep(0.82, 1.45, b);\n" +
        "  fragColor = vec4(c * k, 1.0);\n" +
        "}\n";

    public static final String BLUR_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "in vec2 vUV;\n" +
        "out vec4 fragColor;\n" +
        "uniform sampler2D uTex;\n" +
        "uniform vec2 uDir;\n" +
        "void main() {\n" +
        "  const float w[5] = float[5](0.227027, 0.1945946, 0.1216216, 0.054054, 0.016216);\n" +
        "  vec3 res = texture(uTex, vUV).rgb * w[0];\n" +
        "  for (int i = 1; i < 5; i++) {\n" +
        "    vec2 off = uDir * float(i) * 1.4;\n" +
        "    res += texture(uTex, vUV + off).rgb * w[i];\n" +
        "    res += texture(uTex, vUV - off).rgb * w[i];\n" +
        "  }\n" +
        "  fragColor = vec4(res, 1.0);\n" +
        "}\n";

    public static final String COMPOSITE_FRAG =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "in vec2 vUV;\n" +
        "out vec4 fragColor;\n" +
        "uniform sampler2D uSceneTex;\n" +
        "uniform sampler2D uBloomTex;\n" +
        "uniform float uBloomStrength;\n" +
        "vec3 aces(vec3 x) {\n" +
        "  const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;\n" +
        "  return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);\n" +
        "}\n" +
        "void main() {\n" +
        "  vec3 hdr = texture(uSceneTex, vUV).rgb + texture(uBloomTex, vUV).rgb * uBloomStrength;\n" +
        "  vec3 col = aces(hdr);\n" +
        "  // 電影感柔和暗角\n" +
        "  vec2 d = vUV - 0.5;\n" +
        "  col *= 1.0 - dot(d, d) * 0.42;\n" +
        "  col = pow(max(col, vec3(0.0)), vec3(1.0 / 2.2));\n" +
        "  fragColor = vec4(col, 1.0);\n" +
        "}\n";
}
