#version 330
#extension GL_ARB_separate_shader_objects : require

// Reborn — shader de texte 26.3 modifié : voir text.vsh. Les effets sont dans include/reborn_effets.glsl.

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>
#ifdef IS_GUI
#include <minecraft:globals.glsl>
#include <minecraft:reborn_effets.glsl>
#endif

uniform sampler2D Sampler0;

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
#ifdef IS_GUI
layout(location = 4) flat in int rbEffect;
layout(location = 5) in vec2 rbUV;
layout(location = 6) flat in float rbAspect;
layout(location = 7) flat in float rbPhase;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    #if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)

    #ifdef OIT_ACCUMULATE
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

void main() {
    #if defined(IS_GUI) && !defined(OIT_ALPHA_ONLY)
    if (rbEffect > 0) {
        // l'alpha du titre sert de ligne de temps (fondu d'entrée) et de fermeture (fondu de sortie)
        // horloge du serveur (vert de la couleur, 0,1 s par pas, boucle de 25,5 s) sinon temps du jeu (cycle de 24000 ticks)
        float t = rbPhase >= 0.0 ? rbPhase * 0.1 : GameTime * 1200.0;
        fragColor = rb_effet(rbEffect, rbUV, rbAspect, t, vertexColor.a);
        return;
    }
    #endif

    #ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
    #else
    vec4 texColor = texture(Sampler0, texCoord0);
    #endif

    vec4 color = texColor * vertexColor * ColorModulator;

    if (color.a < 0.1) {
        discard;
    }

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
