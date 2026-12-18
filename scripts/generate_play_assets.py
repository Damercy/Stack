"""Render Stack's brand artwork and copy reviewed, unmodified device captures."""
from pathlib import Path
from shutil import copyfile
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "store-assets" / "play" / "stack-1.1"
OUT.mkdir(parents=True, exist_ok=True)
SUN, INK, RED, PAPER, BLUE = "#F3E36B", "#111115", "#E84B2C", "#F4EFE0", "#263D9C"


def tower(draw, x, y, scale):
    for points, color in [
        ([(41,29),(73,36),(70,50),(38,43)], RED),
        ([(34,43),(67,48),(65,61),(32,56)], PAPER),
        ([(25,59),(82,63),(81,70),(24,66)], BLUE),
        ([(53,68),(43,80),(63,80)], INK),
    ]:
        draw.polygon([(x+a*scale,y+b*scale) for a,b in points], fill=color)


# Supersample original vector artwork, using the same paths as the launcher.
icon = Image.new("RGB", (2048,2048), SUN)
tower(ImageDraw.Draw(icon), 0, 0, 2048/108)
icon.resize((512,512),Image.Resampling.LANCZOS).save(OUT/"icon-512.png")
copyfile(ROOT/"media/feature.png", OUT/"feature-graphic-1024x500.png")
for number, screen in enumerate(["play","balance","mixed","record","night","disc"], 1):
    source = ROOT/f"media/screenshots/{screen}-phone.png"
    with Image.open(source) as capture:
        if capture.size != (1080, 1920):
            raise ValueError(f"Unexpected phone size for {screen}")
    copyfile(source, OUT/f"phone-{number:02}-{screen}.png")
print("Prepared Stack artwork and six gameplay captures.")
