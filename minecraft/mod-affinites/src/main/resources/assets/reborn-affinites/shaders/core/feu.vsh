#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
// Tout ce qui brûle, brille ou fume pendant l'épreuve (client scene/Feu.java).
// Color = teinte ou réglages du mode   UV0 = place dans l'image (x de -1 à 1, y de 0 à 1)   UV1 = (temps en 1/100 s, graine)
// UV2 = (mode, hauteur x 1000)   Normal = (vent, agitation, largeur / hauteur)
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;
layout(location = 0) out vec4 vColor;
layout(location = 1) out vec2 vUv;
layout(location = 2) flat out float vT;
layout(location = 3) flat out float vGraine;
layout(location = 4) flat out int vMode;
layout(location = 5) flat out float vTaille;
layout(location = 6) flat out vec3 vN;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vColor = Color;
    vUv = UV0;
    vT = float(UV1.x) / 100.0;
    vGraine = float(UV1.y);
    vMode = UV2.x;
    vTaille = float(UV2.y) / 1000.0;
    vN = Normal;
}
