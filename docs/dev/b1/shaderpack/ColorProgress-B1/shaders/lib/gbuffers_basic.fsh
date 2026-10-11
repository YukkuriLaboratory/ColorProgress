/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_hsv_classify.glsl"

in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    color = glcolor;
    if (color.a < 0.1) discard;
    color = colorprogressApplyHsv(color, color);
    colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
}
