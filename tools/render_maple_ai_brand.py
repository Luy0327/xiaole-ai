#!/usr/bin/env python3
"""Render the XiaoLe_Ai service mark and wordmark banners.

The service uses the same mascot as the app, reduced to a single-colour badge
(white negative-space face) so provider rows can tint it with the theme colour,
and a wordmark lockup that reads XiaoLe_Ai (with underscore).

Requires ffmpeg/ffprobe, rsvg-convert and Roboto (weight 900) in fontconfig.
Run from the repository root:

    python3 tools/render_maple_ai_brand.py

Outputs:
  drawable-nodpi/maple_ai_mark.png           tintable white-on-transparent mark
  drawable-nodpi/maple_ai_banner_light.png   1032x300 wordmark, light UI
  drawable-nodpi/maple_ai_banner_dark.png    1032x300 wordmark, dark UI
"""

from __future__ import annotations

import base64
import subprocess
from collections import deque
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
SRC = ROOT / "assets" / "brand" / "icons" / "maple-ai-mark.jpg"
WORK = ROOT / "work" / "xiaole"

WIDTH, HEIGHT = 1032, 300
THEMES = {
    "light": ("#2B6BFF", "#7B4DFF", "#C23DFF"),
    "dark": ("#8FC2FF", "#B59CFF", "#FF9ADB"),
}


def run(args: list[str]) -> None:
    subprocess.run(args, check=True)


def rgb_bytes(path: Path) -> tuple[int, int, bytes]:
    out = subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v:0",
        "-show_entries", "stream=width,height", "-of", "csv=p=0", str(path),
    ]).decode().strip()
    width, height = (int(part) for part in out.split(",")[:2])
    raw = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"])
    return width, height, raw


def analyse() -> tuple[int, int, bytes, bytearray]:
    """Return pixel data plus a mask that is 1 for the exterior white background."""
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
    return width, height, raw, background


def bbox(width: int, height: int, keep) -> tuple[int, int, int, int]:
    x0, y0, x1, y1 = width, height, -1, -1
    for y in range(height):
        for x in range(width):
            if keep(y * width + x):
                x0, y0 = min(x0, x), min(y0, y)
                x1, y1 = max(x1, x), max(y1, y)
    return x0, y0, x1, y1


def save_png(path: Path, width: int, height: int, rgba: bytes) -> None:
    raw_path = WORK / f".{path.stem}.rgba"
    raw_path.write_bytes(rgba)
    run([
        "ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
        "-s", f"{width}x{height}", "-i", str(raw_path), "-frames:v", "1", str(path),
    ])
    raw_path.unlink()


def build() -> tuple[Path, Path, float]:
    width, height, raw, background = analyse()
    fg_bbox = bbox(width, height, lambda i: not background[i])
    alpha_bbox = bbox(width, height, lambda i: not background[i] and min(
        raw[i * 3], raw[i * 3 + 1], raw[i * 3 + 2]) < 240)
    x0, y0, x1, y1 = fg_bbox
    crop_w, crop_h = x1 - x0 + 1, y1 - y0 + 1

    # Full-colour cutout (white face and highlights stay white) and a filled white
    # silhouette used as the sticker outline behind it on dark backgrounds.
    cutout = bytearray(crop_w * crop_h * 4)
    sticker = bytearray(crop_w * crop_h * 4)
    for y in range(crop_h):
        for x in range(crop_w):
            sx, sy = x + x0, y + y0
            i = (y * crop_w + x) * 4
            src_index = sy * width + sx
            if background[src_index]:
                continue
            j = src_index * 3
            cutout[i], cutout[i + 1], cutout[i + 2] = raw[j], raw[j + 1], raw[j + 2]
            cutout[i + 3] = 255
            sticker[i] = sticker[i + 1] = sticker[i + 2] = 255
            sticker[i + 3] = 255
    cutout_png = WORK / "maple-ai-cutout.png"
    sticker_png = WORK / "maple-ai-sticker.png"
    save_png(cutout_png, crop_w, crop_h, bytes(cutout))
    save_png(sticker_png, crop_w, crop_h, bytes(sticker))

    # Tintable mark for the UI: only the dark ink becomes opaque white.
    ax0, ay0, ax1, ay1 = alpha_bbox
    aw, ah = ax1 - ax0 + 1, ay1 - ay0 + 1
    mark_rgba = bytearray(aw * ah * 4)
    for y in range(ah):
        for x in range(aw):
            sx, sy = x + ax0, y + ay0
            src_index = sy * width + sx
            i = (y * aw + x) * 4
            mark_rgba[i] = mark_rgba[i + 1] = mark_rgba[i + 2] = 255
            if background[src_index]:
                mark_rgba[i + 3] = 0
            else:
                darkness = 255 - min(raw[src_index * 3], raw[src_index * 3 + 1], raw[src_index * 3 + 2])
                mark_rgba[i + 3] = max(0, min(255, round((darkness - 8) * 1.6)))
    mark_raw = WORK / "maple-ai-mark.rgba"
    mark_raw.write_bytes(mark_rgba)
    mark_png = WORK / "maple-ai-mark-raw.png"
    run([
        "ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
        "-s", f"{aw}x{ah}", "-i", str(mark_raw), "-frames:v", "1", str(mark_png),
    ])
    mark_raw.unlink()
    target = RES / "drawable-nodpi" / "maple_ai_mark.png"
    scale = 512 / max(aw, ah)
    run([
        "ffmpeg", "-y", "-v", "error", "-i", str(mark_png), "-vf",
        f"scale={max(1, round(aw * scale))}:{max(1, round(ah * scale))}:flags=lanczos",
        "-frames:v", "1", str(target),
    ])
    print(f"wrote {target} ({aw}x{ah} source)")
    return cutout_png, sticker_png, crop_w / crop_h


def data_uri(path: Path) -> str:
    return "data:image/png;base64," + base64.b64encode(path.read_bytes()).decode()


def svg(theme: str, cutout: Path, sticker: Path, mark_aspect: float) -> str:
    stops = THEMES[theme]
    pad = 0.058 * WIDTH
    font_size = 0.55 * HEIGHT
    baseline = HEIGHT / 2 + 0.3765 * font_size
    tracking = -0.008 * font_size
    mark_height = 0.68 * HEIGHT
    mark_width = mark_height * mark_aspect
    mark_x = WIDTH - pad - mark_width
    mark_y = (HEIGHT - mark_height) / 2
    outline = 1.08
    outline_w, outline_h = mark_width * outline, mark_height * outline
    outline_x = mark_x - (outline_w - mark_width) / 2
    outline_y = mark_y - (outline_h - mark_height) / 2
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{WIDTH}" height="{HEIGHT}" viewBox="0 0 {WIDTH} {HEIGHT}">
  <defs>
    <linearGradient id="word" gradientUnits="userSpaceOnUse" x1="{pad}" y1="0" x2="{WIDTH - pad - mark_width - 0.04 * WIDTH}" y2="0">
      <stop offset="0" stop-color="{stops[0]}"/>
      <stop offset="0.58" stop-color="{stops[1]}"/>
      <stop offset="1" stop-color="{stops[2]}"/>
    </linearGradient>
  </defs>
  <image x="{outline_x:.2f}" y="{outline_y:.2f}" width="{outline_w:.2f}" height="{outline_h:.2f}" href="{data_uri(sticker)}"/>
  <image x="{mark_x:.2f}" y="{mark_y:.2f}" width="{mark_width:.2f}" height="{mark_height:.2f}" href="{data_uri(cutout)}"/>
  <text x="{pad:.2f}" y="{baseline:.2f}" font-family="Roboto" font-weight="900" font-size="{font_size:.2f}" letter-spacing="{tracking:.2f}" fill="url(#word)">XiaoLe_Ai</text>
</svg>
'''


def main() -> None:
    WORK.mkdir(parents=True, exist_ok=True)
    cutout, sticker, mark_aspect = build()
    for theme in ("light", "dark"):
        svg_path = WORK / f"maple-ai-banner-{theme}.svg"
        svg_path.write_text(svg(theme, cutout, sticker, mark_aspect), encoding="utf-8")
        out = RES / "drawable-nodpi" / f"maple_ai_banner_{theme}.png"
        run(["rsvg-convert", "-w", str(WIDTH), "-h", str(HEIGHT), "-o", str(out), str(svg_path)])
        print(f"wrote {out}")

    pad = 0.058 * WIDTH
    font_size = 0.55 * HEIGHT
    baseline = HEIGHT / 2 + 0.3765 * font_size
    mark_height = 0.68 * HEIGHT
    mark_width = mark_height * mark_aspect
    mark_x = WIDTH - pad - mark_width
    mark_y = (HEIGHT - mark_height) / 2
    print("Sweep tokens (fractions of 1032x300):")
    print(f"  em={font_size / HEIGHT:.3f} contentTop={(baseline - 0.753 * font_size) / HEIGHT:.3f} contentBottom={(baseline + 0.007 * font_size) / HEIGHT:.3f}")
    print(f"  markLeft={mark_x / WIDTH:.3f} markTop={mark_y / HEIGHT:.3f} markRight={(mark_x + mark_width) / WIDTH:.3f} markBottom={(mark_y + mark_height) / HEIGHT:.3f}")


if __name__ == "__main__":
    main()
