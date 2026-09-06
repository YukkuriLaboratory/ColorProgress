/* DRAWBUFFERS:01 */

uniform sampler2D gtexture;

in vec2 texcoord;
in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.1) discard;
    colorprogressData = vec4(0.0, 0.0, 0.0, 1.0);
}
