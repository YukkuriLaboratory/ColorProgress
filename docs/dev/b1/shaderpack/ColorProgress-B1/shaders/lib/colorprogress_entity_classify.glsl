// Included after colorprogress_classify.glsl. Player skins and other species keep
// the general HSV anchors: their reds overlap the actual warm cow coat colors.
const int COLORPROGRESS_COW_ID = 30001;
const int COLORPROGRESS_PIG_ID = 30002;
const int COLORPROGRESS_CHICKEN_ID = 30003;
// Entities owned by one dye (boats take their item's color): entity.properties assigns 40000 + dye ordinal.
const int COLORPROGRESS_ENTITY_COLOR_ID_BASE = 40000;

// Judge the coat hue on the pre-lightmap color (`unlit`) so dark lighting keeps
// unlocked colors; the grayscale replacement still blends into the lit color.
bool colorprogressApplyFarmAnimal(int entity, vec4 unlit, inout vec4 color) {
    if (entity != COLORPROGRESS_COW_ID && entity != COLORPROGRESS_PIG_ID &&
        entity != COLORPROGRESS_CHICKEN_ID) return false;
    vec3 hsv = rgbToHsv(unlit.rgb);
    float hue = hsv.x * 360.0;
    int dye = -1;
    // Vanilla cow coats span h11-28, S.29-.75; pink muzzles/udders are h0.
    // Saturated orange tufts belong to ORANGE and brown fur/horns to BROWN.
    if (entity == COLORPROGRESS_COW_ID && hue >= 9.0 && hue <= 40.0 && hsv.y >= 0.26) {
        dye = hue >= 20.0 && hsv.y >= 0.67 ? 1 : 12;
    }
    // The warm pig has orange-brown skin (h5-25) as well as red-brown legs.
    // Scope PINK ownership to pigs so identical cow and player texels retain
    // their own colors. The cold pig's cream/tan fur has S.35-.45; its darkest
    // brown texel is h14, S.56. Leave both on the existing HSV path.
    bool pinkSkin = (hue <= 8.0 || hue >= 350.0) && hsv.y >= 0.26;
    bool warmPigSkin = hue > 8.0 && hue <= 32.0 &&
        (hsv.y >= 0.59 || (hue >= 21.0 && hsv.y >= 0.48));
    if (entity == COLORPROGRESS_PIG_ID && (pinkSkin || warmPigSkin)) {
        dye = PINK_DYE_ID;
    }
    // Adult and baby chickens share the species ID. Keep their red comb/wattles
    // separate from the warm orange feathers and cold purple-gray feathers.
    if (entity == COLORPROGRESS_CHICKEN_ID) {
        if ((hue <= 7.0 || hue >= 350.0) && hsv.y >= 0.78) {
            dye = 14;
        } else if (hue >= 8.0 && hue <= 55.0 && hsv.y >= 0.30) {
            dye = 1;
        } else if (hue >= 230.0 && hue <= 310.0 && hsv.y >= 0.10 && hsv.y <= 0.38) {
            // Cold feathers are lavender (h256-283), midway between BLUE (h232) and
            // PURPLE (h278). GRAY ownership kept that tint once gray was unlocked and
            // read as blue; PURPLE ownership keeps it gray until purple is unlocked.
            dye = 10;
        }
    }
    if (dye < 0) return false;
#if defined(COLORPROGRESS_GRAYSCALE_DISABLED) && COLORPROGRESS_GRAYSCALE_DISABLED
    return true;
#endif
    if (!isUnlocked(dye)) color.rgb = vec3(colorprogressLuminance(color.rgb));
    return true;
}
