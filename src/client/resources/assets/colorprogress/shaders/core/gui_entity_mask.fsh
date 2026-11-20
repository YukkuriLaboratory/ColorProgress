#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 6) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

// COLORPROGRESS_CATEGORY (dye ordinal + 1) is a per-pipeline define; same cutout as the armor pipelines.
void main() {
    if (texture(Sampler0, texCoord0).a < 0.1) discard;
    fragColor = vec4(float(COLORPROGRESS_CATEGORY) / 255.0, 1.0, 0.0, 1.0);
}
