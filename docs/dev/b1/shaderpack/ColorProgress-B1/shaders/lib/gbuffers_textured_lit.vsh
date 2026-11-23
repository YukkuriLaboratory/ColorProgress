#ifdef COLORPROGRESS_SOURCE_MC_ENTITY
in vec4 mc_Entity;
#endif

#ifdef COLORPROGRESS_SOURCE_MOVING_BLOCK
// Stub that returns no id. MovingBlockShaderMarker rewrites exactly this line while Iris compiles the program
// named moving_block: only its vertex format has mc_Entity (falling and piston blocks), block entities do not.
vec4 colorprogressMovingBlockEntity() { return vec4(-1.0); }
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
#elif defined(COLORPROGRESS_SOURCE_MOVING_BLOCK)
    colorprogressId = int(colorprogressMovingBlockEntity().x);
#else
    colorprogressId = -1;
#endif
}
