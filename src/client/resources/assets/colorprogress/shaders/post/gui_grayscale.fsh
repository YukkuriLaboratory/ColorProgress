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

const int DYE_COLOR_COUNT = 16;
const float MIN_SATURATION = 0.12;
const float MIN_VALUE = 0.08;
const float HUE_FULL_MATCH = 0.035;
const float HUE_NO_MATCH = 0.070;
const int GREEN_DYE_ID = 13;
const vec3 LILY_PAD_COLOR = vec3(0.1255, 0.5020, 0.1882);
const int PINK_DYE_ID = 6;
const int GRAY_DYE_ID = 7;
const float GRAY_MAX_SATURATION = 0.16;
// Measured lit foliage/grass and cherry petals; windows stay unchanged.
const vec3 FOLIAGE_HSV = vec3(89.0 / 360.0, 0.64, 1.0);
const vec3 GRASS_HSV = vec3(94.0 / 360.0, 0.40, 1.0);
const vec3 FOLIAGE_ITEM_HSV = vec3(102.0 / 360.0, 0.87, 1.0);
const vec3 CHERRY_SHADE_HSV = vec3(287.0 / 360.0, 0.40, 1.0);
const vec3 CHERRY_HSV = vec3(307.0 / 360.0, 0.40, 1.0);
const vec3 CHERRY_WARM_HSV = vec3(311.0 / 360.0, 0.54, 1.0);
// Warm reds and blonde highlights overlap dye hues; retain saturation to separate vivid orange.
const vec3 MUTED_RED_HSV = vec3(12.0 / 360.0, 0.62, 1.0);
const vec3 WARM_RED_HSV = vec3(14.0 / 360.0, 0.88, 1.0);
const vec3 BLONDE_HSV = vec3(29.0 / 360.0, 0.80, 1.0);
const vec3 PEACH_HSV = vec3(23.0 / 360.0, 0.36, 1.0);
// Pig skin texels (h 0-4 deg, sat .49-.55) sit closest to MUTED_RED; PINK anchor retakes them.
const vec3 PIG_PINK_HSV = vec3(4.0 / 360.0, 0.53, 1.0);

const vec3 DYE_COLORS[DYE_COLOR_COUNT] = vec3[](
    vec3(0.9765, 1.0000, 0.9961),
    vec3(0.9765, 0.5020, 0.1137),
    vec3(0.7804, 0.3059, 0.7412),
    vec3(0.2275, 0.7020, 0.8549),
    vec3(0.9961, 0.8471, 0.2392),
    vec3(0.5020, 0.7804, 0.1216),
    vec3(0.9529, 0.5451, 0.6667),
    vec3(0.2784, 0.3098, 0.3216),
    vec3(0.6157, 0.6157, 0.5922),
    vec3(0.0863, 0.6118, 0.6118),
    vec3(0.5373, 0.1961, 0.7216),
    vec3(0.2353, 0.2667, 0.6667),
    vec3(0.5137, 0.3294, 0.1961),
    vec3(0.3686, 0.4863, 0.0863),
    vec3(0.6902, 0.1804, 0.1490),
    vec3(0.1137, 0.1137, 0.1294)
);

vec3 rgbToHsv(vec3 rgb) {
    vec4 p = mix(vec4(rgb.bg, -1.0, 2.0 / 3.0), vec4(rgb.gb, 0.0, -1.0 / 3.0), step(rgb.b, rgb.g));
    vec4 q = mix(vec4(p.xyw, rgb.r), vec4(rgb.r, p.yzx), step(p.x, rgb.r));
    float delta = q.x - min(q.w, q.y);
    float epsilon = 1.0e-10;
    return vec3(abs(q.z + (q.w - q.y) / (6.0 * delta + epsilon)), delta / (q.x + epsilon), q.x);
}

float circularHueDistance(float firstHue, float secondHue) {
    float directDistance = abs(firstHue - secondHue);
    return min(directDistance, 1.0 - directDistance);
}

bool isUnlocked(int dyeId) {
    return (UnlockedMask & (1 << dyeId)) != 0;
}

float anchorWeight(vec3 hsv, vec3 anchor) {
    float distance = circularHueDistance(hsv.x, anchor.x);
    float hueWeight = 1.0 - smoothstep(HUE_FULL_MATCH, HUE_NO_MATCH, distance);
    float saturationSimilarity = 1.0 - smoothstep(0.35, 0.85, abs(hsv.y - anchor.y));
    return hueWeight * saturationSimilarity;
}

void considerAnchor(vec3 hsv, vec3 anchor, int dyeId, inout float bestDistance, inout vec3 bestAnchor, inout int bestDyeId) {
    float hueDistance = circularHueDistance(hsv.x, anchor.x);
    // Saturation separates foliage from lime and pastel cherry from magenta/purple.
    float saturationDistance = (hsv.y - anchor.y) * 0.25;
    float distance = hueDistance * hueDistance + saturationDistance * saturationDistance;
    if (distance < bestDistance) {
        bestDistance = distance;
        bestAnchor = anchor;
        bestDyeId = dyeId;
    }
}

int nearestDye(vec3 hsv, bool chromaticOnly) {
    float bestDistance = 2.0;
    vec3 bestAnchor = vec3(0.0);
    int bestDyeId = 0;
    for (int dyeId = 0; dyeId < DYE_COLOR_COUNT; ++dyeId) {
        vec3 dyeHsv = rgbToHsv(DYE_COLORS[dyeId]);
        // Only the GRAY fallback excludes neutral dyes; ordinary nearest-anchor decisions stay unchanged.
        if (dyeHsv.y < MIN_SATURATION || (chromaticOnly && (dyeId == 0 || dyeId == GRAY_DYE_ID || dyeId == 8 || dyeId == 15))) {
            continue;
        }

        considerAnchor(hsv, dyeHsv, dyeId, bestDistance, bestAnchor, bestDyeId);
        if (dyeId == GREEN_DYE_ID) {
            considerAnchor(hsv, rgbToHsv(LILY_PAD_COLOR), dyeId, bestDistance, bestAnchor, bestDyeId);
            considerAnchor(hsv, FOLIAGE_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
            considerAnchor(hsv, GRASS_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
            considerAnchor(hsv, FOLIAGE_ITEM_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
        }
        if (dyeId == PINK_DYE_ID) {
            considerAnchor(hsv, CHERRY_SHADE_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
            considerAnchor(hsv, CHERRY_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
            considerAnchor(hsv, CHERRY_WARM_HSV, dyeId, bestDistance, bestAnchor, bestDyeId);
        }
    }
    considerAnchor(hsv, MUTED_RED_HSV, 14, bestDistance, bestAnchor, bestDyeId);
    considerAnchor(hsv, WARM_RED_HSV, 14, bestDistance, bestAnchor, bestDyeId);
    considerAnchor(hsv, BLONDE_HSV, 4, bestDistance, bestAnchor, bestDyeId);
    considerAnchor(hsv, PEACH_HSV, 1, bestDistance, bestAnchor, bestDyeId);
    considerAnchor(hsv, PIG_PINK_HSV, PINK_DYE_ID, bestDistance, bestAnchor, bestDyeId);
    return bestDyeId;
}

float dyeHueWeight(vec3 hsv, int bestDyeId) {
    float weight = anchorWeight(hsv, rgbToHsv(DYE_COLORS[bestDyeId]));
    if (bestDyeId == 14) {
        weight = max(weight, anchorWeight(hsv, MUTED_RED_HSV));
        weight = max(weight, anchorWeight(hsv, WARM_RED_HSV));
    }
    if (bestDyeId == 4) weight = max(weight, anchorWeight(hsv, BLONDE_HSV));
    if (bestDyeId == 1) weight = max(weight, anchorWeight(hsv, PEACH_HSV));
    if (bestDyeId == GREEN_DYE_ID) {
        weight = max(weight, anchorWeight(hsv, rgbToHsv(LILY_PAD_COLOR)));
        weight = max(weight, anchorWeight(hsv, FOLIAGE_HSV));
        weight = max(weight, anchorWeight(hsv, GRASS_HSV));
    }
    if (bestDyeId == PINK_DYE_ID) {
        weight = max(weight, anchorWeight(hsv, CHERRY_SHADE_HSV));
        weight = max(weight, anchorWeight(hsv, CHERRY_HSV));
        weight = max(weight, anchorWeight(hsv, PIG_PINK_HSV));
    }
    return weight;
}

// Transfer ownership, not response strength: merely fading GRAY's weight leaves
// blue-gray body centers permanently gray until the all-colors bypass. Keeping
// the original response also matches HEAD when GRAY and the chromatic owner are
// both unlocked. The near-neutral side retains its previous GRAY behavior.
float unlockedHueWeight(vec3 hsv) {
    int dyeId = nearestDye(hsv, false);
    float weight = dyeHueWeight(hsv, dyeId);
    if (dyeId != GRAY_DYE_ID) return isUnlocked(dyeId) ? weight : 0.0;
    float chromaticShare = smoothstep(GRAY_MAX_SATURATION, GRAY_MAX_SATURATION + 0.08, hsv.y);
    float grayUnlocked = isUnlocked(GRAY_DYE_ID) ? 1.0 : 0.0;
    if (chromaticShare == 0.0) return weight * grayUnlocked;
    int chromaticDyeId = nearestDye(hsv, true);
    float chromaticUnlocked = isUnlocked(chromaticDyeId) ? 1.0 : 0.0;
    return weight * mix(grayUnlocked, chromaticUnlocked, chromaticShare);
}

void main() {
    vec4 scene = texture(InSampler, texCoord);
    if (Disabled == 1 || UnlockedMask == 65535) {
        fragColor = scene;
        return;
    }

    vec2 meta = texture(MetaSampler, texCoord).rg;
    int category = int(round(meta.r * 255.0)) - 1;
    if (meta.g > 0.0 && category >= 0 && category < DYE_COLOR_COUNT) {
        float luminance = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
        fragColor = isUnlocked(category) ? scene : vec4(vec3(luminance), scene.a);
        return;
    }

    vec3 hsv = rgbToHsv(scene.rgb);
    float chromaWeight = smoothstep(MIN_SATURATION, MIN_SATURATION + 0.08, hsv.y)
        * smoothstep(MIN_VALUE, MIN_VALUE + 0.08, hsv.z);
    float keepWeight = unlockedHueWeight(hsv) * chromaWeight;
    float luminance = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));

    fragColor = vec4(mix(vec3(luminance), scene.rgb, keepWeight), scene.a);
}
