#version 330
#extension GL_ARB_separate_shader_objects : require

// Reborn — shader de texte 26.3 modifié pour les effets plein écran (genjutsu, hémorragie…).
// Un titre écrit dans une couleur « marqueur » #FE00xx est étiré sur tout l'écran ;
// text.fsh dessine alors l'effet n° xx au lieu du caractère. Le reste du texte est inchangé.

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 3) in ivec2 UV2;
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
#ifdef IS_GUI
layout(location = 4) flat out int rbEffect;
layout(location = 5) out vec2 rbUV;
layout(location = 6) flat out float rbAspect;
layout(location = 7) flat out float rbPhase;
#endif

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;

#ifdef IS_GUI
    rbEffect = 0;
    rbUV = vec2(0.0);
    rbAspect = 1.0;
    rbPhase = -1.0;
    // couleur marqueur : rouge 254, bleu = numéro de l'effet (1 à 9),
    // vert = horloge envoyée par le serveur (0 = utiliser le temps du jeu)
    ivec3 c = ivec3(round(Color.rgb * 255.0));
    if (c.r == 254 && c.b >= 1 && c.b <= 9) {
        rbEffect = c.b;
        rbPhase = c.g > 0 ? float(c.g) : -1.0;
        int corner = gl_VertexIndex % 4;   // ordre des sommets d'un caractère : haut-gauche, bas-gauche, bas-droite, haut-droite
        vec2 p = corner == 0 ? vec2(-1.0, 1.0) : corner == 1 ? vec2(-1.0, -1.0) : corner == 2 ? vec2(1.0, -1.0) : vec2(1.0, 1.0);
        gl_Position = vec4(p * gl_Position.w, gl_Position.z, gl_Position.w);
        rbUV = p * 0.5 + 0.5;
        rbAspect = abs(ProjMat[1][1] / ProjMat[0][0]);   // projection orthographique de l'interface : 2/largeur, -2/hauteur
    }
#endif
}
