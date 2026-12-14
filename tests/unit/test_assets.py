"""The Android APK must ship a complete, well-formed set of launcher icons,
adaptive icon descriptors and splash artwork generated from the logo source.
"""

import os
import xml.etree.ElementTree as ET

import pytest

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "app", "src", "main", "res")
ANDROID = "{http://schemas.android.com/apk/res/android}"

LEGACY = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}


def test_legacy_and_adaptive_icons_exist():
    image = pytest.importorskip("PIL.Image")
    for density, size in LEGACY.items():
        for name in ("ic_launcher.png", "ic_launcher_round.png"):
            path = os.path.join(RES, f"mipmap-{density}", name)
            assert os.path.isfile(path), path
            with image.open(path) as opened:
                assert opened.size == (size, size), path
    foreground = os.path.join(RES, "drawable-nodpi", "ic_launcher_foreground.png")
    with image.open(foreground) as opened:
        assert opened.size == (432, 432)
        assert opened.mode == "RGBA"
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        path = os.path.join(RES, "mipmap-anydpi-v26", name)
        assert os.path.isfile(path), path
        root = ET.parse(path).getroot()
        assert root.tag == "adaptive-icon"
        background = root.find("background")
        foreground_node = root.find("foreground")
        assert background is not None and foreground_node is not None
        assert background.get(f"{ANDROID}drawable") == "@color/ic_launcher_background"
        assert foreground_node.get(f"{ANDROID}drawable") == "@drawable/ic_launcher_foreground"


def test_splash_artwork_and_theme_are_wired():
    image = pytest.importorskip("PIL.Image")
    logo = os.path.join(RES, "drawable-nodpi", "splash_logo.png")
    assert os.path.isfile(logo)
    with image.open(logo) as opened:
        assert opened.size == (512, 512)
        assert opened.mode == "RGB"
        assert opened.getpixel((0, 0)) == (0, 0, 0)
        assert opened.getpixel((511, 0)) == (0, 0, 0)
        assert opened.getpixel((256, 256)) != (0, 0, 0)
    themes = ET.parse(os.path.join(RES, "values", "themes.xml")).getroot()
    styles = {style.get("name"): style for style in themes.findall("style")}
    splash = styles["Theme.Portfwd.Splash"]
    values = {item.get("name"): item.text for item in splash.findall("item")}
    assert values["windowSplashScreenBackground"] == "@android:color/black"
    assert values["windowSplashScreenAnimatedIcon"] == "@drawable/splash_logo"
    assert values["postSplashScreenTheme"] == "@style/Theme.Portfwd"


def test_adaptive_background_colour_matches_artwork():
    colors = ET.parse(os.path.join(RES, "values", "colors.xml")).getroot()
    values = {item.get("name"): item.text for item in colors.findall("color")}
    assert values["ic_launcher_background"].upper() == "#E7F4EC"


def test_no_kivy_presplash_remains():
    assert not os.path.exists(os.path.join(ROOT, "assets", "icon", "presplash.jpg"))
    assert not os.path.exists(os.path.join(ROOT, "buildozer.spec"))
