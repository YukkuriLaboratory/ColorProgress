#version 330 compatibility

in vec4 mc_Entity;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;
flat out float colorprogressAltar;

const float COLORPROGRESS_ALTAR_ID = 10001.0;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glcolor = gl_Color;
    colorprogressAltar = float(mc_Entity.x == COLORPROGRESS_ALTAR_ID);
}
