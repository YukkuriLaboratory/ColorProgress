"""Build an original polygon M glyph for the sign's R8 font regression test."""

from pathlib import Path

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen


builder = FontBuilder(1000, isTTF=True)
builder.setupGlyphOrder([".notdef", "M"])
builder.setupCharacterMap({ord("M"): "M"})
empty = TTGlyphPen(None)
pen = TTGlyphPen(None)
pen.moveTo((0, 0))
for point in [
    (0, 700), (120, 700), (300, 350), (480, 700), (600, 700),
    (600, 0), (480, 0), (480, 460), (300, 120), (120, 460), (120, 0),
]:
    pen.lineTo(point)
pen.closePath()
builder.setupGlyf({".notdef": empty.glyph(), "M": pen.glyph()})
builder.setupHorizontalMetrics({".notdef": (700, 0), "M": (700, 0)})
builder.setupHorizontalHeader(ascent=800, descent=-200)
builder.setupNameTable({
    "familyName": "ColorProgress Test",
    "styleName": "Regular",
    "uniqueFontIdentifier": "ColorProgress Test M",
    "fullName": "ColorProgress Test",
    "psName": "ColorProgressTest-Regular",
    "version": "Version 1.0",
})
builder.setupOS2(sTypoAscender=800, sTypoDescender=-200, usWinAscent=800, usWinDescent=200)
builder.setupPost()
builder.setupMaxp()
builder.font["head"].created = builder.font["head"].modified = 3406620153
builder.font.recalcTimestamp = False
builder.save(Path(__file__).with_name("sign_grayscale.ttf"))
