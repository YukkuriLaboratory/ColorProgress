/* DRAWBUFFERS:01 */

#ifdef COLORPROGRESS_TERRAIN
flat in float colorprogressAltar;
#else
const float colorprogressAltar = 0.0;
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
    colorprogressData = vec4(colorprogressAltar, 0.0, 0.0, 1.0);
}
