import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageOps

A = "/home/user/claude/assets_007/"
S = "/tmp/claude-0/s/120683491157/scratchpad/"
OUT = "/home/user/claude/conti_007/"
os.makedirs(OUT, exist_ok=True)
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"

def font(sz): return ImageFont.truetype(FONT, sz)

PW, PH = 640, 360          # panel image size (16:9)
CAP = 96                   # caption height under each panel
PAD = 28
PAPER = (246, 242, 232)
INK = (40, 36, 32)
RED = (178, 34, 34)
BLUE = (30, 90, 170)

_cache = {}
def load(p):
    if p not in _cache:
        _cache[p] = Image.open(p).convert("RGB")
    return _cache[p]

def sketch(im):
    """pencil sketch look via color dodge"""
    g = np.asarray(ImageOps.grayscale(im)).astype(np.float32)
    inv = 255 - g
    blur = np.asarray(Image.fromarray(inv.astype(np.uint8)).filter(ImageFilter.GaussianBlur(6))).astype(np.float32)
    dodge = np.clip(g * 255.0 / (255.0 - blur + 1), 0, 255)
    # add a bit of tone for dark scenes
    tone = 0.78 * dodge + 0.22 * (g * 1.4).clip(0, 255)
    out = Image.fromarray(tone.astype(np.uint8)).convert("RGB")
    # tint toward paper
    arr = np.asarray(out).astype(np.float32) / 255.0
    paper = np.array(PAPER, np.float32) / 255.0
    ink = np.array(INK, np.float32) / 255.0
    res = ink + (paper - ink) * arr
    return Image.fromarray((res * 255).astype(np.uint8))

def crop_frac(im, box):
    w, h = im.size
    x0, y0, x1, y1 = box
    return im.crop((int(x0 * w), int(y0 * h), int(x1 * w), int(y1 * h)))

def cover(im, W=PW, H=PH, focus=(0.5, 0.5)):
    w, h = im.size
    s = max(W / w, H / h)
    im = im.resize((max(W, int(w * s + 0.5)), max(H, int(h * s + 0.5))), Image.LANCZOS)
    w, h = im.size
    x = int((w - W) * focus[0]); y = int((h - H) * focus[1])
    return im.crop((x, y, x + W, y + H))

def contain(im, W=PW, H=PH):
    w, h = im.size
    sc = min(W / w, H / h)
    im = im.resize((int(w * sc), int(h * sc)), Image.LANCZOS)
    out = Image.new("RGB", (W, H), PAPER)
    out.paste(im, ((W - im.width) // 2, (H - im.height) // 2))
    return out

def blank():
    return Image.new("RGB", (PW, PH), PAPER)

# grid helpers for concept sheets (fractions)
VIV_COLS = [(.497, .652), (.660, .818), (.828, .986)]
VIV_ROWS = [(.012, .488), (.500, .962)]
def viv(name, r, c, focus=(0.5, 0.35)):
    im = load(A + name)
    x0, x1 = VIV_COLS[c]; y0, y1 = VIV_ROWS[r]
    return contain(sketch(crop_frac(im, (x0, y0, x1, y1))))

VANE_COLS = [(.545, .693), (.698, .846), (.850, .999)]
VANE_ROWS = [(.003, .493), (.500, .997)]
def vane(r, c, focus=(0.5, 0.35)):
    im = load(A + "charsheet_v3.png")
    x0, x1 = VANE_COLS[c]; y0, y1 = VANE_ROWS[r]
    return contain(sketch(crop_frac(im, (x0, y0, x1, y1))))

def bg(name, focus=(0.5, 0.5)):
    return cover(sketch(load(A + name)), focus=focus)

# ---------- drawing helpers ----------
def arrow(d, p0, p1, col=RED, w=5):
    d.line([p0, p1], fill=col, width=w)
    ang = math.atan2(p1[1] - p0[1], p1[0] - p0[0])
    L = 18
    for s in (+0.5, -0.5):
        d.line([p1, (p1[0] - L * math.cos(ang + s), p1[1] - L * math.sin(ang + s))], fill=col, width=w)

def figure(d, x, y, h, col=BLUE, label=None, back=False):
    """simple storyboard figure: head + body outline; (x,y)=feet center"""
    hr = h * 0.09
    hy = y - h + hr
    d.ellipse([x - hr, hy - hr, x + hr, hy + hr], outline=col, width=3)
    sh = y - h + 2.2 * hr
    d.polygon([(x - h * .16, sh + 6), (x + h * .16, sh + 6), (x + h * .12, y - h * .45), (x - h * .12, y - h * .45)], outline=col, width=3)
    d.line([(x - h * .08, y - h * .45), (x - h * .09, y)], fill=col, width=3)
    d.line([(x + h * .08, y - h * .45), (x + h * .09, y)], fill=col, width=3)
    if label:
        f = font(18)
        tw = d.textlength(label, font=f)
        d.rectangle([x - tw / 2 - 5, hy - hr - 30, x + tw / 2 + 5, hy - hr - 6], fill=(255, 255, 255))
        d.text((x - tw / 2, hy - hr - 29), label, font=f, fill=col)

def tag(d, xy, text, col=RED, sz=20):
    f = font(sz)
    tw = d.textlength(text, font=f)
    x, y = xy
    d.rectangle([x - 4, y - 2, x + tw + 4, y + sz + 6], fill=(255, 255, 255), outline=col, width=2)
    d.text((x, y), text, font=f, fill=col)

def hatch(d, box, col=(120, 115, 105), step=10):
    x0, y0, x1, y1 = box
    for i in range(int(x0) - int(y1 - y0), int(x1), step):
        d.line([(max(x0, i), y0 + max(0, x0 - i)), (min(x1, i + (y1 - y0)), min(y1, y0 + (x1 - i)))], fill=col, width=1)

# ---------- vector panels ----------
def p_floor_display():
    im = blank(); d = ImageDraw.Draw(im)
    d.rectangle([150, 60, 490, 300], outline=INK, width=4)
    d.rectangle([180, 100, 460, 230], outline=INK, width=3)
    hatch(d, (182, 102, 458, 228))
    f = font(80)
    d.rectangle([200, 115, 440, 215], fill=PAPER)
    d.text((215, 118), "98 99", font=f, fill=(150, 145, 135))
    arrow(d, (250, 260), (390, 260))
    d.text((395, 228), "X", font=font(64), fill=RED)
    d.polygon([(310, 30), (330, 52), (290, 52)], outline=INK, width=3)
    return im

def p_elevator_inside():
    im = cover(sketch(crop_frac(load(S + "elev.jpg"), (0.0, 0.0, 0.72, 1.0))))
    d = ImageDraw.Draw(im)
    figure(d, 230, 350, 230, col=BLUE, label="아르고스", back=True)
    figure(d, 420, 350, 215, col=RED, label="비비안 안드로이드", back=True)
    tag(d, (14, 14), "엘리베이터 안 · 뒷모습")
    return im

def p_tablet():
    im = blank(); d = ImageDraw.Draw(im)
    d.rounded_rectangle([170, 50, 470, 310], 18, outline=INK, width=5)
    d.rounded_rectangle([190, 70, 450, 290], 10, fill=(205, 222, 240), outline=BLUE, width=3)
    d.text((282, 100), "X", font=font(110), fill=BLUE)
    d.rectangle([215, 255, 425, 270], outline=BLUE, width=2)
    d.rectangle([215, 255, 425, 270], fill=BLUE)
    for i in range(6):
        a = i * math.pi / 3
        d.line([(320 + 175 * math.cos(a), 180 + 150 * math.sin(a)), (320 + 200 * math.cos(a), 180 + 170 * math.sin(a))], fill=BLUE, width=3)
    tag(d, (14, 14), "글자 없이 아이콘만", col=BLUE)
    return im

def p_neck_chip():
    im = blank(); d = ImageDraw.Draw(im)
    # back of head and neck
    d.ellipse([200, 20, 440, 230], outline=INK, width=4)
    hatch(d, (215, 30, 425, 150), step=7)
    d.line([(255, 215), (240, 340)], fill=INK, width=4)
    d.line([(385, 215), (400, 340)], fill=INK, width=4)
    d.line([(150, 340), (240, 300), (400, 300), (490, 340)], fill=INK, width=4)
    d.rectangle([292, 240, 348, 280], outline=BLUE, width=4)
    d.text((306, 236), "X", font=font(40), fill=BLUE)
    for r in (40, 58):
        d.ellipse([320 - r, 260 - r * .7, 320 + r, 260 + r * .7], outline=BLUE, width=2)
    tag(d, (14, 14), "목 뒤 칩 · 파랗게 켜짐", col=BLUE)
    return im

def p_workers():
    im = blank(); d = ImageDraw.Draw(im)
    d.line([(0, 300), (640, 300)], fill=INK, width=3)
    hatch(d, (0, 0, 640, 60), step=12)
    for i, x in enumerate(range(70, 640, 100)):
        figure(d, x, 300, 180 - (i % 2) * 12, col=INK)
        d.rectangle([x - 6, 300 - 168, x + 6, 300 - 158], fill=BLUE)
    arrow(d, (40, 340), (600, 340), col=BLUE)
    tag(d, (14, 70), "지하 노동 구역 · 차례로 칩 점등 → 다시 노동", col=BLUE)
    return im

def p_contrast():
    left = cover(sketch(crop_frac(load(A + "vivandroid_B_wine_fruit_v2.png"), (VIV_COLS[0][0], VIV_ROWS[1][0], VIV_COLS[0][1], VIV_ROWS[1][1]))), W=PW // 2, H=PH, focus=(0.5, 0.75))
    im = blank(); im.paste(left, (0, 0))
    d = ImageDraw.Draw(im)
    d.line([(320, 0), (320, 360)], fill=INK, width=4)
    # gray ration tray
    d.rectangle([370, 150, 600, 290], outline=INK, width=4)
    d.rectangle([385, 165, 470, 275], outline=INK, width=3); hatch(d, (387, 167, 468, 273), step=6)
    d.rectangle([480, 165, 585, 215], outline=INK, width=3)
    d.rectangle([480, 225, 585, 275], outline=INK, width=3)
    tag(d, (14, 14), "베인의 과일")
    tag(d, (334, 14), "노동자의 회색 배급", col=INK)
    return im

def p_door_split():
    im = bg("bg_03_grand_door.png")
    d = ImageDraw.Draw(im)
    arrow(d, (300, 180), (170, 180)); arrow(d, (340, 180), (470, 180))
    tag(d, (14, 14), "X가 둘로 갈라지며 문이 열린다")
    return im

def p_reveal():
    im = bg("bg_vane_room_mid_v1.png")
    d = ImageDraw.Draw(im)
    figure(d, 320, 225, 70, col=RED, label="베인 (누움)")
    figure(d, 240, 232, 72, col=BLUE, label="C")
    figure(d, 400, 232, 72, col=BLUE, label="D")
    figure(d, 200, 250, 78, col=BLUE)
    figure(d, 445, 250, 78, col=BLUE)
    figure(d, 250, 360, 120, col=INK, label="아르고스")
    figure(d, 390, 360, 115, col=INK, label="비비안")
    tag(d, (14, 14), "단독 샷 · 첫 프레임 이미지 고정")
    return im

def p_corridor_walk():
    im = bg("bg_02_corridor.png")
    d = ImageDraw.Draw(im)
    figure(d, 250, 340, 150, col=BLUE, label="아르고스")
    figure(d, 400, 340, 140, col=RED, label="비비안")
    figure(d, 325, 225, 70, col=INK, label="H (앞장)")
    arrow(d, (325, 330), (325, 245))
    return im

def p_reception():
    im = bg("bg_01_elevator_reception.png")
    d = ImageDraw.Draw(im)
    figure(d, 320, 225, 95, col=RED, label="H 낭독자 (인사)")
    tag(d, (14, 14), "문 열림 · 정면 리셉션")
    return im

def p_vane_touch():
    im = vane(1, 2, focus=(0.5, 0.3))
    d = ImageDraw.Draw(im)
    arrow(d, (560, 90), (400, 190))
    tag(d, (430, 40), "X 마디로 툭")
    return im

def annotate(im, text, col=RED, pos=(14, 14)):
    d = ImageDraw.Draw(im); tag(d, pos, text, col=col); return im

def p_endA():
    im = vane(0, 2, focus=(0.5, 0.3))
    d = ImageDraw.Draw(im)
    d.rectangle([380, 225, 414, 255], outline=BLUE, width=4)
    d.text((387, 222), "X", font=font(26), fill=BLUE)
    arrow(d, (560, 320), (420, 255), col=BLUE)
    tag(d, (14, 14), "목 뒤 칩 점등 · 계속 먹는다", col=BLUE)
    return im


# ---------- v2 panels ----------
def p_reflection():
    door = cover(crop_frac(load(S + "elev.jpg"), (0.0, 0.0, 0.72, 1.0)))
    ar = crop_frac(load(S + "argos_sheet.png"), (.03, .02, .20, .98))
    va = crop_frac(load(S + "viv_android.png"), (.02, .02, .17, .98))
    for im_, x, op in ((ar, 175, .55), (va, 360, .75)):
        f = im_.resize((int(im_.width * 330 / im_.height), 330))
        g = np.asarray(f.convert("L")).astype(np.float32)
        m = np.clip((248 - g) * 4, 0, 255) * op
        mask = Image.fromarray(m.astype(np.uint8)).filter(ImageFilter.GaussianBlur(5))
        door.paste(f.filter(ImageFilter.GaussianBlur(4)), (x, 25), mask)
    im = sketch(door.filter(ImageFilter.GaussianBlur(1)))
    d = ImageDraw.Draw(im)
    d.line([(320, 0), (320, 360)], fill=INK, width=3)
    tag(d, (14, 14), "닫힌 문 · 뿌연 반사")
    tag(d, (150, 290), "아르고스(반사)", col=BLUE, sz=18)
    tag(d, (340, 290), "비비안 안드로이드(반사)", col=RED, sz=18)
    return im

def p_elev_open():
    im = cover(sketch(crop_frac(load(S + "elev.jpg"), (0.0, 0.0, 0.72, 1.0))))
    d = ImageDraw.Draw(im)
    d.rectangle([280, 0, 360, 360], fill=(255, 252, 240))
    for i in range(9):
        d.line([(320, 180), (320 + 300 * math.cos(i * math.pi / 8 + math.pi / 2), 180 - 300 * math.sin(i * math.pi / 8 + math.pi / 2))], fill=(225, 210, 170), width=2)
    d.rectangle([280, 0, 360, 360], outline=INK, width=2)
    arrow(d, (260, 180), (140, 180)); arrow(d, (380, 180), (500, 180))
    tag(d, (14, 14), "엘리베이터 문 열림 · 빛이 쏟아짐")
    return im

def p_interior():
    im = bg("bg_vane_room_mid_v1.png")
    d = ImageDraw.Draw(im)
    figure(d, 320, 225, 60, col=RED, label="베인 (소파)")
    figure(d, 150, 360, 150, col=INK, label="아르고스", back=True)
    figure(d, 500, 360, 145, col=INK, label="비비안", back=True)
    tag(d, (14, 14), "단독 샷 · 첫 프레임 고정 · 공간 분위기")
    return im

def p_flick():
    im = vane(1, 2)
    d = ImageDraw.Draw(im)
    d.arc([380, 60, 520, 200], 200, 320, fill=RED, width=5)
    d.arc([400, 80, 500, 180], 200, 320, fill=RED, width=3)
    tag(d, (14, 14), "손가락 까딱 · 시선은 포도에")
    return im

def p_tablet_text(title, sub, done=False):
    im = blank(); d = ImageDraw.Draw(im)
    d.rounded_rectangle([140, 40, 500, 320], 18, outline=INK, width=5)
    fill = (205, 222, 240) if done else (236, 233, 224)
    d.rounded_rectangle([160, 60, 480, 300], 10, fill=fill, outline=BLUE, width=3)
    d.text((240, 82), "X", font=font(70), fill=BLUE)
    f = font(32); tw = d.textlength(title, font=f)
    d.text((320 - tw / 2, 175), title, font=f, fill=BLUE)
    d.rectangle([190, 240, 450, 258], outline=BLUE, width=2)
    d.rectangle([190, 240, 450 if done else 230, 258], fill=BLUE)
    tag(d, (14, 14), sub, col=BLUE)
    if not done:
        arrow(d, (600, 330), (440, 250))
        tag(d, (520, 290), "X 마디 툭", sz=18)
    return im

def cubes(d, x0, y0, cw, ch, nx, ny, col=INK):
    for j in range(ny):
        for i in range(nx):
            x = x0 + i * cw; y = y0 + j * ch
            d.rectangle([x, y, x + cw - 6, y + ch - 6], outline=col, width=2)
            d.polygon([(x, y), (x + 10, y - 8), (x + cw + 4, y - 8), (x + cw - 6, y)], outline=col)

def p_riot():
    im = blank(); d = ImageDraw.Draw(im)
    cubes(d, 20, 55, 60, 42, 10, 2)
    d.line([(0, 300), (640, 300)], fill=INK, width=3)
    for i, x in enumerate(range(60, 640, 90)):
        figure(d, x, 300, 150, col=INK)
        hy = 300 - 150 + 13
        side = -1 if i % 2 else 1
        d.line([(x + side * 20, hy + 30), (x + side * 38, hy - 25)], fill=RED, width=4)
        d.ellipse([x + side * 38 - 7, hy - 32, x + side * 38 + 7, hy - 18], outline=RED, width=3)
    for (x, y) in ((110, 200), (340, 190), (520, 210)):
        for k in range(7):
            a = k * math.pi / 3.5
            d.line([(x, y), (x + 22 * math.cos(a), y - 22 * abs(math.sin(a)) - 6)], fill=(200, 120, 40), width=3)
    tag(d, (14, 10), "큐브 박스 · 노동 현장 · 폭동")
    return im

def p_riot_close():
    im = blank(); d = ImageDraw.Draw(im)
    d.ellipse([220, 20, 420, 200], outline=INK, width=4)
    hatch(d, (235, 30, 405, 120), step=7)
    d.line([(265, 190), (250, 320)], fill=INK, width=4); d.line([(375, 190), (390, 320)], fill=INK, width=4)
    d.line([(150, 340), (250, 300), (390, 300), (500, 340)], fill=INK, width=4)
    d.rectangle([296, 215, 344, 250], outline=(130, 125, 115), width=3)
    d.text((308, 211), "X", font=font(34), fill=(130, 125, 115))
    d.line([(470, 300), (560, 80)], fill=RED, width=6)
    d.ellipse([540, 50, 590, 100], outline=RED, width=4)
    tag(d, (14, 14), "뒷목 · 칩은 꺼진 상태 · 주먹을 치켜든다", col=INK)
    return im

def neck(d, x, y, s, lit=True):
    d.ellipse([x - 50 * s, y - 90 * s, x + 50 * s, y], outline=INK, width=3)
    d.line([(x - 22 * s, y - 5 * s), (x - 26 * s, y + 50 * s)], fill=INK, width=3)
    d.line([(x + 22 * s, y - 5 * s), (x + 26 * s, y + 50 * s)], fill=INK, width=3)
    d.rectangle([x - 12 * s, y + 8 * s, x + 12 * s, y + 26 * s], fill=BLUE if lit else None, outline=BLUE, width=2)
    if lit:
        d.ellipse([x - 26 * s, y, x + 26 * s, y + 34 * s], outline=BLUE, width=2)

def p_chips_all():
    im = blank(); d = ImageDraw.Draw(im)
    for j, y in enumerate((120, 270)):
        for i in range(6):
            neck(d, 70 + i * 100 + (j * 50), y, 0.8 if j else 0.95)
    tag(d, (14, 14), "모든 목 뒤 칩이 동시에 파랗게", col=BLUE)
    return im

def p_docile():
    im = blank(); d = ImageDraw.Draw(im)
    cubes(d, 20, 55, 60, 42, 10, 2)
    d.line([(0, 300), (640, 300)], fill=INK, width=3)
    for x in range(60, 640, 90):
        figure(d, x, 300, 150, col=INK)
        d.rectangle([x - 6, 300 - 140, x + 6, 300 - 130], fill=BLUE)
        d.line([(x, 300 - 150 + 30), (x + 14, 300 - 150 + 44)], fill=BLUE, width=3)
    tag(d, (14, 10), "같은 순간 · 같은 각도로 고개 숙임 · 정적", col=BLUE)
    return im

def p_repeat():
    im = blank(); d = ImageDraw.Draw(im)
    d.line([(0, 290), (640, 290)], fill=INK, width=3)
    for x in range(80, 640, 120):
        figure(d, x, 290, 140, col=INK)
        d.rectangle([x - 5, 290 - 130, x + 5, 290 - 121], fill=BLUE)
        d.rectangle([x + 20, 230, x + 50, 260], outline=INK, width=2)
    d.arc([200, 300, 440, 360], 0, 180, fill=BLUE, width=3)
    arrow(d, (215, 335), (205, 322), col=BLUE, w=3)
    tag(d, (14, 14), "같은 동작 · 같은 박자 · 반복", col=BLUE)
    return im

def p_cube_learn():
    im = blank(); d = ImageDraw.Draw(im)
    for j in range(3):
        for i in range(5):
            x = 30 + i * 120; y = 50 + j * 100
            d.rectangle([x, y, x + 105, y + 90], outline=INK, width=2)
            d.rectangle([x + 55, y + 15, x + 95, y + 45], fill=(205, 222, 240), outline=BLUE, width=2)
            d.ellipse([x + 18, y + 30, x + 34, y + 46], outline=INK, width=2)
            d.line([(x + 26, y + 46), (x + 26, y + 80)], fill=INK, width=2)
            d.rectangle([x + 21, y + 48, x + 31, y + 54], fill=BLUE)
    tag(d, (14, 10), "큐브마다 한 명 · 화면을 보며 학습", col=BLUE)
    return im

def p_vane_chip():
    im = vane(1, 0)
    d = ImageDraw.Draw(im)
    d.rectangle([258, 196, 286, 216], fill=BLUE, outline=BLUE)
    d.ellipse([242, 186, 302, 226], outline=BLUE, width=3)
    arrow(d, (520, 300), (306, 214), col=BLUE)
    tag(d, (14, 14), "베인의 목 뒤에도 · 칩이 파랗게", col=BLUE)
    tag(d, (420, 40), "포도 씹다 0.5초 정지", sz=18)
    return im

def p_pullback():
    im = blank(); d = ImageDraw.Draw(im)
    cw, ch = 52, 40
    for j in range(9):
        for i in range(13):
            x = -6 + i * cw; y = 2 + j * ch
            d.rectangle([x, y, x + cw - 4, y + ch - 4], outline=(120, 115, 105), width=1)
            d.rectangle([x + 18, y + 10, x + 30, y + 28], outline=(160, 155, 145), width=1)
    room = cover(sketch(load(A + "bg_vane_room_mid_v1.png")), W=cw - 6, H=ch - 6)
    rx, ry = -6 + 6 * cw, 2 + 4 * ch
    im.paste(room, (rx + 1, ry + 1))
    d.rectangle([rx, ry, rx + cw - 4, ry + ch - 4], outline=RED, width=3)
    arrow(d, (rx + 110, ry - 80), (rx + cw, ry), col=RED)
    tag(d, (rx + 60, ry - 120), "베인의 방")
    tag(d, (14, 300), "카메라가 끝없이 물러난다 → 블랙 · X")
    return im

# ---------- shot list ----------
SHOTS = [
    ("B1", "1", "4초", p_reflection, "닫힌 엘리베이터 문. 그 앞에 선 아르고스와 비비안 안드로이드가 문에 뿌옇게 비친다."),
    ("B1", "2", "3초", p_elev_open, "문이 가운데서 갈라지며 열리고, 빛이 쏟아진다."),
    ("B2", "3", "5초", p_door_split, "거대한 문. 가운데 X가 둘로 갈라지며 천천히 열린다."),
    ("B2", "4", "6초", p_interior, "폐허 속 아지트. 어두운 방 한가운데 거대한 소파가 보인다."),
    ("B3", "5", "3초", lambda: annotate(vane(1, 1), "소파에 깊게 파묻혀 누움"), "소파에 늘어지게 누운 베인. 흰 가운이 흘러내려 있다."),
    ("B3", "6", "2초", lambda: annotate(viv("vivandroid_B_wine_fruit_v2.png", 1, 1), "잔이 비면 바로 채운다"), "베인이 와인을 들이켜자, 비비안이 곧바로 잔을 채운다."),

    ("B3", "7", "2초", lambda: annotate(viv("vivandroid_B_wine_fruit_v2.png", 1, 0), "차가운 포도"), "은쟁반 위의 차가운 포도. 베인은 한 알씩 떼어 입에 넣는다."),
    ("B4", "8", "1.5초", lambda: annotate(viv("vivandroid_A_massage_v2.png", 0, 2), "탑뷰 · 마사지"), "[위에서] 관절 손가락이 어깨를 누른다."),
    ("B4", "9", "1.5초", lambda: annotate(viv("vivandroid_F_gourmet.png", 1, 0), "로우앵글 · 고기"), "[아래에서] 포크에 꽂힌 고기가 입으로 들어간다."),
    ("B4", "10", "1.5초", lambda: annotate(viv("vivandroid_C_companion_v2.png", 1, 0), "클로즈업 · 시가 (건네는 동작)"), "[가까이] 불붙은 시가가 건네진다."),
    ("B4", "11", "1.5초", lambda: annotate(viv("vivandroid_E_vault.png", 1, 0), "익스트림 클로즈업 · 반지"), "[아주 가까이] X 문신 손가락에 반지가 하나 더."),
    ("B5", "12", "3초", lambda: annotate(contain(sketch(crop_frac(load(S + "argos_sheet.png"), (.62, .02, .79, .33)))), "무언가 말하려는 듯", col=BLUE), "모든 걸 지켜보던 아르고스. 무언가 말하려는 듯 고개를 든다."),

    ("B5", "13", "2초", p_flick, "베인은 쳐다보지도 않고 손가락만 까딱인다."),
    ("B5", "14", "3초", lambda: annotate(viv("vivandroid_H_herald.png", 0, 2), "비서 · 무릎 꿇고 태블릿"), "비서 비비안이 무릎을 꿇고 태블릿을 내민다."),
    ("B5", "15", "2초", lambda: p_tablet_text("VERSION UPDATE", "화면: VERSION UPDATE"), "화면에는 'VERSION UPDATE'. 베인이 포도즙 묻은 X 마디로 툭 누른다."),
    ("B5", "16", "2초", lambda: p_tablet_text("UPDATE COMPLETE", "화면: UPDATE COMPLETE", done=True), "'UPDATE COMPLETE'. 단 2초."),
    ("B6", "17", "4초", p_riot, "같은 시각, 큐브 박스가 쌓인 노동 현장. 사람들이 폭동을 일으키고 있다."),
    ("B6", "18", "3초", p_riot_close, "주먹을 치켜든 남자의 뒷목. 꺼져 있는 칩."),

    ("B6", "19", "2초", p_chips_all, "모든 목 뒤 칩이 동시에 파랗게 켜진다."),
    ("B6", "20", "3초", p_docile, "그 순간 모두가 멈춘다. 같은 각도로 고개를 숙이고, 조용해진다."),
    ("B7", "21", "3초", p_repeat, "다시 노동. 같은 동작, 같은 박자가 끝없이 반복된다."),
    ("B7", "22", "3초", p_cube_learn, "큐브 안에서는 한 명씩 화면을 보며 학습된다."),
    ("B8", "23", "3초", p_vane_chip, "[반전] 포도를 씹던 베인이 0.5초 멈춘다. 그의 목 뒤에서도 칩이 파랗게 켜진다."),
    ("B8", "24", "6초", p_pullback, "다시 씹기 시작하는 베인. 카메라가 물러나면, 그의 방도 끝없이 쌓인 큐브 중 하나다."),
]

STORIES = [
    ("01  도착 · 공개 (B1–B3)",
     "닫힌 엘리베이터 문에 아르고스와 비비안 안드로이드가 뿌옇게 비친다. 문이 열리고, 거대한 문의 X가 갈라지면 "
     "폐허 속 아지트 한가운데 AI의 창조자 베인이 소파에 파묻혀 있다. 술과 차가운 포도, 끝없이 채워지는 잔."),
    ("02  향락 몽타주 (B3–B5)",
     "마사지, 고기, 시가, 반지. 위에서, 아래에서, 가까이에서 1.5초씩 짧게 스친다. "
     "닉스를 잃고 '더 위대한 지성'을 찾아온 아르고스는 무언가 말하려 하지만, 베인은 그를 쳐다보지도 않는다."),
    ("03  승인 · 폭동 (B5–B6)",
     "베인은 손가락만 까딱인다. 비서 비비안이 무릎을 꿇고 내민 화면에는 VERSION UPDATE. 포도즙 묻은 X 마디로 툭, 2초 만에 UPDATE COMPLETE. "
     "같은 시각, 큐브 박스가 쌓인 노동 현장에서는 칩이 꺼진 사람들이 폭동을 일으키고 있다."),
    ("04  진압 · 반복 · 반전 (B6–B8)",
     "모든 목 뒤 칩이 동시에 파랗게 켜지고, 폭동은 한순간에 정적이 된다. 다시 노동, 다시 학습. "
     "그리고 포도를 씹던 베인이 0.5초 멈춘다. 그의 목 뒤에서도 칩이 켜진다. 카메라가 물러나면 그의 방 역시 끝없는 큐브 중 하나일 뿐이다. "
     "창조자조차 '향락'을 학습 중인 표본이었다."),
]
GROUPS = [SHOTS[0:6], SHOTS[6:12], SHOTS[12:18], SHOTS[18:24]]

def wrap(d, text, f, width):
    lines, cur = [], ""
    for ch in text:
        if d.textlength(cur + ch, font=f) > width:
            lines.append(cur); cur = ch
        else:
            cur += ch
    if cur: lines.append(cur)
    return lines

def make_sheet(idx, shots, story):
    cols = 3 if len(shots) == 3 else 2
    rows = math.ceil(len(shots) / cols)
    W = PAD + cols * (PW + PAD)
    header = 84
    meas = ImageDraw.Draw(Image.new("RGB", (10, 10)))
    sf = font(26)
    story_lines = wrap(meas, story[1], sf, W - 2 * PAD - 20)
    story_h = 70 + len(story_lines) * 40 + PAD
    H = header + rows * (PH + CAP + PAD) + story_h
    sheet = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(sheet)
    d.text((PAD, 22), f"OBSERVED 007  ·  콘티 스케치 v2  {idx}/{len(GROUPS)}", font=font(34), fill=INK)
    d.line([(PAD, header - 10), (W - PAD, header - 10)], fill=INK, width=2)
    for i, (blk, no, dur, fn, cap) in enumerate(shots):
        r, c = divmod(i, cols)
        x = PAD + c * (PW + PAD); y = header + r * (PH + CAP + PAD)
        img = fn()
        sheet.paste(img, (x, y))
        d.rectangle([x, y, x + PW, y + PH], outline=INK, width=3)
        lab = f"#{no}  {blk}  ·  {dur}"
        lf = font(22)
        tw = d.textlength(lab, font=lf)
        d.rectangle([x + PW - tw - 18, y + PH - 38, x + PW - 4, y + PH - 4], fill=INK)
        d.text((x + PW - tw - 10, y + PH - 35), lab, font=lf, fill=PAPER)
        cf = font(23)
        for j, line in enumerate(wrap(d, cap, cf, PW - 10)[:3]):
            d.text((x + 4, y + PH + 10 + j * 30), line, font=cf, fill=INK)
    sy = header + rows * (PH + CAP + PAD)
    d.rectangle([PAD, sy, W - PAD, H - PAD], outline=INK, width=2)
    d.text((PAD + 14, sy + 14), story[0], font=font(30), fill=RED)
    for j, line in enumerate(story_lines):
        d.text((PAD + 14, sy + 62 + j * 40), line, font=sf, fill=INK)
    p = os.path.join(OUT, f"conti_007_v2_{idx}of{len(GROUPS)}.png")
    sheet.save(p)
    return p

paths = [make_sheet(i + 1, g, STORIES[i]) for i, g in enumerate(GROUPS)]
print("\n".join(paths))
