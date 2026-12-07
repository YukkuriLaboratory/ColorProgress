/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_classify.glsl"

in vec4 glcolor;

#ifdef COLORPROGRESS_SKY_BACKGROUND
uniform int renderStage;

// The Overworld sky background (day dome, sunset glow and the dark disc below the horizon) is judged as LIGHT_BLUE
// instead of by its hue. Stars, drawn by this same program, and the sun, moon and clouds keep the HSV guess.
const int COLORPROGRESS_SKY_COLOR_ID = COLORPROGRESS_COLOR_ID_BASE + 3;
#endif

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
#ifdef COLORPROGRESS_SKY_BACKGROUND
    if (renderStage == MC_RENDER_STAGE_SKY || renderStage == MC_RENDER_STAGE_SUNSET || renderStage == MC_RENDER_STAGE_VOID) {
        vec4 unlit = color;
        vec2 flags = colorprogressApply(COLORPROGRESS_SKY_COLOR_ID, unlit, color);
        colorprogressData = vec4(flags.x, flags.y, 0.0, 1.0);
        return;
    }
#endif
    color = colorprogressApplyHsv(color, color);
    colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
}
