#version 330 compatibility

uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform float fogStart;
uniform float fogEnd;
uniform vec3 fogColor;
uniform float darknessFactor;
uniform float blindness;

const bool colortex1Clear = true;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);

in vec2 texcoord;
layout(location = 0) out vec4 color;

void main() {
    color = texture(colortex0, texcoord);
    // Iris exposes vanilla's environmental fog distances, including the gradual
    // onset of Darkness and blindness. Reconstruct world depth so nearby objects
    // stay visible while distant terrain and the sky fade to the adjusted fog color.
    if (darknessFactor > 0.0 || blindness > 0.0) {
        float depth = texture(depthtex0, texcoord).r;
        vec4 viewPosition = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        float distance = length(viewPosition.xyz / viewPosition.w);
        float fog = smoothstep(fogStart, max(fogEnd, fogStart + 0.0001), distance);
        color.rgb = mix(color.rgb, fogColor, fog);
    }
}
