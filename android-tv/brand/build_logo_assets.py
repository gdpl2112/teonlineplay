"""Build Android launcher icons and in-app logo from the master brand image.

Master: brand/swan_screening_logo.png (2048x2048, generated artwork)
Outputs:
  res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png
  res/drawable-xhdpi/ic_logo.png
  brand/swan-logo-rounded.png
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(r"D:\Projects\kloping\teonlineplay\android-tv")
BRAND = ROOT / "brand"
MASTER = BRAND / "swan_screening_logo.png"
RES = ROOT / "app" / "src" / "main" / "res"

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}


def main():
    rgb = Image.open(MASTER).convert("RGB")
    w, h = rgb.size
    # Rounded-square alpha mask (supersampled for clean 4.4-era icons)
    scale = 2
    mask_hi = Image.new("L", (w * scale, h * scale), 0)
    draw = ImageDraw.Draw(mask_hi)
    radius = int(w * 0.205) * scale
    draw.rounded_rectangle(
        (0, 0, w * scale - 1, h * scale - 1), radius=radius, fill=255
    )
    mask = mask_hi.resize((w, h), Image.LANCZOS)
    rounded = rgb.convert("RGBA")
    rounded.putalpha(mask)
    rounded.save(BRAND / "swan-logo-rounded.png", optimize=True)
    rounded.resize((512, 512), Image.LANCZOS).save(BRAND / "swan-logo-512.png", optimize=True)

    for name, size in DENSITIES.items():
        out_dir = RES / f"mipmap-{name}"
        out_dir.mkdir(parents=True, exist_ok=True)
        icon = rounded.resize((size, size), Image.LANCZOS)
        icon.save(out_dir / "ic_launcher.png", optimize=True)

    drawable_dir = RES / "drawable-xhdpi"
    drawable_dir.mkdir(parents=True, exist_ok=True)
    rounded.resize((160, 160), Image.LANCZOS).save(drawable_dir / "ic_logo.png", optimize=True)
    print("generated icons:", ", ".join(f"{k}={v}px" for k, v in DENSITIES.items()))


if __name__ == "__main__":
    main()
