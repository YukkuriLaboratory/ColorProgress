#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;
void main() {
    if (texture(Sampler0, texCoord0).a * vertexColor.a < 0.1) discard;
    fragColor = vec4(0.0);
}
