#ifdef COLORPROGRESS_SOURCE_MC_ENTITY
in vec4 mc_Entity;
#endif

flat out int colorprogressId;
out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glcolor = gl_Color;
#ifdef COLORPROGRESS_SOURCE_MC_ENTITY
    colorprogressId = int(mc_Entity.x);
#else
    colorprogressId = -1;
#endif
}
