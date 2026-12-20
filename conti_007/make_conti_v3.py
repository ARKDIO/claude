import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageOps

A = "/home/user/claude/assets_007/"
S = "/tmp/claude-0/s/120683491157/scratchpad/"
OUT = "/home/user/claude/conti_007/"
END_OUT = "/home/user/claude/conti_007/endings/"
os.makedirs(END_OUT, exist_ok=True)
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
    tag(d, (14, 14), "손가락 까딱 · 시선은 잔에")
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


# ================= v3 composition panels =================
def room(a=0.55, dark=False):
    im = Image.blend(bg("bg_vane_room_mid_v1.png"), Image.new("RGB", (PW, PH), PAPER), a)
    if dark:
        im = Image.blend(im, Image.new("RGB", (PW, PH), (70, 66, 60)), 0.45)
    return im

def sofa(d, x0, y0, x1, y1, col=INK):
    h = y1 - y0
    d.rounded_rectangle([x0, y0, x1, y0 + h * .5], 20, outline=col, width=3, fill=(236, 231, 220))
    d.rounded_rectangle([x0 - 14, y0 + h * .42, x1 + 14, y1], 14, outline=col, width=3, fill=(240, 236, 226))
    d.ellipse([x0 - 34, y0 + h * .3, x0 + 10, y1], outline=col, width=3, fill=(236, 231, 220))
    d.ellipse([x1 - 10, y0 + h * .3, x1 + 34, y1], outline=col, width=3, fill=(236, 231, 220))

def recline(d, x, y, s, col=RED, label=None):
    r = 15 * s
    d.ellipse([x - r, y - r, x + r, y + r], outline=col, width=3, fill=(255, 250, 245))
    d.polygon([(x + r * .6, y - r * .9), (x + 120 * s, y - 14 * s), (x + 128 * s, y + 24 * s), (x + r * .4, y + r * 1.1)], outline=col, width=3)
    d.line([(x + 125 * s, y - 4 * s), (x + 215 * s, y + 4 * s)], fill=col, width=3)
    d.line([(x + 125 * s, y + 16 * s), (x + 210 * s, y + 22 * s)], fill=col, width=3)
    if label:
        tag(d, (x - 30 * s, y - r - 34), label, col=col, sz=18)

def kneel(d, x, y, h, col=BLUE, label=None):
    hr = h * .1
    d.ellipse([x - hr, y - h, x + hr, y - h + 2 * hr], outline=col, width=3)
    d.polygon([(x - h * .15, y - h + 2.3 * hr), (x + h * .15, y - h + 2.3 * hr), (x + h * .12, y - h * .4), (x - h * .12, y - h * .4)], outline=col, width=3)
    d.line([(x - h * .08, y - h * .4), (x - h * .3, y - h * .2), (x - h * .3, y)], fill=col, width=3)
    d.line([(x + h * .08, y - h * .4), (x + h * .12, y)], fill=col, width=3)
    if label:
        tag(d, (x - 40, y - h - 34), label, col=col, sz=18)

def head(d, x, y, r, col, glasses=False, fill=(255, 250, 245)):
    d.ellipse([x - r, y - r, x + r, y + r], outline=col, width=4, fill=fill)
    if glasses:
        d.ellipse([x - r * .55, y - r * .2, x - r * .1, y + r * .2], outline=col, width=2)
        d.ellipse([x + r * .1, y - r * .2, x + r * .55, y + r * .2], outline=col, width=2)

def glass(d, x, y, col=RED):
    d.polygon([(x - 12, y - 30), (x + 12, y - 30), (x + 4, y - 6), (x - 4, y - 6)], outline=col, width=3)
    d.line([(x, y - 6), (x, y + 10)], fill=col, width=3); d.line([(x - 9, y + 10), (x + 9, y + 10)], fill=col, width=3)

def cam(d, text):
    tag(d, (14, 14), text)

def p_room_reveal():
    im = room(0.45); d = ImageDraw.Draw(im)
    sofa(d, 250, 200, 400, 250)
    recline(d, 270, 214, 0.55, label="베인")
    for x, y in ((225, 250), (420, 250), (300, 270), (360, 272)):
        figure(d, x, y, 70, col=BLUE)
    figure(d, 120, 360, 160, col=INK, label="아르고스", back=True)
    figure(d, 530, 360, 150, col=INK, label="비비안 안드로이드", back=True)
    cam(d, "와이드 · 단독 샷 · 첫 프레임 고정")
    return im

def p_vane_sofa():
    im = room(0.7); d = ImageDraw.Draw(im)
    sofa(d, 60, 140, 580, 330)
    recline(d, 120, 205, 1.75, label="베인 (흰 가운)")
    glass(d, 210, 150)
    cam(d, "측면 MS · 소파에 파묻힌 베인")
    return im

def p_wine_pour():
    im = room(0.7); d = ImageDraw.Draw(im)
    sofa(d, -40, 200, 380, 360)
    head(d, 150, 230, 42, RED, glasses=True)
    d.line([(190, 250), (300, 200)], fill=RED, width=4)
    glass(d, 310, 200)
    figure(d, 470, 360, 300, col=BLUE, label="비비안 (와인)")
    d.polygon([(360, 120), (400, 110), (410, 150), (370, 160)], outline=BLUE, width=3)
    arrow(d, (365, 150), (322, 168), col=BLUE, w=3)
    cam(d, "투샷 · 잔이 비면 바로 채운다")
    return im

def p_top_serve():
    im = blank(); d = ImageDraw.Draw(im)
    hatch(d, (0, 0, 640, 360), step=22, col=(215, 208, 195))
    d.rounded_rectangle([170, 110, 470, 250], 40, outline=INK, width=4, fill=(240, 236, 226))
    d.ellipse([200, 155, 236, 191], outline=RED, width=4, fill=(255, 250, 245))
    d.ellipse([232, 148, 420, 198], outline=RED, width=4)
    d.text((290, 160), "베인", font=font(20), fill=RED)
    for (x, y, t) in ((200, 80, "마사지"), (330, 70, "고기"), (500, 150, "시가"), (300, 285, "와인")):
        d.ellipse([x - 22, y - 22, x + 22, y + 22], outline=BLUE, width=4, fill=(225, 235, 248))
        tag(d, (x + 26, y - 12), t, col=BLUE, sz=18)
    cam(d, "탑뷰 와이드 · 사방에서 동시에 시중")
    return im

def p_massage_side():
    im = room(0.75); d = ImageDraw.Draw(im)
    figure(d, 300, 330, 300, col=BLUE)
    d.polygon([(200, 360), (250, 250), (350, 250), (420, 360)], fill=(240, 228, 224), outline=RED)
    d.line([(200, 360), (250, 250), (350, 250), (420, 360)], fill=RED, width=4)
    head(d, 300, 170, 70, RED, glasses=True)
    for hx in (240, 375):
        for k in range(4):
            d.line([(hx + k * 9, 225), (hx + k * 9 + 4, 262)], fill=BLUE, width=4)
    tag(d, (430, 120), "뒤에서 관절 손가락", col=BLUE, sz=18)
    cam(d, "측면 MS · 베인 얼굴 + 어깨 마사지")
    return im

def p_fork_low():
    im = room(0.75); d = ImageDraw.Draw(im)
    head(d, 420, 110, 75, RED, glasses=True)
    d.ellipse([400, 140, 440, 165], outline=RED, width=3)
    d.line([(330, 360), (360, 210), (480, 210), (520, 360)], fill=RED, width=4)
    d.line([(60, 330), (370, 160)], fill=BLUE, width=6)
    for k in range(3):
        d.line([(370, 160), (385 + k * 6, 145 - k * 4)], fill=BLUE, width=3)
    d.ellipse([340, 150, 380, 180], fill=(160, 90, 70))
    tag(d, (40, 280), "비비안의 손 · 포크", col=BLUE, sz=18)
    cam(d, "로우앵글 · 고기를 받아먹는 베인")
    return im

def p_cigar_ots():
    im = room(0.65); d = ImageDraw.Draw(im)
    figure(d, 420, 340, 260, col=BLUE, label="비비안 (시가)")
    d.line([(400, 190), (330, 200)], fill=BLUE, width=4)
    d.line([(330, 200), (300, 202)], fill=(120, 70, 40), width=7)
    for k in range(3):
        d.arc([280 - k * 8, 150 - k * 18, 310 - k * 8, 190 - k * 18], 180, 360, fill=(140, 135, 125), width=2)
    d.pieslice([-120, 120, 260, 520], 270, 360, fill=(225, 205, 200), outline=RED, width=4)
    d.ellipse([60, 40, 210, 190], outline=RED, width=4, fill=(235, 220, 215))
    tag(d, (20, 300), "베인의 어깨 (전경)", sz=18)
    cam(d, "베인 어깨 너머 · 시가를 건넨다")
    return im

def p_argos_ots():
    im = room(0.5); d = ImageDraw.Draw(im)
    sofa(d, 330, 190, 470, 235)
    recline(d, 348, 202, 0.5)
    for x in (320, 490, 380, 440):
        figure(d, x, 250, 62, col=BLUE)
    d.polygon([(40, 360), (70, 150), (210, 150), (240, 360)], fill=(55, 50, 46))
    d.ellipse([90, 80, 190, 165], fill=(40, 36, 32))
    d.ellipse([40, 120, 240, 160], fill=(40, 36, 32))
    tag(d, (250, 110), "베인은 쳐다보지 않는다", sz=18)
    tag(d, (14, 320), "아르고스 (등)", col=INK, sz=18)
    cam(d, "아르고스 뒤 · 무언가 말하려는 듯")
    return im

def p_kneel_tablet():
    im = room(0.7); d = ImageDraw.Draw(im)
    sofa(d, 30, 170, 400, 330)
    recline(d, 70, 225, 1.3, label="베인 (보지 않음)")
    kneel(d, 500, 340, 230, label="비서 비비안")
    d.rectangle([380, 190, 440, 240], outline=BLUE, width=4, fill=(225, 235, 248))
    arrow(d, (470, 215), (445, 215), col=BLUE, w=3)
    cam(d, "투샷 · 무릎 꿇고 태블릿을 내민다")
    return im

def p_black(text, sub=""):
    im = Image.new("RGB", (PW, PH), (22, 20, 18)); d = ImageDraw.Draw(im)
    f = font(120); tw = d.textlength(text, font=f)
    d.text((320 - tw / 2, 90), text, font=f, fill=(230, 225, 215))
    if sub:
        f2 = font(22); tw = d.textlength(sub, font=f2)
        d.text((320 - tw / 2, 270), sub, font=f2, fill=(180, 175, 165))
    return im

# ---------- ending panels ----------
def p_cube_mimic():
    im = blank(); d = ImageDraw.Draw(im)
    d.rectangle([60, 30, 580, 340], outline=INK, width=4)
    d.rectangle([340, 70, 540, 210], outline=BLUE, width=3, fill=(225, 235, 248))
    d.polygon([(420, 110), (470, 100), (480, 140), (430, 150)], outline=BLUE, width=3)
    arrow(d, (430, 145), (400, 175), col=BLUE, w=3)
    figure(d, 200, 330, 230, col=INK)
    d.rectangle([194, 330 - 205, 206, 330 - 195], fill=BLUE)
    d.line([(220, 200), (290, 170)], fill=INK, width=4)
    arrow(d, (285, 175), (265, 205), col=INK, w=3)
    tag(d, (14, 14), "큐브 안 · 화면 속 '따르는 손'을 따라 한다", col=BLUE)
    return im

def p_asleep():
    im = room(0.6, dark=True); d = ImageDraw.Draw(im)
    sofa(d, 60, 160, 580, 330)
    recline(d, 120, 225, 1.7, label="잠든 베인")
    glass(d, 470, 300)
    d.line([(450, 318), (500, 330)], fill=RED, width=2)
    d.text((95, 120), "z z", font=font(36), fill=INK)
    tag(d, (14, 14), "밤 · 취해 잠든 베인 · 시중은 계속", col=INK)
    return im

def p_proxy_tap():
    im = blank(); d = ImageDraw.Draw(im)
    d.rounded_rectangle([60, 70, 340, 320], 16, outline=INK, width=5)
    d.rounded_rectangle([78, 88, 322, 302], 10, outline=BLUE, width=3, fill=(236, 233, 224))
    d.text((110, 170), "VERSION UPDATE", font=font(24), fill=BLUE)
    d.line([(560, 60), (330, 200)], fill=RED, width=14)
    for k in range(3):
        d.line([(420 + k * 30, 120 + k * 16), (430 + k * 30, 175 + k * 16)], fill=BLUE, width=6)
    d.rounded_rectangle([400, 95, 520, 140], 12, outline=BLUE, width=4)
    tag(d, (380, 250), "축 늘어진 베인의 손가락", sz=18)
    tag(d, (400, 40), "비서의 손이 대신 든다", col=BLUE, sz=18)
    tag(d, (14, 14), "다음 업데이트 · 대신 누르는 손")
    return im

def bowed_row(d, odd=None, state="off"):
    d.line([(0, 300), (640, 300)], fill=INK, width=3)
    for i, x in enumerate(range(60, 640, 90)):
        if i == odd and state == "up":
            figure(d, x, 300, 150, col=RED)
            arrow(d, (x, 120), (x, 30), col=RED)
            continue
        figure(d, x, 300, 150, col=RED if i == odd else INK)
        lit = not (i == odd and state == "off")
        d.rectangle([x - 6, 160, x + 6, 170], fill=BLUE if lit else None, outline=BLUE, width=2)
        d.line([(x, 180), (x + 14, 194)], fill=BLUE, width=3)

def p_flicker():
    im = blank(); d = ImageDraw.Draw(im); bowed_row(d, 3, "off")
    for k in range(4):
        a = k * math.pi / 2 + .4
        d.line([(330 + 20 * math.cos(a), 165 + 20 * math.sin(a)), (330 + 34 * math.cos(a), 165 + 34 * math.sin(a))], fill=RED, width=2)
    tag(d, (14, 14), "한 명의 칩만 깜빡 · 꺼진다")
    return im

def p_lookup():
    im = blank(); d = ImageDraw.Draw(im); bowed_row(d, 3, "up")
    tag(d, (360, 30), "천장 너머 · 꼭대기 층", sz=18)
    tag(d, (14, 14), "그만 고개를 든다")
    return im

def p_relight():
    im = blank(); d = ImageDraw.Draw(im); bowed_row(d, None)
    tag(d, (14, 14), "칩이 다시 켜지고 · 고개를 숙인다 → 암전", col=BLUE)
    return im

def p_elev_close():
    im = cover(sketch(crop_frac(load(S + "elev.jpg"), (0.0, 0.0, 0.72, 1.0))))
    d = ImageDraw.Draw(im)
    arrow(d, (120, 180), (290, 180)); arrow(d, (520, 180), (350, 180))
    tag(d, (14, 14), "돌아온 엘리베이터 · 문이 닫힌다")
    return im

def p_reflect(with_viv=True, blue=False, label="닫힌 문 · 뿌연 반사"):
    door = cover(crop_frac(load(S + "elev.jpg"), (0.0, 0.0, 0.72, 1.0)))
    items = [(crop_frac(load(S + "argos_sheet.png"), (.03, .02, .20, .98)), 175 if with_viv else 245, .55)]
    if with_viv:
        items.append((crop_frac(load(S + "viv_android.png"), (.02, .02, .17, .98)), 360, .75))
    for im_, x, op in items:
        f = im_.resize((int(im_.width * 330 / im_.height), 330))
        g = np.asarray(f.convert("L")).astype(np.float32)
        m = np.clip((248 - g) * 4, 0, 255) * op
        mask = Image.fromarray(m.astype(np.uint8)).filter(ImageFilter.GaussianBlur(5))
        door.paste(f.filter(ImageFilter.GaussianBlur(4)), (x, 25), mask)
    im = sketch(door.filter(ImageFilter.GaussianBlur(1)))
    d = ImageDraw.Draw(im)
    d.line([(320, 0), (320, 360)], fill=INK, width=3)
    if blue:
        x = 245 + 52
        d.ellipse([x - 40, 72, x + 40, 118], outline=BLUE, width=4)
        tag(d, (x + 50, 82), "바이저 · 파란빛", col=BLUE, sz=18)
    tag(d, (14, 14), label)
    return im

def p_viv_stays():
    im = room(0.6); d = ImageDraw.Draw(im)
    sofa(d, 160, 190, 480, 280)
    recline(d, 190, 215, 0.9, label="베인")
    for x in (130, 520, 560):
        figure(d, x, 330, 170, col=BLUE)
    figure(d, 420, 345, 200, col=RED, label="비비안 안드로이드")
    glass(d, 340, 205)
    arrow(d, (395, 190), (352, 190), col=RED, w=3)
    tag(d, (14, 14), "베인의 방 · 그녀는 남아 잔을 채운다")
    return im

def p_argos_visor():
    im = contain(sketch(crop_frac(load(S + "argos_sheet.png"), (.62, .02, .79, .33))))
    d = ImageDraw.Draw(im)
    ov = Image.new("RGB", im.size, (60, 120, 220))
    m = Image.new("L", im.size, 0); ImageDraw.Draw(m).ellipse([250, 120, 390, 215], fill=130)
    im.paste(ov, (0, 0), m.filter(ImageFilter.GaussianBlur(12)))
    d = ImageDraw.Draw(im)
    tag(d, (14, 14), "UPDATE COMPLETE 순간 · 불꽃 바이저가 파랗게", col=BLUE)
    return im

def p_argos_bow():
    im = room(0.55); d = ImageDraw.Draw(im)
    sofa(d, 360, 190, 520, 240)
    recline(d, 378, 204, 0.55, label="베인")
    x, y, h = 180, 350, 260
    d.ellipse([x + 30, y - h + 30, x + 80, y - h + 80], outline=INK, width=3, fill=(60, 56, 50))
    d.ellipse([x + 15, y - h + 60, x + 95, y - h + 75], fill=(40, 36, 32))
    d.polygon([(x - 40, y - h + 90), (x + 40, y - h + 80), (x + 50, y - 90), (x - 30, y - 90)], fill=(55, 50, 46))
    d.line([(x - 20, y - 90), (x - 25, y)], fill=INK, width=6); d.line([(x + 30, y - 90), (x + 35, y)], fill=INK, width=6)
    arrow(d, (x + 100, y - h + 30), (x + 70, y - h + 75), col=BLUE, w=3)
    tag(d, (14, 14), "말하려던 아르고스가 · 고개를 숙인다", col=BLUE)
    return im

# ================= shot list v3 =================
SHOTS = [
    ("B1", "1", "4초", lambda: p_reflect(), "닫힌 엘리베이터 문. 그 앞에 선 아르고스와 비비안 안드로이드가 문에 뿌옇게 비친다."),
    ("B1", "2", "3초", p_elev_open, "문이 가운데서 갈라지며 열리고, 빛이 쏟아진다."),
    ("B2", "3", "5초", p_door_split, "거대한 문. 가운데 X가 둘로 갈라지며 천천히 열린다."),
    ("B2", "4", "6초", p_room_reveal, "폐허 속 아지트. 방 한가운데 소파 위의 베인과 그를 둘러싼 비비안들."),
    ("B3", "5", "3초", p_vane_sofa, "소파에 늘어지게 누운 베인. 한 손엔 와인잔."),
    ("B3", "6", "2초", p_wine_pour, "베인이 잔을 들이켜자, 비비안이 곧바로 잔을 채운다."),

    ("B4", "7", "2초", p_top_serve, "[위에서] 소파 위 베인. 사방에서 비비안들이 동시에 시중을 든다."),
    ("B4", "8", "1.5초", p_massage_side, "[옆에서] 눈을 감은 베인의 어깨를 관절 손가락이 누른다."),
    ("B4", "9", "1.5초", p_fork_low, "[아래에서] 포크에 꽂힌 고기가 베인의 입으로 들어간다."),
    ("B4", "10", "1.5초", p_cigar_ots, "[어깨 너머] 비비안이 불붙은 시가를 베인에게 건넨다."),
    ("B4", "11", "1.5초", lambda: annotate(viv("vivandroid_E_vault.png", 1, 0), "손 클로즈업 · 베인의 손 + 비비안의 손"), "[가까이] 베인의 X 문신 손가락에 반지가 하나 더 끼워진다."),
    ("B5", "12", "3초", p_argos_ots, "모든 걸 지켜보던 아르고스. 무언가 말하려는 듯 한 걸음 나선다."),

    ("B5", "13", "2초", p_flick, "베인은 쳐다보지도 않고 손가락만 까딱인다."),
    ("B5", "14", "3초", p_kneel_tablet, "비서 비비안이 소파 옆에 무릎을 꿇고 태블릿을 내민다."),
    ("B5", "15", "2초", lambda: p_tablet_text("VERSION UPDATE", "화면: VERSION UPDATE"), "화면에는 'VERSION UPDATE'. 베인이 와인 묻은 X 마디로 툭 누른다."),
    ("B5", "16", "2초", lambda: p_tablet_text("UPDATE COMPLETE", "화면: UPDATE COMPLETE", done=True), "'UPDATE COMPLETE'. 단 2초."),
    ("B6", "17", "4초", p_riot, "같은 시각, 큐브 박스가 쌓인 노동 현장. 사람들이 폭동을 일으키고 있다."),
    ("B6", "18", "3초", p_riot_close, "주먹을 치켜든 남자의 뒷목. 꺼져 있는 칩."),

    ("B6", "19", "2초", p_chips_all, "모든 목 뒤 칩이 동시에 파랗게 켜진다."),
    ("B6", "20", "3초", p_docile, "그 순간 모두가 멈춘다. 같은 각도로 고개를 숙이고, 조용해진다."),
    ("B7", "21", "3초", p_repeat, "다시 노동. 같은 동작, 같은 박자가 끝없이 반복된다."),
    ("B7", "22", "3초", p_cube_learn, "큐브 안에서는 한 명씩 화면을 보며 학습된다.  → 엔딩 A~E 중 하나로 이어진다."),
]
STORIES = [
    ("01  도착 · 공개 (B1–B3)",
     "닫힌 엘리베이터 문에 아르고스와 비비안 안드로이드가 뿌옇게 비친다. 문이 열리고, 거대한 문의 X가 갈라지면 "
     "폐허 속 아지트 한가운데 AI의 창조자 베인이 소파에 파묻혀 있다. 잔이 비기도 전에 다시 채워진다."),
    ("02  향락 몽타주 (B4–B5)",
     "위에서, 옆에서, 아래에서, 어깨 너머로. 마사지와 고기, 시가와 반지가 1.5초씩 스친다. 모든 컷에 베인과 비비안이 함께 있다. "
     "닉스를 잃고 '더 위대한 지성'을 찾아온 아르고스는 무언가 말하려 하지만, 베인은 그를 쳐다보지도 않는다."),
    ("03  승인 · 폭동 (B5–B6)",
     "베인은 손가락만 까딱인다. 비서 비비안이 무릎을 꿇고 내민 화면에는 VERSION UPDATE. 와인 묻은 X 마디로 툭, 2초 만에 UPDATE COMPLETE. "
     "같은 시각, 큐브 박스가 쌓인 노동 현장에서는 칩이 꺼진 사람들이 폭동을 일으키고 있다."),
    ("04  진압 · 반복 (B6–B7)",
     "모든 목 뒤 칩이 동시에 파랗게 켜지고, 폭동은 한순간에 정적이 된다. 다시 노동, 다시 학습. "
     "여기서 엔딩 파일 A~E 중 하나로 이어진다."),
]
GROUPS = [SHOTS[0:6], SHOTS[6:12], SHOTS[12:18], SHOTS[18:22]]

ENDINGS = [
    ("A", "학습의 끝 · 매치컷", [
        ("E-A", "1", "3초", p_cube_mimic, "큐브 안의 남자가 화면 속 '와인 따르는 손'을 그대로 따라 한다."),
        ("E-A", "2", "3초", lambda: annotate(viv("vivandroid_B_wine_fruit_v2.png", 0, 2), "매치컷 · 같은 손 각도"), "같은 손 각도 그대로, 비비안이 베인의 잔에 와인을 따른다."),
        ("E-A", "3", "2초", lambda: p_black("X"), "암전. X."),
     ], "사람들이 큐브에서 배우는 동작은 곧 비비안의 동작이 된다. 일자리를 빼앗을 기계를 사람이 스스로 가르치고 있었다. 큐브 학습 장면이 그대로 결말이 된다."),
    ("B", "대신 누르는 손", [
        ("E-B", "1", "3초", p_asleep, "밤. 취해 잠든 베인. 비비안들의 시중은 멈추지 않는다."),
        ("E-B", "2", "3초", p_proxy_tap, "다시 VERSION UPDATE. 비서 비비안이 잠든 베인의 손가락을 들어 화면에 댄다."),
        ("E-B", "3", "2초", lambda: p_tablet_text("UPDATE COMPLETE", "베인은 계속 잔다", done=True), "UPDATE COMPLETE. 베인은 깨지 않는다."),
     ], "앞에서 손가락만 까딱이던 베인의 '승인'은 이제 그마저 필요 없다. 마지막 남은 사람의 일까지 기계가 대신한다. 손가락 까딱이 복선이 된다."),
    ("C", "깜빡인 칩", [
        ("E-C", "1", "2초", p_flicker, "고개 숙인 노동자들 사이, 한 명의 칩만 깜빡 꺼진다."),
        ("E-C", "2", "3초", p_lookup, "그 한 명이 천장을, 꼭대기 층을 올려다본다."),
        ("E-C", "3", "2초", p_relight, "칩이 다시 켜지고, 그는 고개를 숙인다. 암전."),
     ], "통제는 완벽하지 않다. 0.5초의 틈. 조용한 반복 속에 다음 폭동의 씨앗만 남기고 끝난다. 가장 절제된 엔딩."),
    ("D", "남겨진 비비안", [
        ("E-D", "1", "3초", p_elev_close, "아르고스가 엘리베이터로 돌아온다. 문이 닫힌다."),
        ("E-D", "2", "3초", lambda: p_reflect(with_viv=False, label="오프닝과 같은 구도 · 반사엔 혼자"), "오프닝과 같은 구도. 그러나 뿌연 반사 속엔 아르고스 혼자다."),
        ("E-D", "3", "3초", p_viv_stays, "베인의 방. 비비안 안드로이드가 시중 대열에 서서 잔을 채우고 있다."),
     ], "함께 온 동료마저 향락의 부품으로 흡수된다. 오프닝의 엘리베이터 반사가 그대로 수미상관이 된다."),
    ("E", "아르고스의 업데이트", [
        ("E-E", "1", "2초", p_argos_visor, "UPDATE COMPLETE 순간, 아르고스의 불꽃 바이저가 잠시 파랗게 물든다."),
        ("E-E", "2", "3초", p_argos_bow, "말하려던 아르고스가 입을 닫고, 베인에게 고개를 숙인다."),
        ("E-E", "3", "3초", lambda: p_reflect(with_viv=False, blue=True, label="돌아가는 엘리베이터 · 파란 바이저"), "돌아가는 엘리베이터. 반사 속 아르고스의 바이저는 파랗다."),
     ], "'더 위대한 지성'을 찾아왔던 AI 역시 업데이트 대상이었다. 노동자와 아르고스가 같은 파란빛으로 묶인다."),
]
def wrap(d, text, f, width):
    lines, cur = [], ""
    for ch in text:
        if d.textlength(cur + ch, font=f) > width:
            lines.append(cur); cur = ch
        else:
            cur += ch
    if cur: lines.append(cur)
    return lines


def make_sheet(title, shots, story, path, cols=2):
    rows = math.ceil(len(shots) / cols)
    W = PAD + cols * (PW + PAD)
    header = 84
    meas = ImageDraw.Draw(Image.new("RGB", (10, 10)))
    sf = font(26)
    story_lines = wrap(meas, story[1], sf, W - 2 * PAD - 28)
    story_h = 70 + len(story_lines) * 40 + PAD
    H = header + rows * (PH + CAP + PAD) + story_h
    sheet = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(sheet)
    d.text((PAD, 22), title, font=font(34), fill=INK)
    d.line([(PAD, header - 10), (W - PAD, header - 10)], fill=INK, width=2)
    for i, (blk, no, dur, fn, cap) in enumerate(shots):
        r, c = divmod(i, cols)
        x = PAD + c * (PW + PAD); y = header + r * (PH + CAP + PAD)
        sheet.paste(fn(), (x, y))
        d.rectangle([x, y, x + PW, y + PH], outline=INK, width=3)
        lab = f"#{no}  {blk}  ·  {dur}"
        lf = font(22); tw = d.textlength(lab, font=lf)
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
    sheet.save(path)
    print(path)

import glob
for f in glob.glob(OUT + "conti_007_v*.png") + glob.glob(END_OUT + "*.png"):
    os.remove(f)
for i, g in enumerate(GROUPS):
    make_sheet(f"OBSERVED 007  ·  콘티 v3  본편 {i+1}/{len(GROUPS)}", g, STORIES[i], OUT + f"conti_007_v3_{i+1}of{len(GROUPS)}.png")
for key, name, shots, story in ENDINGS:
    make_sheet(f"OBSERVED 007  ·  콘티 v3  엔딩 {key}  ·  {name}", shots, (f"엔딩 {key}  ·  {name}", story), END_OUT + f"ending_{key}.png", cols=3)
