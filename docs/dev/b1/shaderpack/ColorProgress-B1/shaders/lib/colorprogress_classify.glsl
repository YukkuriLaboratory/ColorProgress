#include "/lib/colorprogress_hsv_classify.glsl"

const int COLORPROGRESS_ALTAR_ID = 10001;
const int COLORPROGRESS_COLOR_ID_BASE = 20000;
const int COLORPROGRESS_COLOR_COUNT = 16;

// Real color ids only: unregistered (-1/65535), reset (0) and Iris's block-item id (1) are not colors.
bool colorprogressIsColorId(int id) {
    return id >= COLORPROGRESS_COLOR_ID_BASE && id < COLORPROGRESS_COLOR_ID_BASE + COLORPROGRESS_COLOR_COUNT;
}

bool colorprogressIsUnlocked(int dyeId) {
    return (UNLOCKED_MASK & (1 << dyeId)) != 0;
}

float colorprogressLuminance(vec3 rgb) {
    return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
}

// `unlit` is the texture color before the lightmap; HSV fallbacks must judge it
// so unlocked colors are not lost to dark lighting.
vec2 colorprogressApply(int id, vec4 unlit, inout vec4 color) {
#if defined(COLORPROGRESS_GRAYSCALE_DISABLED) && COLORPROGRESS_GRAYSCALE_DISABLED
    return vec2(0.0, 1.0);
#endif
    if (id == COLORPROGRESS_ALTAR_ID) return vec2(1.0, 1.0);

    int dye = id - COLORPROGRESS_COLOR_ID_BASE;
    if (dye < 0 || dye >= COLORPROGRESS_COLOR_COUNT) {
        color = colorprogressApplyHsv(unlit, color);
        return vec2(0.0, 1.0);
    }

    if (!colorprogressIsUnlocked(dye)) {
        color.rgb = vec3(colorprogressLuminance(color.rgb));
    }
    return vec2(0.0, 1.0);
}
