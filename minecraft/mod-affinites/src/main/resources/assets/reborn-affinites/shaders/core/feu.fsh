#version 330
#extension GL_ARB_separate_shader_objects : require
// Couleurs prémultipliées : un pixel opaque couvre, un pixel sans opacité s'ajoute comme une lumière.
layout(location = 0) in vec4 vColor;
layout(location = 1) in vec2 vUv;
layout(location = 2) flat in float vT;
layout(location = 3) flat in float vGraine;
layout(location = 4) flat in int vMode;
layout(location = 5) flat in float vTaille;
layout(location = 6) flat in vec3 vN;
layout(location = 0) out vec4 fragColor;

const float GRAIN = 46.0;   // pixels par bloc : un peu plus fin que la peau du joueur

float h2(vec2 p) {
    p = fract(p * vec2(0.1031, 0.1030));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x);
}
float bruit(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p) { return bruit(p) * 0.62 + bruit(p * 2.1 + 7.3) * 0.38; }

// Trame 4 x 4, pour passer d'une couleur à l'autre sans dégradé lisse
const float TRAME[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);
float trame(vec2 px) {
    ivec2 p = ivec2(mod(px, 4.0));
    return (TRAME[p.y * 4 + p.x] + 0.5) / 16.0 - 0.5;
}

// Du bord au cœur : pourpre, rouge, orange, or, jaune, blanc chaud
const vec3 TONS[6] = vec3[6](vec3(0.45, 0.05, 0.06), vec3(0.78, 0.14, 0.06), vec3(0.96, 0.34, 0.07), vec3(1.0, 0.58, 0.12), vec3(1.0, 0.82, 0.30), vec3(1.0, 0.97, 0.74));

void flamme() {
    // Repère en blocs, posé sur une grille de pixels ; puis y de 0 à 1 et x à la même échelle
    vec2 px = floor(vUv * vec2(vTaille * vN.z, vTaille) * GRAIN) + 0.5, p = px / GRAIN / vTaille;
    float vent = vN.x, agite = vN.y, chaud = vColor.r, g = vGraine, y = p.y;
    // Le vide autour d'elle, plus de la moitié du rectangle : rien à y calculer.
    if (abs(p.x - vent * 0.85 * y * y) > 0.41 + 0.24 * agite) discard;
    float monte = (vT + g * 3.7) * (1.3 + 1.2 * agite);
    // Elle ondule de plus en plus vers la pointe, et se couche dans le vent
    float onde = (bruit(vec2(g * 5.1, y * 2.6 - monte)) - 0.5) * (0.20 + 0.40 * agite) + (bruit(vec2(g * 9.3 + 4.0, y * 6.0 - monte * 1.7)) - 0.5) * (0.07 + 0.08 * agite);
    float x = p.x - vent * 0.85 * y * y - onde * smoothstep(0.08, 0.7, y);
    float corps = 0.235 * sqrt(clamp(y * 5.5, 0.0, 1.0)) * pow(max(0.0, 1.0 - y), 0.8) * (1.0 + 0.16 * sin(y * 9.0 - monte * 4.0 + g)) + 0.004;
    // Le bord se déchire, surtout en haut
    float k = 1.0 - abs(x) / corps - (bruit(vec2(x * 9.0 + g, y * 4.2 - monte * 1.5)) - 0.3) * (0.25 + 1.5 * y * y + 0.5 * agite * y);
    if (k <= 0.0) discard;
    float c = k * (1.30 - 0.75 * y) + (bruit(vec2(x * 7.0 + g * 2.0, y * 4.0 - monte * 1.5)) - 0.5) * 0.30 + trame(px) * 0.05;
    vec3 ton = TONS[int(clamp(c * (4.6 + 1.6 * chaud), 1.6 * chaud * chaud, 5.0))];
    // Le pied bleuit, là où elle naît
    float pied = smoothstep(0.12, 0.0, y) * smoothstep(0.10, 0.0, abs(x));
    ton = mix(ton, vec3(0.30, 0.45, 0.98), pied * 0.7);
    float plein = vColor.a * (1.0 - 0.35 * pied);
    fragColor = vec4(ton * plein, plein * 0.92);
}


// Du creux à l'écume
const vec3 EAUX[6] = vec3[6](vec3(0.05, 0.16, 0.38), vec3(0.08, 0.30, 0.60), vec3(0.14, 0.48, 0.82), vec3(0.30, 0.70, 0.94), vec3(0.62, 0.90, 1.0), vec3(0.94, 1.0, 1.0));

// Une sphère d'eau. vN = (angle de la crête / pi, agitation, éclat de la crête)
void eau() {
    float G = GRAIN * vTaille;
    vec2 px = floor(vec2(vUv.x, vUv.y * 2.0 - 1.0) * G) + 0.5, p = px / G * 1.25;
    float r = length(p), a = atan(p.y, p.x), agite = vN.y, crete = vN.x * 3.14159;
    float ecart = abs(mod(a - crete + 9.42478, 6.28319) - 3.14159);
    // Le bord ondule ; la crête le soulève, l'agitation le cabosse
    float bord = 0.93 + 0.018 * sin(a * 5.0 + vT * 4.0) + 0.014 * sin(a * 8.0 - vT * 5.3) + 0.12 * exp(-ecart * ecart * 7.0) * vN.z
        + agite * (0.10 * sin(a * 3.0 + vT * 9.0) + 0.08 * sin(a * 7.0 - vT * 13.0));
    if (r > bord) discard;
    float q = r / bord, z = sqrt(max(0.0, 1.0 - q * q));
    vec3 n = vec3(p / max(bord, 0.01), z);
    // Des courants qui tournent dans la masse
    float tour = vT * 0.9 + 1.6 * z;
    vec2 s = mat2(cos(tour), -sin(tour), sin(tour), cos(tour)) * p / (0.55 + z * 0.8);
    float veine = abs(bruit(s * 1.9 + vec2(vT * 0.35, -vT * 0.2)) * 0.75 + bruit(s * 3.8 + 9.0) * 0.25 - 0.5) * 2.0;
    float lum = 0.22 + 0.36 * dot(n, normalize(vec3(-0.45, 0.72, 0.52))) + 0.17 * smoothstep(0.20, 0.0, veine) + 0.26 * smoothstep(0.72, 1.0, q);
    lum += vN.z * 0.75 * exp(-ecart * ecart * 6.0) * smoothstep(0.62, 0.95, q);
    // La lumière traverse et ressort en bas
    lum += 0.20 * smoothstep(0.75, 0.0, length(p - vec2(0.24, -0.48)));
    vec3 ton = EAUX[int(clamp((lum + trame(px) * 0.05) * 6.0, 0.0, 5.0))];
    vec2 eclat = abs(p - vec2(-0.36, 0.44));
    if (max(eclat.x, eclat.y * 1.5) < 0.12 || max(abs(p.x + 0.13), abs(p.y - 0.60)) < 0.045) ton = vec3(1.0);
    float plein = vColor.a * mix(0.62, 0.94, smoothstep(0.30, 0.95, q));
    fragColor = vec4(ton * vColor.rgb * plein, plein);
}

const vec3 ROCHES[5] = vec3[5](vec3(0.20, 0.13, 0.08), vec3(0.33, 0.23, 0.14), vec3(0.47, 0.34, 0.21), vec3(0.62, 0.46, 0.29), vec3(0.76, 0.60, 0.40));

// La face d'une pierre. Color = lumière de la face ; vN = (veines d'ambre, fantôme, pixels par demi-face / 16)
void pierre() {
    float N = max(2.0, floor(vN.z * 16.0 + 0.5));
    vec2 px = floor(vec2(vUv.x * 0.5 + 0.5, vUv.y) * N * 2.0), p = px / (N * 2.0);
    vec2 c = min(px, N * 2.0 - 1.0 - px);
    if (vN.y > 0.5) {
        // Sa place, qui attend : un contour en pointillés et un voile
        bool trait = min(c.x, c.y) < 1.0 && mod(px.x + px.y + floor(vT * 5.0), 4.0) < 2.0;
        float a = vColor.a * (trait ? 1.0 : 0.12);
        fragColor = vec4(vColor.rgb * a, a * 0.25);
        return;
    }
    float n = bruit(px * 0.42 + vGraine * 13.1) * 0.6 + h2(px + vGraine * 7.7) * 0.4;
    float ton = 0.7 + n * 2.7 + (c.y < 1.0 && px.y > N ? 0.9 : 0.0) - (c.y < 1.0 && px.y < N ? 1.1 : 0.0) - (c.x < 1.0 ? 0.35 : 0.0);
    vec3 col = ROCHES[int(clamp(ton, 0.0, 4.0))] * vColor.rgb;
    // Des fissures où couve le chakra de la terre
    float f = abs(bruit(px * 0.24 + vGraine * 3.3 + 40.0) - 0.5);
    float braise = vN.x * smoothstep(0.036, 0.012, f);
    col = mix(col, vec3(1.0, 0.74, 0.34), braise);
    fragColor = vec4(col * vColor.a, vColor.a * (1.0 - 0.4 * braise));
}

// Une feuille : 12 x 16 pixels, sa nervure, un bord denté
void feuille() {
    vec2 px = floor(vec2(vUv.x * 6.0, vUv.y * 16.0));
    float y = (px.y + 0.5) / 16.0, x = abs(px.x + 0.5);
    float l = y < 0.14 ? 0.6 : 5.6 * pow(sin(3.14159 * pow((y - 0.12) / 0.88, 0.72)), 0.8) + (mod(px.y, 3.0) < 1.0 ? 0.5 : -0.3);
    if (x > l) discard;
    float ton = x < 1.0 ? 1.28 : mod(px.y - x, 4.0) < 1.0 ? 1.12 : x > l - 1.0 ? 0.66 : 0.88 + 0.14 * h2(px + vGraine);
    if (px.x < 0.0) ton *= 0.88;
    fragColor = vec4(min(vColor.rgb * ton, 1.0) * vColor.a, vColor.a * (1.0 - 0.5 * vN.x));
}

void main() {
    if (vMode == 0) {
        flamme();
    } else if (vMode == 1) {
        // Halo : une lumière douce, sans bord
        float r = length(vec2(vUv.x, vUv.y * 2.0 - 1.0)), g = max(0.0, 1.0 - r);
        g = g * g * (3.0 - 2.0 * g);
        fragColor = vec4(vColor.rgb * g * vColor.a, 0.0);
    } else if (vMode == 2) {
        // Étincelle : un petit carré au cœur blanc
        vec2 q = abs(vec2(vUv.x, vUv.y * 2.0 - 1.0));
        float m = max(q.x, q.y);
        if (m > 0.5) { float g = max(0.0, 1.0 - length(q)); fragColor = vec4(vColor.rgb * g * 0.35 * vColor.a, 0.0); return; }
        vec3 c = m < 0.26 ? mix(vColor.rgb, vec3(1.0, 0.98, 0.86), 0.75) : vColor.rgb;
        fragColor = vec4(c * vColor.a, vColor.a * 0.8);
    } else if (vMode == 3) {
        // Fumée : une bouffée de pixels qui se défait avec l'âge (vN.y)
        vec2 px = floor(vec2(vUv.x, vUv.y * 2.0 - 1.0) * vTaille * 26.0) + 0.5, p = px / (vTaille * 26.0);
        float n = fbm(p * 2.3 + vec2(vGraine, vGraine * 0.7 - vT * 0.5));
        float d = 1.0 - length(p) - (n - 0.35) * (0.8 + 1.3 * vN.y);
        if (d + trame(px) * 0.10 < 0.06) discard;
        float ombre = 0.78 + 0.34 * step(0.5, n + p.y * 0.35 + trame(px) * 0.2);
        fragColor = vec4(vColor.rgb * ombre * vColor.a, vColor.a);
    } else if (vMode == 4) {
        // Souffle de vent : un trait effilé aux deux bouts, x de -1 à 1 dans la longueur
        float l = 1.0 - abs(vUv.x), e = 1.0 - abs(vUv.y * 2.0 - 1.0);
        float a = smoothstep(0.0, 0.5, l) * smoothstep(0.0, 0.7, e) * vColor.a;
        fragColor = vec4(vColor.rgb * a, a * 0.45);
    } else if (vMode == 5) {
        eau();
    } else if (vMode == 6) {
        // Un trait net : cœur clair, bord de couleur, lueur autour. vN.x = part opaque, vN.y = largeur du cœur, vN.z = son éclat
        float v = abs(vUv.y * 2.0 - 1.0), c = max(vN.y, 0.05);
        float g = max(0.0, 1.0 - v);
        vec3 col = v < c * 0.5 ? mix(vColor.rgb, vec3(1.0), vN.z) : v < c ? vColor.rgb : vColor.rgb * g * g * 0.45;
        fragColor = vec4(col * vColor.a, v < c ? vColor.a * vN.x : 0.0);
    } else if (vMode == 7) {
        pierre();
    } else if (vMode == 8) {
        feuille();
    } else if (vMode == 9) {
        // Un ruban de vent : des filets d'air qui courent dans sa longueur (vGraine = le rang du tronçon)
        float v = vUv.y * 2.0 - 1.0, l = vGraine + vUv.x * 0.5;
        float rang = floor(v * 7.0), filet = bruit(vec2(l * 0.42 + rang * 5.7 + vT * 6.0, rang * 3.1));
        float a = smoothstep(1.0, 0.55, abs(v)) * smoothstep(0.42, 0.72, filet) * vColor.a;
        fragColor = vec4(mix(vColor.rgb, vec3(1.0), smoothstep(0.66, 0.85, filet)) * a, a * 0.55);
    } else if (vMode == 10) {
        // Goutte : un pixel d'eau, clair en haut
        vec2 q = vec2(vUv.x, vUv.y * 2.0 - 1.0);
        if (max(abs(q.x), abs(q.y)) > 0.62) discard;
        fragColor = vec4(mix(vColor.rgb, vec3(1.0), q.y > 0.1 && q.x < 0.1 ? 0.7 : 0.0) * vColor.a, vColor.a * 0.85);
    } else {
        discard;
    }
}
