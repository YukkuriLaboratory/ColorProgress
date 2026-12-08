/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_classify.glsl"
#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
#include "/lib/colorprogress_end_surface.glsl"
#endif

#ifdef COLORPROGRESS_SOURCE_FARM_ANIMAL
#include "/lib/colorprogress_entity_classify.glsl"
uniform int entityId;
#endif

flat in int colorprogressId;

#if defined(COLORPROGRESS_SOURCE_BLOCK_ENTITY) || defined(COLORPROGRESS_SOURCE_FARM_ANIMAL)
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
#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
    // Only a block id of a moving block (falling and piston blocks) is explicit; anything else is no block id
    // and the block entity id applies as before.
    int blockId = (colorprogressId == COLORPROGRESS_ALTAR_ID || colorprogressIsColorId(colorprogressId)) ? colorprogressId : blockEntityId;
    // An end portal / gateway has no texture to classify: draw its starfield and judge it by the color its id stands for.
    // This runs before the texture, lightmap and discard below and before the grayscale-disabled shortcut of
    // colorprogressApply, so the surface looks the same with the grayscale off.
    int endLayers = colorprogressEndSurfaceLayers(blockId);
    if (endLayers > 0) {
        color = vec4(colorprogressEndSurface(gtexture, endLayers), 1.0);
        vec2 endFlags = colorprogressApply(colorprogressEndSurfaceColorId(blockId), color, color);
        colorprogressData = vec4(endFlags.x, endFlags.y, 0.0, 1.0);
        return;
    }
#endif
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
    int id = blockId;
#elif defined(COLORPROGRESS_SOURCE_ITEM)
    int id = colorprogressId >= 0 ? colorprogressId : currentRenderedItemId;
#else
    int id = colorprogressId;
#endif
#ifdef COLORPROGRESS_SOURCE_FARM_ANIMAL
    // Explicit ids win: an item id or the altar. Without one, the id of a placed head (skulls render through
    // the entities programs but keep their block id), then the dye of a dye-owned entity (boats, projectiles,
    // fish, end crystals; item frames and armor stands set it for their body only), then the species coat
    // and finally the HSV guess. Every id is range-checked: -1/65535 are unregistered, 0 is reset and Iris
    // writes 1 for block items, none of which is a color.
    bool explicitId = id == COLORPROGRESS_ALTAR_ID || colorprogressIsColorId(id);
    if (!explicitId && colorprogressIsColorId(blockEntityId)) {
        id = blockEntityId;
        explicitId = true;
    }
    if (!explicitId && entityId >= COLORPROGRESS_ENTITY_COLOR_ID_BASE &&
        entityId < COLORPROGRESS_ENTITY_COLOR_ID_BASE + COLORPROGRESS_COLOR_COUNT) {
        id = COLORPROGRESS_COLOR_ID_BASE + (entityId - COLORPROGRESS_ENTITY_COLOR_ID_BASE);
        explicitId = true;
    }
    if (!explicitId && colorprogressApplyFarmAnimal(entityId, unlit, color)) {
        colorprogressData = vec4(0.0, 1.0, 0.0, 1.0);
        return;
    }
#endif
    vec2 flags = colorprogressApply(id, unlit, color);
    colorprogressData = vec4(flags.x, flags.y, 0.0, 1.0);
}
