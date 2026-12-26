#version 330
#extension GL_ARB_separate_shader_objects : require

// Météo Reborn, première passe : les nappes (pluie, brume, rafales), calculées dans une image de 640 x 360 quelle que
// soit la taille de l'écran, puis étirées par post/meteo. Elles sont douces par nature : l'œil ne voit pas la différence,
// et une puce graphique intégrée fait six fois moins de pixels en 1600 x 900, seize fois moins en 1440p.
//
// Sortie, selon le type (paramètres décrits dans post/meteo) :
//   1 pluie          R eau qui ruisselle, G densité des voiles / 0,4
//   3 brume          R volutes des bords,  G densité des nappes / 0,85
//   4 et 5 tempêtes  R rafales

uniform sampler2D InSampler;       // jamais lu : donne la forme de l'écran (InSize)
uniform sampler2D ParamsSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) out vec4 fragColor;

// (hash12 de Dave Hoskins : pas de motif répété sur les coordonnées entières)
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec2(11.7, 5.3);
        a *= 0.5;
    }
    return v;
}

float fbm3(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec2(11.7, 5.3);
        a *= 0.5;
    }
    return v / 0.875;
}

void main() {
    vec4 p0 = texelFetch(ParamsSampler, ivec2(0, 0), 0);
    vec4 p1 = texelFetch(ParamsSampler, ivec2(1, 0), 0);
    int type = int(round(p0.r * 255.0));
    float I = p0.g;
    float t = (round(p0.b * 255.0) + round(p0.a * 255.0) * 256.0 + round(p1.r * 255.0) * 65536.0) / 60.0;

    vec2 uv = texCoord;
    vec2 q = uv * vec2(InSize.x / InSize.y, 1.0);
    // caméra (pixel 3 : lacet et tangage, pixel 1 G : champ de vision) — les nappes, voiles et volutes sont accrochés au
    // monde : en tournant la tête, ils défilent comme le décor ; la hauteur « sol » suit l'horizon (yv)
    vec4 p3 = texelFetch(ParamsSampler, ivec2(3, 0), 0);
    float fov = radians(max(30.0, p1.g * 180.0));
    float lacet = radians((round(p3.r * 255.0) * 256.0 + round(p3.g * 255.0)) / 65535.0 * 3600.0);
    float tangage = radians((round(p3.b * 255.0) * 256.0 + round(p3.a * 255.0)) / 65535.0 * 180.0 - 90.0);
    vec2 qm = q + vec2(lacet, -tangage) / fov;
    float yv = clamp(uv.y - tangage / fov, -1.0, 2.0);

    vec2 nappes = vec2(0.0);
    if (type == 1) {
        // eau qui ruisselle sur les bords de l'objectif
        nappes.x = fbm3(vec2(q.x * 16.0, q.y * 1.2 + t * 0.9));
        // voiles de pluie qui descendent et dérivent avec le vent, bruine au ras du sol
        vec2 w = vec2(fbm(qm * 0.9 + vec2(-t * 0.2, t * 0.3)), fbm(qm * 0.9 + vec2(3.7, t * 0.25)));
        float voile = fbm(vec2(qm.x * 2.2 + qm.y * 0.35, qm.y * 0.9) + w * 1.4 + vec2(-t * 0.25, t * 1.1));
        float bruine = fbm3(vec2(qm.x * 1.5 - t * 0.3, qm.y * 6.0 + t * 0.6));
        float sol = smoothstep(0.9, 0.0, yv);
        nappes.y = (I * 0.04
                  + I * (0.1 + 0.14 * sol) * smoothstep(0.4, 0.75, voile)
                  + I * 0.1 * sol * smoothstep(0.5, 0.8, bruine)) / 0.4;
    } else if (type == 3) {
        // volutes qui dérivent lentement sur les bords de l'écran
        nappes.x = smoothstep(0.3, 0.7, fbm(q * 1.6 + vec2(t * 0.03, -t * 0.01)));
        // volutes et nappes rampantes près du sol
        float v1 = fbm(qm * vec2(0.9, 1.8) + vec2(t * 0.025, t * 0.006));
        float v2 = fbm(qm * vec2(2.0, 3.6) + vec2(-t * 0.04, 0.0) + v1 * 1.3);
        float nappe = fbm3(vec2(qm.x * 1.2 + t * 0.05, qm.y * 5.0 + v1 * 1.5));
        float sol = smoothstep(0.75, 0.0, yv);
        nappes.y = (I * (0.1 + 0.4 * sol) * smoothstep(0.4, 0.78, v2 * 0.6 + v1 * 0.6)
                  + I * 0.3 * sol * smoothstep(0.45, 0.8, nappe)) / 0.85;
    } else if (type == 4 || type == 5) {
        // rafales : nappes étirées dans le sens du vent qui balaient l'écran
        nappes.x = smoothstep(0.45, 0.85, fbm3(vec2(qm.x * 0.8 - t * (type == 4 ? 0.9 : 1.3), qm.y * 3.5 + qm.x * 0.6)));
    }
    fragColor = vec4(clamp(nappes, 0.0, 1.0), 0.0, 1.0);
}
