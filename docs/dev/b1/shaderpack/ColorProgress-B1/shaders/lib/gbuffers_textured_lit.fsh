/* DRAWBUFFERS:01 */

#include "/lib/colorprogress_classify.glsl"

flat in int colorprogressId;

#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
uniform int blockEntityId;
#endif
#ifdef COLORPROGRESS_SOURCE_ITEM
uniform int currentRenderedItemId;
#endif

uniform sampler2D gtexture;
uniform sampler2D lightmap;

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    color = texture(gtexture, texcoord) * glcolor;
    color *= texture(lightmap, lmcoord);
    if (color.a < 0.1) discard;
#ifdef COLORPROGRESS_SOURCE_BLOCK_ENTITY
    int id = colorprogressId >= 0 ? colorprogressId : blockEntityId;
#elif defined(COLORPROGRESS_SOURCE_ITEM)
    int id = colorprogressId >= 0 ? colorprogressId : currentRenderedItemId;
#else
    int id = colorprogressId;
#endif
    vec2 flags = colorprogressApply(id, color);
    colorprogressData = vec4(flags.x, flags.y, 0.0, 1.0);
}
