"""Synthetic GTA VI-style frames -> real OCR (RapidOCR) -> tests/ocr/frames.json.

No real game footage exists in this repo, so this renders look-alike frames (busy gameplay background,
stream-style JPEG blur) with the overlays the TV app reacts to: MISSION PASSED + mission name (centre),
trophy pop-ups, collectible counters and help text (top-left), money (top-right) and subtitles (bottom).
Each frame is cropped with the TV app's default regions (data/Regions.kt) and OCR'd like the app does.
The node test then checks that OCR text gives the same events as the clean text.

usage: python3 tests/ocr/make_frames.py data/completion/gta6-completion.json tests/ocr/frames.json [--save-png DIR]
"""
import io, json, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from rapidocr_onnxruntime import RapidOCR

W, H = 1920, 1080
REGIONS = {  # same defaults as tv-app data/Regions.kt
    "subtitle": (0.20, 0.84, 0.80, 0.95), "mission": (0.25, 0.30, 0.75, 0.60),
    "alerts": (0.02, 0.03, 0.40, 0.25), "money": (0.78, 0.03, 0.98, 0.12),
}
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_R = "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"
f = lambda size, bold=True: ImageFont.truetype(FONT if bold else FONT_R, size)

def background(rng):
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    top = (rng.randint(20, 120), rng.randint(60, 160), rng.randint(120, 220))
    bot = (rng.randint(30, 110), rng.randint(30, 100), rng.randint(20, 80))
    for y in range(H):
        t = y / H
        d.line([(0, y), (W, y)], fill=tuple(int(top[i] * (1 - t) + bot[i] * t) for i in range(3)))
    for _ in range(90):  # buildings, palms, cars: random shapes
        x, y = rng.randint(0, W), rng.randint(int(H * 0.3), H)
        w, h = rng.randint(30, 260), rng.randint(20, 380)
        c = tuple(rng.randint(10, 230) for _ in range(3))
        (d.rectangle if rng.random() < 0.7 else d.ellipse)([x, y - h, x + w, y], fill=c)
    return img.filter(ImageFilter.GaussianBlur(1.2))

def centred(d, y, text, font, fill, shadow=True):
    w = d.textlength(text, font=font)
    if shadow: d.text(((W - w) / 2 + 3, y + 3), text, font=font, fill=(0, 0, 0))
    d.text(((W - w) / 2, y), text, font=font, fill=fill)

def stream(img, rng):  # Remote Play look: downscale + JPEG
    q = rng.randint(55, 85)
    small = img.resize((1280, 720), Image.BILINEAR)
    buf = io.BytesIO(); small.save(buf, "JPEG", quality=q); buf.seek(0)
    return Image.open(buf).convert("RGB").resize((W, H), Image.BILINEAR)

def frame(kind, payload, rng):
    img = background(rng); d = ImageDraw.Draw(img, "RGBA")
    if kind == "mission":
        d.rectangle([0, int(H * 0.36), W, int(H * 0.56)], fill=(0, 0, 0, 150))
        centred(d, int(H * 0.38), "MISSION PASSED", f(92), (255, 214, 64))
        centred(d, int(H * 0.48), payload, f(46, False), (255, 255, 255))
    elif kind == "trophy":  # PS5-style card; real position on the Remote Play stream is unknown
        x0, y0 = int(W * 0.03), int(H * 0.05)
        d.rounded_rectangle([x0, y0, x0 + 640, y0 + 120], 18, fill=(28, 28, 32, 235))
        d.ellipse([x0 + 20, y0 + 22, x0 + 96, y0 + 98], fill=(190, 150, 60))
        d.text((x0 + 118, y0 + 20), "You've earned a trophy.", font=f(26, False), fill=(200, 200, 205))
        d.text((x0 + 118, y0 + 60), payload, font=f(36), fill=(255, 255, 255))
    elif kind == "counter":
        name, cur, tot = payload
        x0, y0 = int(W * 0.03), int(H * 0.05)
        d.rounded_rectangle([x0, y0, x0 + 620, y0 + 110], 8, fill=(0, 0, 0, 190))
        d.text((x0 + 20, y0 + 14), name, font=f(38), fill=(255, 255, 255))
        d.text((x0 + 20, y0 + 60), f"{cur}/{tot}", font=f(36), fill=(120, 220, 120))
    elif kind == "help":
        x0, y0 = int(W * 0.03), int(H * 0.05)
        d.rounded_rectangle([x0, y0, x0 + 660, y0 + 120], 8, fill=(0, 0, 0, 190))
        for i, line in enumerate(payload.split("\n")): d.text((x0 + 20, y0 + 16 + i * 44), line, font=f(32, False), fill=(255, 255, 255))
    elif kind == "subtitle":
        centred(d, int(H * 0.87), payload, f(44, False), (255, 255, 255))
    elif kind == "money":
        d.text((int(W * 0.82), int(H * 0.05)), payload, font=f(48), fill=(110, 220, 110))
    return stream(img, rng)

def main():
    data = json.load(open(sys.argv[1])); out_path = sys.argv[2]
    save = sys.argv[sys.argv.index("--save-png") + 1] if "--save-png" in sys.argv else None
    rng = random.Random(6)
    cases = [("mission", m["name_en"], "MISSION PASSED\n" + m["name_en"]) for m in data["missions"]]
    for t in data["trophies"]:
        cases.append(("trophy", t["name_en"], "You've earned a trophy.\n" + t["name_en"]))
    for r in data["ocr"]["counters"]:
        tot = r["totals"][0]; cur = rng.randint(1, tot)
        name = " ".join(w.capitalize() for w in r["words"][:2])
        cases.append(("counter", (name, cur, tot), f"{name}\n{cur}/{tot}"))
    helps = ["Press R2 to accelerate.\nHold L2 to aim.", "You can't save during a mission.", "Go to the marked location.\nLose the cops.",
             "Wanted level cleared.", "Your phone is ringing.", "Open the map to set a waypoint.", "Lucia's health is low.",
             "Purchase complete.", "Stealth kill: approach from behind.", "Hold triangle to enter the car."]
    for h in helps: cases.append(("help", h, h))
    subs = ["Jason: Mission passed, babe. Let's go home.", "Lucia: Don't mess this up, Jason.", "Cop: Hands where I can see them!",
            "Jason: Trophy? You call that a trophy?", "Lucia: Twelve out of a hundred, not bad."]
    for s in subs: cases.append(("subtitle", s, s))
    for m in ["$12,450", "$1,000,000", "$75"]: cases.append(("money", m, m))

    ocr = RapidOCR(); res = []
    for i, (kind, payload, clean) in enumerate(cases):
        img = frame(kind, payload, rng)
        if save: img.save(f"{save}/{i:03d}-{kind}.jpg", quality=80)
        regions = {}
        for rid, (l, t, r, b) in REGIONS.items():
            crop = img.crop((int(l * W), int(t * H), int(r * W), int(b * H)))
            buf = io.BytesIO(); crop.save(buf, "PNG")
            lines, _ = ocr(buf.getvalue())
            # top-to-bottom, left-to-right, one line per box (like ML Kit's text blocks)
            lines = sorted(lines or [], key=lambda x: (round(x[0][0][1] / 20), x[0][0][0]))
            regions[rid] = "\n".join(x[1] for x in lines)
        res.append({"id": i, "kind": kind, "clean": clean, "regions": regions})
        print(i, kind, repr(regions["mission"] or regions["alerts"] or regions["subtitle"] or regions["money"])[:70], flush=True)
    json.dump(res, open(out_path, "w"), ensure_ascii=False, indent=1)

if __name__ == "__main__":
    main()
