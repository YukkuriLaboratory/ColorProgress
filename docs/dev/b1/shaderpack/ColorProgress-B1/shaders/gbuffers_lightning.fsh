#version 330 compatibility
/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_hsv_classify.glsl"

in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    // The additive render type uses alpha for ray tips and the final fade.
    // Sampling unrelated textures or discarding low alpha would interrupt that fade.
    color = colorprogressApplyHsv(glcolor, glcolor);
    colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
}
