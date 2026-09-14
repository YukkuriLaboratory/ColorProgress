#version 330 compatibility

uniform sampler2D colortex0;

const bool colortex1Clear = true;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);

in vec2 texcoord;
layout(location = 0) out vec4 color;

void main() {
    color = texture(colortex0, texcoord);
}
