#ifndef REBORN_EFFETS_GLSL
#define REBORN_EFFETS_GLSL

// Reborn — effets plein écran dessinés en temps réel (aucune image).
//   1 : Ketsuryûgan — paupières (traits rouges) -> les yeux s'ouvrent -> pupille violette -> larmes de sang
//   2 : vision de sang — le cadre de sang s'ouvre, teinte rose, fumée rouge et filaments sur les bords
//   3 : fermeture — noir traversé de deux traits rouges
//   4 : Byakugan — veines autour du regard, vision pâle bleutée
// uv : 0..1 sur l'écran (0,0 en bas à gauche) ; aspect = largeur / hauteur ; t = temps en secondes ;
// prog = alpha du titre : pendant le fondu d'entrée il monte de 0 à 1 et sert de ligne de temps à l'animation,
//        pendant le fondu de sortie il redescend (fermeture).
// Retour : couleur + opacité finale.

float rb_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float rb_noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(rb_hash(i), rb_hash(i + vec2(1.0, 0.0)), u.x),
               mix(rb_hash(i + vec2(0.0, 1.0)), rb_hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float rb_fbm(vec2 p, int oct) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 6; i++) {
        if (i >= oct) break;
        v += a * rb_noise(p);
        p = p * 2.02 + vec2(17.1, 9.2);
        a *= 0.5;
    }
    return v;
}

float rb_segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a, ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

vec2 rb_rot(vec2 q, float a) {
    return vec2(q.x * cos(a) - q.y * sin(a), q.x * sin(a) + q.y * cos(a));
}

// fond « fumée de nuit » bleu marine, comme dans la vidéo
vec3 rb_fond_nuit(vec2 p, float t) {
    vec2 w = vec2(rb_fbm(p * 1.6 + vec2(t * 0.03, 0.0), 4), rb_fbm(p * 1.6 + vec2(5.2, -t * 0.02), 4));
    float n = rb_fbm(p * 2.2 + w * 1.5, 5);
    vec3 col = mix(vec3(0.018, 0.02, 0.045), vec3(0.09, 0.1, 0.19), smoothstep(0.35, 0.85, n));
    col += vec3(0.05, 0.05, 0.1) * smoothstep(0.6, 0.95, rb_fbm(p * 4.0 - w, 4)) * 0.6;
    return col * (1.0 - 0.55 * smoothstep(0.35, 1.0, length(p * vec2(0.8, 1.2))));
}

// ------------------------------------------------------------------ 1 : Ketsuryûgan
vec3 rb_oeil(vec2 p, vec2 c, float side, float t, float prog, vec3 col) {
    float w = 0.27, h = 0.185;
    float ouvre = smoothstep(0.22, 0.42, prog);
    float pupil = smoothstep(0.42, 0.56, prog);
    float larme = smoothstep(0.55, 0.97, prog);
    vec2 q = rb_rot(p - c, side * 0.16);                       // coins extérieurs relevés
    float hx = h * max(ouvre, 0.012);
    float prof = 1.0 - pow(abs(q.x) / w, 2.2);                  // amande pointue
    float lens = abs(q.y) - hx * max(prof, 0.0);                // < 0 dans l'œil
    float inside = step(lens, 0.0) * step(abs(q.x), w);
    float bord = abs(lens) + max(abs(q.x) - w, 0.0);

    // paupière / contour lumineux + halo
    float lid = smoothstep(0.0, 0.18, prog);
    col += vec3(1.0, 0.12, 0.2) * exp(-bord * 55.0) * 0.9 * lid;
    col += vec3(0.85, 0.05, 0.12) * exp(-bord * 14.0) * 0.35 * lid;
    if (inside > 0.5 && ouvre > 0.0) {
        float k = clamp(-lens / hx, 0.0, 1.0);
        vec3 sclere = mix(vec3(0.88, 0.2, 0.3), vec3(0.98, 0.5, 0.56), smoothstep(0.0, 0.7, k));
        col = mix(col, sclere, smoothstep(0.0, 0.25, ouvre));
        // iris noir, coupé par les paupières
        float ri = length(p - c);
        float rIris = 0.125;
        if (ri < rIris) {
            vec3 iris = mix(vec3(0.015, 0.012, 0.03), vec3(0.18, 0.02, 0.06), smoothstep(rIris * 0.75, rIris, ri));
            col = iris;
            // pupille : bâtonnet horizontal violet arrondi
            vec2 s = (p - c) / 0.017;
            float d = length(max(abs(s) - vec2(1.7, 0.0), 0.0));
            float pulse = 0.85 + 0.15 * sin(t * 4.0);
            col += vec3(0.68, 0.45, 1.0) * smoothstep(1.15, 0.85, d) * pupil;
            col += vec3(0.55, 0.3, 1.0) * exp(-max(d - 1.0, 0.0) * 1.3) * 0.55 * pupil * pulse;
        }
        col = mix(col, vec3(1.0, 0.55, 0.62), smoothstep(-0.006, 0.0, lens) * 0.7);
    }
    // larme de sang : une goutte naît sous l'œil puis un trait fin coule jusqu'en bas de l'écran
    vec2 a = c + vec2(side * 0.012, -h * 0.98);
    float bas = -0.52;
    float fin = mix(a.y, bas, larme);
    float dl = rb_segment(p, a, vec2(a.x, fin));
    float actif = step(0.001, larme);
    col = mix(col, vec3(0.9, 0.12, 0.2), smoothstep(0.0028, 0.0012, dl) * actif);
    col += vec3(0.9, 0.05, 0.12) * exp(-dl * 380.0) * 0.35 * actif;
    float goutte = smoothstep(0.0075, 0.004, length((p - vec2(a.x, fin)) * vec2(1.0, 0.7))) * actif * (1.0 - step(0.999, larme));
    col = mix(col, vec3(0.95, 0.15, 0.22), goutte);
    // gouttes qui continuent de glisser le long du trait
    float g = fract(t * 0.7 + side * 0.37);
    float gy = mix(a.y, bas, g);
    col += vec3(1.0, 0.35, 0.4) * smoothstep(0.006, 0.0, length(p - vec2(a.x, gy))) * step(0.999, larme);
    return col;
}

vec4 rb_ketsuryugan(vec2 uv, float aspect, float t, float prog) {
    vec2 p = (uv - 0.5) * vec2(aspect, 1.0);
    vec3 col = rb_fond_nuit(p, t);
    col = rb_oeil(p, vec2(-0.42, 0.08), -1.0, t, prog, col);
    col = rb_oeil(p, vec2(0.42, 0.08), 1.0, t, prog, col);
    // apparition depuis le noir au tout début
    float a = smoothstep(0.0, 0.08, prog);
    return vec4(col, a);
}

// ------------------------------------------------------------------ 2 : vision de sang
vec4 rb_vision_sang(vec2 uv, float aspect, float t, float prog) {
    vec2 p = (uv - 0.5) * vec2(aspect, 1.0);
    // distance au bord : rectangle aux coins arrondis (le sang s'accumule dans les coins)
    vec2 b = abs(uv - 0.5) * 2.0;
    float bordD = max(pow(pow(b.x, 4.0) + pow(b.y, 4.0), 0.25), length(b) * 0.82);
    // fumée de sang lisse, qui coule lentement
    vec2 wq = p * 1.8;
    vec2 warp = vec2(rb_fbm(wq + vec2(0.0, t * 0.12), 4), rb_fbm(wq + vec2(4.3, -t * 0.1), 4));
    float n = rb_fbm(wq * 1.3 + warp * 1.8 + vec2(t * 0.05, -t * 0.08), 4);
    // le cadre s'ouvre pendant le fondu d'entrée (et se referme au fondu de sortie)
    float ouverture = mix(-0.2, 0.79, smoothstep(0.0, 1.0, prog));
    float cadre = smoothstep(ouverture - 0.05, ouverture + 0.2, bordD + (n - 0.5) * 0.3);
    // filaments rouge vif : lignes fines là où la fumée tourbillonne
    float dn = abs(n - 0.52) / max(fwidth(n), 1e-4);
    float fil = (smoothstep(1.4, 0.0, dn) * 0.8 + smoothstep(6.0, 0.0, dn) * 0.25) * smoothstep(ouverture - 0.08, ouverture + 0.25, bordD);
    vec3 fumee = mix(vec3(0.22, 0.0, 0.02), vec3(0.62, 0.02, 0.06), smoothstep(0.3, 0.75, n));
    fumee = mix(fumee, vec3(0.08, 0.0, 0.01), smoothstep(0.65, 0.9, warp.x) * 0.7);   // masses plus sombres
    fumee += vec3(0.95, 0.16, 0.16) * fil;
    // centre : teinte rose-violacée légère
    vec3 teinte = vec3(0.8, 0.36, 0.62);
    float aTeinte = 0.3 * smoothstep(0.0, 0.6, prog);
    vec3 col = mix(teinte, fumee, cadre);
    float a = max(aTeinte, max(cadre * 0.96, fil * 0.9));
    return vec4(col, a);
}

// ------------------------------------------------------------------ 3 : fermeture
vec4 rb_fermeture(vec2 uv, float aspect, float t, float prog) {
    vec2 p = (uv - 0.5) * vec2(aspect, 1.0);
    vec3 col = rb_fond_nuit(p, t) * 0.6;
    for (int i = 0; i < 2; i++) {
        float s = i == 0 ? -1.0 : 1.0;
        vec2 c = vec2(s * 0.42, 0.08);
        vec2 dir = rb_rot(vec2(1.0, 0.0), s * 0.16);
        float d = rb_segment(p, c - dir * 0.27, c + dir * 0.27);
        col += vec3(1.0, 0.12, 0.2) * (smoothstep(0.0035, 0.0, d) + exp(-d * 55.0) * 0.45);
    }
    return vec4(col, prog);
}

// ------------------------------------------------------------------ 4 : Byakugan (voile maintenu, très discret)
// Un léger voile froid sur les bords et quelques veines très fines et pâles près des tempes, qui ondulent lentement.
// Le centre de l'écran n'est pas touché. Animations en boucle de 6,4 s (horloge du serveur : 25,5 s).
vec4 rb_byakugan(vec2 uv, float aspect, float t, float prog) {
    vec2 p = (uv - 0.5) * vec2(aspect, 1.0);
    float respire = 0.5 + 0.5 * sin(t * 6.2831853 / 6.4);
    // voile froid, uniquement près des bords
    vec2 b = abs(uv - 0.5) * 2.0;
    float bordD = max(pow(pow(b.x, 4.0) + pow(b.y, 4.0), 0.25), length(b) * 0.8);
    float voile = smoothstep(0.76, 1.05, bordD) * (0.10 + 0.04 * respire);
    // veines fines aux tempes
    float v = 0.0;
    for (int i = 0; i < 2; i++) {
        float s = i == 0 ? -1.0 : 1.0;
        vec2 q = p - vec2(s * aspect * 0.5, 0.05);
        float r = length(q), a = atan(q.y, q.x);
        float n = rb_fbm(vec2(a * 2.2 + s * 1.3, r * 2.4 - t * 0.08), 3);
        float ligne = smoothstep(1.1, 0.0, abs(n - 0.5) / max(fwidth(n), 1e-4));
        v = max(v, ligne * smoothstep(0.4, 0.08, r));
    }
    float a = max(voile, v * (0.17 + 0.07 * respire));
    vec3 col = mix(vec3(0.82, 0.88, 0.96), vec3(0.74, 0.82, 0.95), step(voile, v * 0.1));
    return vec4(col, a * prog);
}

vec4 rb_effet(int id, vec2 uv, float aspect, float t, float prog) {
    if (id == 1) return rb_ketsuryugan(uv, aspect, t, prog);
    if (id == 2) return rb_vision_sang(uv, aspect, t, prog);
    if (id == 4) return rb_byakugan(uv, aspect, t, prog);
    return rb_fermeture(uv, aspect, t, prog);
}

#endif
