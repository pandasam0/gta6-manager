#!/usr/bin/env python3
"""Draws 1280x720 game-style test frames: city background, a film-style subtitle line at the bottom, a mission-passed card,
a frame with no dialogue. Original artwork made here (gradients, shapes, text); nothing taken from any game."""
import random, sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
out = sys.argv[1]
W, H = 1280, 720
font = lambda s: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", s)
def city(seed):
    r = random.Random(seed); im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im)
    for y in range(H):  # dusk sky
        t = y / H; d.line([(0, y), (W, y)], fill=(int(250 - 140 * t), int(120 - 60 * t), int(150 + 40 * t)))
    for _ in range(40):  # buildings with lit windows
        x = r.randint(-40, W); w = r.randint(50, 140); h = r.randint(150, 520); c = r.randint(20, 60)
        d.rectangle([x, H - h, x + w, H], fill=(c, c, c + 20))
        for wy in range(H - h + 10, H - 10, 22):
            for wx in range(x + 8, x + w - 8, 18):
                if r.random() < .35: d.rectangle([wx, wy, wx + 8, wy + 10], fill=(255, 220, 140))
    return im.filter(ImageFilter.GaussianBlur(1.2))
def subtitle(im, speaker, line):
    d = ImageDraw.Draw(im); f = font(30)
    text = f"{speaker}: {line}" if speaker else line
    w = d.textlength(text, font=f); x = (W - w) / 2; y = int(H * 0.875)
    d.text((x, y), text, font=f, fill=(255, 255, 255), stroke_width=3, stroke_fill=(0, 0, 0))
    return im
def card(im, big, small):
    d = ImageDraw.Draw(im)
    d.rectangle([0, int(H * .38), W, int(H * .56)], fill=(0, 0, 0))
    for t, s, y in ((big, 60, .40), (small, 26, .50)):
        f = font(s); w = d.textlength(t, font=f); d.text(((W - w) / 2, int(H * y)), t, font=f, fill=(250, 200, 60) if s == 60 else (255, 255, 255))
    return im
def motion_two_lines(a, b, sign):
    # Two-line game-sized subtitle over a moving picture, plus a road sign inside the strip near the edge
    # (must not end up in the subtitle).
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(im); f = font(20)
    y0 = int(H * 0.835)
    for k, line in enumerate((a, b)):
        w = d.textlength(line, font=f); x = (W - w) / 2; y = y0 + k * 32
        d.rectangle([x - 8, y - 5, x + w + 8, y + 27], fill=(0, 0, 0, 170))
        d.text((x, y), line, font=f, fill=(255, 255, 255, 255))
    sf = font(22); d.rectangle([150, int(H * 0.80), 330, int(H * 0.86)], fill=(20, 90, 40, 255))
    d.text((160, int(H * 0.81)), sign, font=sf, fill=(255, 255, 255, 255))
    return im
def motion_subtitle(line):
    # Game-sized subtitle (about 20 px letters at 720p, white on a dark see-through box) on a transparent frame:
    # the replay paints a changing picture behind it, so the line must be read while the picture keeps moving.
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(im); f = font(20)
    w = d.textlength(line, font=f); x = (W - w) / 2; y = int(H * 0.885)
    d.rectangle([x - 8, y - 5, x + w + 8, y + 27], fill=(0, 0, 0, 170))
    d.text((x, y), line, font=f, fill=(255, 255, 255, 255))
    return im
frames = [
    ("01_sub.png", subtitle(city(1), "LUCIA", "We need to leave before the police show up.")),
    ("02_sub.png", subtitle(city(2), "JASON", "Keep the car running and stay close to me.")),
    ("03_none.png", city(3)),
    ("04_mission.png", card(city(4), "MISSION PASSED", "Respect +")),
    ("05_sub.png", subtitle(city(5), "", "Where did you hide the money?")),
    ("06_motion.png", motion_subtitle("Meet me at the north dock after midnight.")),
    ("07_two_motion.png", motion_two_lines("The boat is waiting at the harbor,", "so bring the keys and come alone.", "EXIT 12")),
]
for n, im in frames: im.save(f"{out}/{n}")
print("frames:", [n for n, _ in frames])
