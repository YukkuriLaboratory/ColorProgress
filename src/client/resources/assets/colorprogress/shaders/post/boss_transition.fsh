#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
layout(std140) uniform TransitionConfig {
    float Strength;
    float Padding0;
    float Padding1;
    float Padding2;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec4 scene = texture(InSampler, texCoord);
    fragColor = vec4(mix(scene.rgb, vec3(1.0) - scene.rgb, Strength), scene.a);
}
