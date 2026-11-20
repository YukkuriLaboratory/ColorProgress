/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_classify.glsl"

in vec4 glcolor;

// -1 in every Basic program. The ColorProgress client mod rewrites this exact line to the lead's color id
// only while Iris compiles the vanilla leash program (name "leash"): the leash string has no entity or item
// id of its own, and other Basic geometry (lines, debug shapes) must keep the HSV guess.
const int COLORPROGRESS_LEASH_COLOR_ID = -1;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    color = glcolor;
    if (color.a < 0.1) discard;
    if (colorprogressIsColorId(COLORPROGRESS_LEASH_COLOR_ID)) {
        vec4 unlit = color;
        vec2 flags = colorprogressApply(COLORPROGRESS_LEASH_COLOR_ID, unlit, color);
        colorprogressData = vec4(flags.x, flags.y, 0.0, 1.0);
        return;
    }
    color = colorprogressApplyHsv(color, color);
    colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
}
