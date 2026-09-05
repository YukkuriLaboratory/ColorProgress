in vec4 glcolor;

layout(location = 0) out vec4 color;

void main() {
    color = glcolor;
    if (color.a < 0.1) discard;
}
