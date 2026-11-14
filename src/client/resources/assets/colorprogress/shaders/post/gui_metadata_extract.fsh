#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D MetaSampler;
layout(std140) uniform ColorProgressConfig {
    int UnlockedMask;
    int Disabled;
    int Padding0;
    int Padding1;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    // Keep validity/classification identical to gui_grayscale.fsh:152-157.
    vec2 meta = texture(MetaSampler, texCoord).rg;
    int category = int(round(meta.r * 255.0)) - 1;
    if (!(meta.g > 0.0 && category >= 0 && category < 16)) discard;
    vec4 scene = texture(InSampler, texCoord);
    float luminance = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    // GUI RGB already carries its coverage. Never multiply by meta.g or scene.a again.
    fragColor = (UnlockedMask & (1 << category)) != 0 ? scene : vec4(vec3(luminance), scene.a);
}
