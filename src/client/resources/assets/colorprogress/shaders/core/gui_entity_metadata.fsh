#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

// Sampler0 is the equipment mask of a GUI entity (R = dye ordinal + 1, G = coverage), see gui_entity_mask.fsh.
void main() {
    vec2 mask = texture(Sampler0, texCoord0).rg;
    if (mask.g <= 0.0) discard;
    fragColor = vec4(mask.r, 1.0, 0.0, 1.0);
}
