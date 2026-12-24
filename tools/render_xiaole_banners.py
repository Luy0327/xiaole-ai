#!/usr/bin/env python3
"""Render the xiaole-ai wordmark banners from the badge artwork and Roboto.

The wordmark is typeset as live SVG text (not generated letterforms) so the
spelling is exact, and the badge mark is taken from the same picture as the
"badge" app icon. Outputs transparent PNGs in the dark and light palettes at
the in-app/README size (1032x300) and the large README size (1800x520).

Requires ffmpeg/ffprobe, rsvg-convert and Roboto (weight 900) in fontconfig.
Run from the repository root:

    python3 tools/render_xiaole_banners.py
"""

from __future__ import annotations

import base64
import subprocess
from collections import deque
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
SRC = ROOT / "assets" / "brand" / "icons" / "badge.jpg"
WORK = ROOT / "work" / "xiaole"

SMALL = (1032, 300)
LARGE = (1800, 520)

# Gradient stops for the wordmark; light palette sits on light UI, dark palette on dark UI.
THEMES = {
    "light": ("#2B6BFF", "#7B4DFF", "#C23DFF"),
    "dark": ("#8FC2FF", "#B59CFF", "#FF9ADB"),
}


def run(args: list[str]) -> None:
    subprocess.run(args, check=True)


def dimensions(path: Path) -> tuple[int, int]:
    out = subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v:0",
        "-show_entries", "stream=width,height", "-of", "csv=p=0", str(path),
    ]).decode().strip()
    width, height = out.split(",")[:2]
    return int(width), int(height)


def rgb_bytes(path: Path) -> tuple[int, int, bytes]:
    width, height = dimensions(path)
    raw = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"])
    return width, height, raw


def build_mark() -> tuple[Path, Path]:
    width, height, raw = rgb_bytes(SRC)
    is_white = bytearray(width * height)
    for i in range(width * height):
        if min(raw[i * 3], raw[i * 3 + 1], raw[i * 3 + 2]) >= 240:
            is_white[i] = 1
    background = bytearray(width * height)
    queue: deque[int] = deque()
    for x in range(width):
        for y in (0, height - 1):
            index = y * width + x
            if is_white[index] and not background[index]:
                background[index] = 1
                queue.append(index)
    for y in range(height):
        for x in (0, width - 1):
            index = y * width + x
            if is_white[index] and not background[index]:
                background[index] = 1
                queue.append(index)
    while queue:
        index = queue.popleft()
        x, y = index % width, index // width
        for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
            if 0 <= nx < width and 0 <= ny < height:
                n = ny * width + nx
                if is_white[n] and not background[n]:
                    background[n] = 1
                    queue.append(n)

    x0, y0, x1, y1 = width, height, -1, -1
    for y in range(height):
        for x in range(width):
            if not background[y * width + x]:
                x0, y0 = min(x0, x), min(y0, y)
                x1, y1 = max(x1, x), max(y1, y)
    crop_w, crop_h = x1 - x0 + 1, y1 - y0 + 1

    def save(png: Path, white_silhouette: bool) -> None:
        rgba = bytearray(crop_w * crop_h * 4)
        for y in range(crop_h):
            for x in range(crop_w):
                sx, sy = x + x0, y + y0
                i = (y * crop_w + x) * 4
                if white_silhouette:
                    rgba[i] = rgba[i + 1] = rgba[i + 2] = 255
                    rgba[i + 3] = 0 if background[sy * width + sx] else 255
                else:
                    j = (sy * width + sx) * 3
                    rgba[i], rgba[i + 1], rgba[i + 2] = raw[j], raw[j + 1], raw[j + 2]
                    rgba[i + 3] = 0 if background[sy * width + sx] else 255
        raw_path = WORK / f".{png.stem}.rgba"
        raw_path.write_bytes(rgba)
        run([
            "ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
            "-s", f"{crop_w}x{crop_h}", "-i", str(raw_path), "-frames:v", "1", str(png),
        ])
        raw_path.unlink()

    mark = WORK / "banner-mark.png"
    silhouette = WORK / "banner-silhouette.png"
    save(mark, False)
    save(silhouette, True)
    return mark, silhouette


def data_uri(path: Path) -> str:
    return "data:image/png;base64," + base64.b64encode(path.read_bytes()).decode()


def svg(theme: str, width: int, height: int, mark: Path, silhouette: Path) -> str:
    stops = THEMES[theme]
    pad = 0.058 * width
    font_size = 0.60 * height
    baseline = height / 2 + 0.3765 * font_size  # measured Roboto 900 cap height / visual centre
    tracking = -0.008 * font_size
    # Mark matches the badge artwork aspect ratio (748x865).
    mark_height = 0.64 * height
    mark_width = mark_height * 748 / 865
    mark_x = width - pad - mark_width
    mark_y = (height - mark_height) / 2
    outline = 1.10
    outline_w, outline_h = mark_width * outline, mark_height * outline
    outline_x = mark_x - (outline_w - mark_width) / 2
    outline_y = mark_y - (outline_h - mark_height) / 2
    mark_uri = data_uri(mark)
    silhouette_uri = data_uri(silhouette)
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">
  <defs>
    <linearGradient id="word" gradientUnits="userSpaceOnUse" x1="{pad}" y1="0" x2="{width - pad - mark_width - 0.04 * width}" y2="0">
      <stop offset="0" stop-color="{stops[0]}"/>
      <stop offset="0.58" stop-color="{stops[1]}"/>
      <stop offset="1" stop-color="{stops[2]}"/>
    </linearGradient>
  </defs>
  <image x="{outline_x:.2f}" y="{outline_y:.2f}" width="{outline_w:.2f}" height="{outline_h:.2f}" href="{silhouette_uri}"/>
  <image x="{mark_x:.2f}" y="{mark_y:.2f}" width="{mark_width:.2f}" height="{mark_height:.2f}" href="{mark_uri}"/>
  <text x="{pad:.2f}" y="{baseline:.2f}" font-family="Roboto" font-weight="900" font-size="{font_size:.2f}" letter-spacing="{tracking:.2f}" fill="url(#word)">xiaole-ai</text>
</svg>
'''


def main() -> None:
    WORK.mkdir(parents=True, exist_ok=True)
    mark, silhouette = build_mark()
    outputs = [
        (SMALL, RES / "drawable-nodpi" / "maple_code_banner_light.png", RES / "drawable-nodpi" / "maple_code_banner_dark.png"),
        (SMALL, ROOT / "assets" / "banner-light.png", ROOT / "assets" / "banner-dark.png"),
        (LARGE, ROOT / "assets" / "maplecode-light.png", ROOT / "assets" / "maplecode-dark.png"),
    ]
    for (width, height), light_out, dark_out in outputs:
        for theme, out in (("light", light_out), ("dark", dark_out)):
            svg_path = WORK / f"banner-{theme}-{width}.svg"
            svg_path.write_text(svg(theme, width, height, mark, silhouette), encoding="utf-8")
            run(["rsvg-convert", "-w", str(width), "-h", str(height), "-o", str(out), str(svg_path)])
            print(f"wrote {out} ({width}x{height})")

    # Report the layout tokens used by MapleBannerSweep.kt.
    width, height = SMALL
    pad = 0.058 * width
    font_size = 0.60 * height
    baseline = height / 2 + 0.3765 * font_size
    mark_height = 0.64 * height
    mark_width = mark_height * 748 / 865
    mark_x = width - pad - mark_width
    mark_y = (height - mark_height) / 2
    print("Sweep tokens (fractions of 1032x300):")
    print(f"  em={font_size / height:.3f} contentTop={(baseline - 0.753 * font_size) / height:.3f} contentBottom={(baseline + 0.007 * font_size) / height:.3f}")
    print(f"  markLeft={mark_x / width:.3f} markTop={mark_y / height:.3f} markRight={(mark_x + mark_width) / width:.3f} markBottom={(mark_y + mark_height) / height:.3f}")


if __name__ == "__main__":
    main()
