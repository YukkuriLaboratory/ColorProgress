/* DRAWBUFFERS:01 */

in vec4 glcolor;

layout(location = 0) out vec4 color;
layout(location = 1) out vec4 colorprogressData;

void main() {
    color = glcolor;
    if (color.a < 0.1) discard;
    colorprogressData = vec4(0.0, 0.0, 0.0, 1.0);
}
