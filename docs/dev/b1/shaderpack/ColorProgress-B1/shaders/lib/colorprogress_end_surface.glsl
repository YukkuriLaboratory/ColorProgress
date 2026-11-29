// Included after colorprogress_classify.glsl, block entity programs only.
//
// With a shader pack Iris draws an end portal / end gateway as one textured quad (the end_portal.png texture) instead
// of vanilla's layered starfield, which no HSV rule can classify. This recomputes vanilla's
// rendertype_end_portal.fsh (26.3): the end sky texture times COLORS[0] plus one end_portal.png layer per color,
// 15 layers for the portal and 16 for the gateway, each projected from the screen position. The fog term is not
// reproduced.
//
// The ids are the ones of block.properties: base + the dye ordinal the block resolves to (override included).
const int COLORPROGRESS_END_PORTAL_ID_BASE = 50000;
const int COLORPROGRESS_END_GATEWAY_ID_BASE = 50100;

// The end sky is bound to the noisetex sampler by shaders.properties: Iris only binds a custom texture to a sampler
// name it knows, and the pack has no other use for noisetex.
uniform sampler2D noisetex;
uniform float frameTimeCounter;
uniform float viewWidth;
uniform float viewHeight;

const vec3[] COLORPROGRESS_END_COLORS = vec3[](
    vec3(0.022087, 0.098399, 0.110818),
    vec3(0.011892, 0.095924, 0.089485),
    vec3(0.027636, 0.101689, 0.100326),
    vec3(0.046564, 0.109883, 0.114838),
    vec3(0.064901, 0.117696, 0.097189),
    vec3(0.063761, 0.086895, 0.123646),
    vec3(0.084817, 0.111994, 0.166380),
    vec3(0.097489, 0.154120, 0.091064),
    vec3(0.106152, 0.131144, 0.195191),
    vec3(0.097721, 0.110188, 0.187229),
    vec3(0.133516, 0.138278, 0.148582),
    vec3(0.070006, 0.243332, 0.235792),
    vec3(0.196766, 0.142899, 0.214696),
    vec3(0.047281, 0.315338, 0.321970),
    vec3(0.204675, 0.390010, 0.302066),
    vec3(0.080955, 0.314821, 0.661491)
);

const mat4 COLORPROGRESS_END_SCALE_TRANSLATE = mat4(
    0.5, 0.0, 0.0, 0.25,
    0.0, 0.5, 0.0, 0.25,
    0.0, 0.0, 1.0, 0.0,
    0.0, 0.0, 0.0, 1.0
);

// 15 for an end portal id, 16 for an end gateway id, 0 for anything else.
int colorprogressEndSurfaceLayers(int id) {
    if (id >= COLORPROGRESS_END_PORTAL_ID_BASE && id < COLORPROGRESS_END_PORTAL_ID_BASE + COLORPROGRESS_COLOR_COUNT) return 15;
    if (id >= COLORPROGRESS_END_GATEWAY_ID_BASE && id < COLORPROGRESS_END_GATEWAY_ID_BASE + COLORPROGRESS_COLOR_COUNT) return 16;
    return 0;
}

// The plain color id of an end surface id, the one colorprogressApply judges.
int colorprogressEndSurfaceColorId(int id) {
    int base = id >= COLORPROGRESS_END_GATEWAY_ID_BASE ? COLORPROGRESS_END_GATEWAY_ID_BASE : COLORPROGRESS_END_PORTAL_ID_BASE;
    return COLORPROGRESS_COLOR_ID_BASE + (id - base);
}

// Vanilla's row-vector matrices, ported unchanged. The projective texture coordinate of the vanilla vertex shader
// is (uv, z, 1) after the perspective division, and z never reaches xy, so the screen uv stands in for it.
mat4 colorprogressEndPortalLayer(float layer, float gameTime) {
    mat4 translate = mat4(
        1.0, 0.0, 0.0, 17.0 / layer,
        0.0, 1.0, 0.0, (2.0 + layer / 1.5) * (gameTime * 1.5),
        0.0, 0.0, 1.0, 0.0,
        0.0, 0.0, 0.0, 1.0
    );
    float angle = radians((layer * layer * 4321.0 + layer * 9.0) * 2.0);
    mat2 rotate = mat2(cos(angle), -sin(angle), sin(angle), cos(angle));
    mat2 scale = mat2((4.5 - layer / 4.0) * 2.0);
    return mat4(scale * rotate) * translate * COLORPROGRESS_END_SCALE_TRANSLATE;
}

// Vanilla samples with repeat wrapping; texelFetch keeps this independent of the sampler state Iris binds.
vec3 colorprogressRepeatTexel(sampler2D tex, vec2 uv) {
    ivec2 size = textureSize(tex, 0);
    ivec2 texel = min(ivec2(floor(fract(uv) * vec2(size))), size - 1);
    return texelFetch(tex, texel, 0).rgb;
}

// `layerTexture` is end_portal.png. Vanilla's game time is the world time over 24000 ticks; frameTimeCounter runs
// in seconds, so the animation has the same speed and its own phase.
vec3 colorprogressEndSurface(sampler2D layerTexture, int layers) {
    vec4 projection = vec4(gl_FragCoord.xy / vec2(viewWidth, viewHeight), 0.0, 1.0);
    float gameTime = frameTimeCounter / 1200.0;
    vec3 color = colorprogressRepeatTexel(noisetex, projection.xy) * COLORPROGRESS_END_COLORS[0];
    for (int i = 0; i < layers; i++) {
        vec4 layered = projection * colorprogressEndPortalLayer(float(i + 1), gameTime);
        color += colorprogressRepeatTexel(layerTexture, layered.xy / layered.w) * COLORPROGRESS_END_COLORS[i];
    }
    return color;
}
