#ifdef COLORPROGRESS_TERRAIN
in vec4 mc_Entity;
flat out float colorprogressAltar;
#endif

out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glcolor = gl_Color;
#ifdef COLORPROGRESS_TERRAIN
    colorprogressAltar = float(mc_Entity.x == 10001.0);
#endif
}
