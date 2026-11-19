/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_classify.glsl"

#ifdef COLORPROGRESS_SOURCE_FARM_ANIMAL
#include "/lib/colorprogress_entity_classify.glsl"
uniform int entityId;
#endif

flat in int colorprogressId;

#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
uniform int blockEntityId;
#endif
#ifdef COLORPROGRESS_SOURCE_ITEM
uniform int currentRenderedItemId;
#endif

uniform sampler2D gtexture;
uniform sampler2D lightmap;
#ifdef COLORPROGRESS_ENTITY_ADDITIVE_EMISSION
uniform ivec4 blendFunc;
#endif

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    // Keep the pre-lightmap color for HSV classification: dark lightmaps must
    // not strip unlocked colors (GH#44).
    vec4 unlit = texture(gtexture, texcoord) * glcolor;
    color = unlit;
#ifdef COLORPROGRESS_ENTITY_ADDITIVE_EMISSION
    // Iris routes ENERGY_SWIRL through gbuffers_entities although vanilla's
    // additive (GL_ONE, GL_ONE) layer is emissive and has no lightmap sampler.
    if (blendFunc.x != 1 || blendFunc.y != 1) color *= texture(lightmap, lmcoord);
#else
    color *= texture(lightmap, lmcoord);
#endif
    if (color.a < 0.1) discard;
#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
    int id = colorprogressId >= 0 ? colorprogressId : blockEntityId;
#elif defined(COLORPROGRESS_SOURCE_ITEM)
    int id = colorprogressId >= 0 ? colorprogressId : currentRenderedItemId;
#else
    int id = colorprogressId;
#endif
#ifdef COLORPROGRESS_SOURCE_FARM_ANIMAL
    // Boats render no item, so currentRenderedItemId is stale for them; their entity id carries the
    // dye of the boat item (same classification and overrides) and takes precedence over the HSV guess.
    if (entityId >= COLORPROGRESS_ENTITY_COLOR_ID_BASE &&
        entityId < COLORPROGRESS_ENTITY_COLOR_ID_BASE + COLORPROGRESS_COLOR_COUNT) {
        id = COLORPROGRESS_COLOR_ID_BASE + (entityId - COLORPROGRESS_ENTITY_COLOR_ID_BASE);
    }
    // Equipment/items keep their explicit item classification; species ownership
    // applies only to unclassified entity model fragments.
    bool classifiedItem = id == COLORPROGRESS_ALTAR_ID ||
        (id >= COLORPROGRESS_COLOR_ID_BASE && id < COLORPROGRESS_COLOR_ID_BASE + COLORPROGRESS_COLOR_COUNT);
    if (!classifiedItem && colorprogressApplyFarmAnimal(entityId, unlit, color)) {
        colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
        return;
    }
#endif
    vec2 flags = colorprogressApply(id, unlit, color);
    colorprogressData = vec4(flags.x, flags.y, 0.0, 1.0);
}
