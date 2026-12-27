#version 330
#extension GL_ARB_separate_shader_objects : require
// L'air tremble au-dessus des flammes. Au plus trois foyers, écrits par scene/Chaleur.java dans une image de 8 x 1 :
// pixel 0 = temps (R, G) ; puis deux pixels par foyer : place à l'écran (RG, BA), puis largeur (RG), force (B).
uniform sampler2D InSampler;
uniform sampler2D FoyersSampler;
layout(location = 0) in vec2 texCoord;
layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};
layout(location = 0) out vec4 fragColor;

float deux(vec2 v) { return (v.x * 255.0 * 256.0 + v.y * 255.0) / 65535.0; }

void main() {
    float t = deux(texelFetch(FoyersSampler, ivec2(0, 0), 0).rg) * 62.8318, rapport = OutSize.x / OutSize.y;
    vec2 uv = texCoord;
    for (int i = 0; i < 3; i++) {
        vec4 a = texelFetch(FoyersSampler, ivec2(1 + i * 2, 0), 0), b = texelFetch(FoyersSampler, ivec2(2 + i * 2, 0), 0);
        if (b.b < 0.004) continue;
        vec2 c = vec2(deux(a.rg), deux(a.ba)) * 2.0 - 0.5;
        float l = deux(b.rg);
        // Colonne d'air : naît à la pointe de la flamme, s'élargit et se calme en montant
        vec2 d = vec2((texCoord.x - c.x) * rapport, texCoord.y - c.y) / max(l, 0.001);
        float haut = clamp(d.y / 5.0, 0.0, 1.0), large = 0.55 + 0.9 * haut;
        float m = smoothstep(large, large * 0.35, abs(d.x)) * smoothstep(0.0, 0.10, haut) * (1.0 - smoothstep(0.45, 1.0, haut)) * b.b;
        // Vitesses entières : l'image du temps boucle sans à-coup
        float o = sin(d.y * 3.1 - t * 11.0) + 0.6 * sin(d.y * 5.7 - t * 17.0 + d.x * 2.0) + 0.4 * sin(d.x * 6.0 + t * 7.0);
        uv.x += o * m * l * 0.055 / rapport;
        uv.y += cos(d.y * 2.3 - t * 9.0 + d.x * 3.0) * m * l * 0.03;
    }
    fragColor = vec4(texture(InSampler, uv).rgb, 1.0);
}
