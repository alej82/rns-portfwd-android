#!/usr/bin/env python3
"""Generate Android launcher icon and splash assets from the logo artwork.

The logo is drawn as a vector in `assets/icon/source/android_enchufe.svg`
(viewBox 900x1000) and rendered to `source/android_enchufe.png` at 2x
(1800x2000). This script cuts the circular plate out of the artwork and
writes the Android resources used by Gradle:

  mipmap-*/ic_launcher.png, ic_launcher_round.png   legacy launcher icons
  drawable-nodpi/ic_launcher_foreground.png         adaptive foreground layer
  mipmap-anydpi-v26/ic_launcher.xml                 adaptive icon descriptor
  drawable-nodpi/splash_logo.png                    splash artwork on black
  values/colors.xml                                 adaptive background colour

Run it after replacing the artwork, then rebuild the APK:

    python3 tools/make_icons.py
"""

import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "assets", "icon")
SOURCE = os.path.join(ASSETS, "source", "android_enchufe.png")
RES = os.path.join(ROOT, "app", "src", "main", "res")

# Geometry of the artwork: the pale plate is a circle centred in the 1800x2000
# render with a radius of 860 px (viewBox: centre 450,500, radius 430).
SOURCE_SIZE = (1800, 2000)
PLATE_CENTRE = (899.5, 999.5)
PLATE_RADIUS = 860.0

LEGACY_PLATE_FRACTION = 0.92
ADAPTIVE_SIZE = 432  # 108 dp at xxxhdpi
ADAPTIVE_BACKGROUND = (231, 244, 236)  # #E7F4EC
SPLASH_SIZE = 512
SPLASH_PLATE_FRACTION = 0.55
SUPERSAMPLE = 4

# Legacy launcher densities (48 dp base).
DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}


def _load():
    art = Image.open(SOURCE).convert("RGB")
    if art.size != SOURCE_SIZE:
        raise SystemExit(
            f"{SOURCE} is {art.size}, expected {SOURCE_SIZE}; "
            "re-render the vector at 2x or update the geometry above"
        )
    return art


def _place(canvas, art, scale):
    """Paste `art` on `canvas` so its plate is centred and `scale` big."""
    resized = art.resize(
        (round(art.width * scale), round(art.height * scale)), Image.LANCZOS
    )
    left = round(canvas.width / 2 - PLATE_CENTRE[0] * scale)
    top = round(canvas.height / 2 - PLATE_CENTRE[1] * scale)
    canvas.paste(resized, (left, top))


def legacy_icon(art, size):
    canvas = Image.new("RGB", (size, size), (255, 255, 255))
    scale = LEGACY_PLATE_FRACTION * size / (2 * PLATE_RADIUS)
    _place(canvas, art, scale)
    return canvas


def round_icon(art, size):
    square = legacy_icon(art, size)
    big = size * SUPERSAMPLE
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, big - 1, big - 1), fill=255)
    mask = mask.resize((size, size), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.paste(square.convert("RGBA"), (0, 0), mask)
    return canvas


def adaptive_foreground(art):
    canvas = Image.new("RGBA", (ADAPTIVE_SIZE, ADAPTIVE_SIZE), (0, 0, 0, 0))
    scale = ADAPTIVE_SIZE / (2 * PLATE_RADIUS)
    _place(canvas, art, scale)

    # Mask exactly at the plate circle so the white render corners never sit on
    # top of the adaptive background layer. Drawn at 4x for a smooth edge.
    big = ADAPTIVE_SIZE * SUPERSAMPLE
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, big - 1, big - 1), fill=255)
    mask = mask.resize((ADAPTIVE_SIZE, ADAPTIVE_SIZE), Image.LANCZOS)
    canvas.putalpha(mask)
    return canvas


def splash_logo(art):
    """Black square with only the circular plate artwork pasted onto it.

    The white corners of the source render must not show on the dark splash;
    mask to the plate circle and composite it over an opaque black background.
    """
    canvas = Image.new("RGB", (SPLASH_SIZE, SPLASH_SIZE), (0, 0, 0))
    scale = SPLASH_PLATE_FRACTION * SPLASH_SIZE / (2 * PLATE_RADIUS)
    resized = art.resize(
        (round(art.width * scale), round(art.height * scale)), Image.LANCZOS
    )
    left = round(canvas.width / 2 - PLATE_CENTRE[0] * scale)
    top = round(canvas.height / 2 - PLATE_CENTRE[1] * scale)
    big = SPLASH_SIZE * SUPERSAMPLE
    mask = Image.new("L", (big, big), 0)
    radius = PLATE_RADIUS * scale * SUPERSAMPLE
    centre = (big - 1) / 2
    ImageDraw.Draw(mask).ellipse(
        (centre - radius, centre - radius, centre + radius, centre + radius),
        fill=255,
    )
    mask = mask.resize((SPLASH_SIZE, SPLASH_SIZE), Image.LANCZOS)
    plate_mask = mask.crop((left, top, left + resized.width, top + resized.height))
    canvas.paste(resized, (left, top), plate_mask)
    return canvas


def _save(image, relative, fmt="PNG", **options):
    path = os.path.join(RES, relative)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path, fmt, **options)
    print(f"app/src/main/res/{relative}: {image.size[0]}x{image.size[1]} {fmt}")


def main():
    art = _load()
    for density, size in DENSITIES.items():
        _save(legacy_icon(art, size), f"mipmap-{density}/ic_launcher.png", optimize=True)
        _save(round_icon(art, size), f"mipmap-{density}/ic_launcher_round.png", optimize=True)

    _save(adaptive_foreground(art), "drawable-nodpi/ic_launcher_foreground.png", optimize=True)
    _save(splash_logo(art), "drawable-nodpi/splash_logo.png", optimize=True)

    for name in ("ic_launcher", "ic_launcher_round"):
        path = os.path.join(RES, "mipmap-anydpi-v26", f"{name}.xml")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as handle:
            handle.write(
                '<?xml version="1.0" encoding="utf-8"?>\n'
                '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/ic_launcher_background" />\n'
                '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
                '</adaptive-icon>\n'
            )
        print(f"app/src/main/res/mipmap-anydpi-v26/{name}.xml")

    colors_path = os.path.join(RES, "values", "colors.xml")
    os.makedirs(os.path.dirname(colors_path), exist_ok=True)
    with open(colors_path, "w", encoding="utf-8") as handle:
        handle.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<resources>\n'
            '    <color name="ic_launcher_background">#E7F4EC</color>\n'
            '</resources>\n'
        )
    print("app/src/main/res/values/colors.xml")


if __name__ == "__main__":
    main()
