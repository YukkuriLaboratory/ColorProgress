# Sign font fixture

`sign_grayscale.ttf` contains one original polygon glyph, `M`, drawn by
`generate_sign_grayscale.py`. It contains no third-party font data and uses
the repository's license. Fixed font timestamps keep regeneration reproducible.

Regenerate from the repository root:

```sh
uv run --with fonttools src/gametest/resources/assets/colorprogress-test/font/generate_sign_grayscale.py
```

Minecraft 26.3 renders TrueType glyphs from an R8 atlas through
`TEXT_GRAYSCALE_POLYGON_OFFSET` on signs. Its default bitmap and Unihex
Japanese glyphs use RGBA, so ordinary Japanese text alone does not exercise
this pipeline. `SignTextClientGameTest` captures and checks both font paths
separately, including normal and glowing text on wall and hanging signs.
