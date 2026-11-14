#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D MetaSampler;
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 meta = texture(MetaSampler, texCoord).rg;
    int category = int(round(meta.r * 255.0)) - 1;
    if (!(meta.g > 0.0 && category >= 0 && category < 16)) discard;
    fragColor = vec4(0.0);
}
