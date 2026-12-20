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

# ---------- shot list ----------
SHOTS = [
    ("B1", "1", "2초", p_floor_display, "층수 표시가 올라가다 맨 위에서 숫자 대신 X로 바뀐다."),
    ("B1", "2", "3초", p_elevator_inside, "엘리베이터 안. 아르고스와 비비안 안드로이드가 닫힌 문 앞에 나란히 서 있다."),
    ("B1", "3", "4초", p_reception, "문이 열린다. 정면 리셉션에서 낭독자(H) 비비안이 고개를 숙인다."),
    ("B1", "4", "3초", lambda: annotate(viv("vivandroid_H_herald.png", 1, 2, focus=(0.5, 0.2)), "손으로 복도를 가리킨다"), "H가 손으로 복도를 가리키며 앞장선다."),
    ("B2", "5", "4초", p_corridor_walk, "H를 따라 긴 복도를 걷는 두 사람. 양옆 문틈으로 빛이 샌다."),
    ("B2", "6", "2초", lambda: annotate(viv("vivandroid_F_gourmet.png", 0, 2), "문틈 · 미식(F)"), "문틈 너머, 미식 비비안이 은빛 뚜껑을 열어 요리를 꺼낸다."),

    ("B2", "7", "2초", lambda: annotate(viv("vivandroid_B_wine_fruit_v2.png", 0, 2), "문틈 · 과일과 술(B)"), "또 다른 문틈, 와인을 따르는 비비안."),
    ("B2", "8", "2초", lambda: annotate(viv("vivandroid_G_musician.png", 0, 2), "손만 · 소리 없음"), "하프를 켜는 손가락. 음악은 들리지 않는다."),
    ("B2", "9", "3초", lambda: annotate(viv("vivandroid_J_unfinished.png", 1, 1, focus=(0.5, 0.4)), "끝없는 대기열(J)"), "복도 끝 옆방, 미완성 복제들이 끝없이 줄 서 있다."),
    ("B3", "10", "6초", p_door_split, "거대한 문 앞. 가운데 X가 둘로 갈라지며 문이 열린다."),
    ("B4", "11", "8초", p_reveal, "베인의 방. 소파에 누운 베인과 곁의 비비안들, 그들을 바라보는 두 방문자."),
    ("B5", "12", "3초", lambda: annotate(viv("vivandroid_F_gourmet.png", 1, 0), "포크로 먹여 준다"), "미식 비비안이 포크로 베인에게 고기를 먹여 준다."),

    ("B5", "13", "3초", lambda: annotate(viv("vivandroid_C_companion_v2.png", 1, 0), "시가에 불을 붙여 건넨다"), "동반자 비비안이 시가에 불을 붙여 건넨다."),
    ("B5", "14", "3초", lambda: annotate(viv("vivandroid_A_massage_v2.png", 0, 2), "어깨 마사지"), "마사지 비비안의 관절 손가락이 베인의 어깨를 누른다."),
    ("B5", "15", "3초", lambda: annotate(viv("vivandroid_E_vault.png", 1, 0), "X 문신 손가락에 반지"), "금고지기 비비안이 X 문신 손가락에 루비 반지를 하나 더 끼운다."),
    ("B5", "16", "3초", lambda: annotate(contain(sketch(crop_frac(load(S + "argos_sheet.png"), (.62, .02, .79, .33)))), "아르고스 · 미동 없음", col=BLUE), "그 모든 걸 지켜보는 아르고스. 베인은 그를 쳐다보지도 않는다."),
    ("B6", "17", "4초", lambda: annotate(viv("vivandroid_H_herald.png", 0, 2, focus=(0.5, 0.3)), "무릎 꿇고 태블릿을 내민다"), "낭독자 비비안이 무릎을 꿇고 업데이트 태블릿을 내민다."),
    ("B6", "18", "3초", p_vane_touch, "베인은 포도를 씹으며, 와인 묻은 X 문신 마디를 태블릿에 툭 댄다."),

    ("B6", "19", "2초", p_tablet, "태블릿 화면이 파랗게 바뀐다. 승인 완료."),
    ("B7", "20", "3초", p_neck_chip, "지하. 노동자의 목 뒤 칩이 파랗게 켜진다."),
    ("B7", "21", "4초", p_workers, "멈춰 있던 노동자들이 차례로 고개를 들고 다시 일을 시작한다."),
    ("B7", "22", "3초", p_contrast, "베인의 과일과 노동자의 회색 배급이 교차된다."),

    ("B8-A", "23", "6초", p_endA, "[엔딩 A] 베인의 목 뒤에도 X 칩이 켜진다. 그는 모른 채 계속 먹는다."),
    ("B8-B", "24", "6초", lambda: annotate(viv("vivandroid_K_awakening.png", 1, 2, focus=(0.5, 0.3)), "붉은 눈 · 일제히 돌아봄"), "[엔딩 B] 돌아서던 아르고스가 멈추고, 비비안들의 눈이 하나씩 붉어진다."),
    ("B8-C", "25", "6초", lambda: annotate(viv("vivandroid_C_companion_v2.png", 0, 1), "0.5초 정지 → 다시 미소"), "[엔딩 C] 업데이트 순간, 동반자들이 0.5초 멈췄다가 다시 웃는다."),
]

STORIES = [
    ("01  도착 · 복도 (B1–B2)",
     "닉스를 모두 잃은 아르고스는 비비안 안드로이드와 함께 꼭대기 층으로 올라간다. 층수 표시는 숫자 대신 X에서 멈춘다. "
     "문이 열리자 낭독자 비비안이 그들을 맞아 복도로 안내하고, 열린 문틈마다 주인을 위해 일하는 비비안들이 스쳐 지나간다."),
    ("02  복도 끝 · 문 · 공개 (B2–B5)",
     "하프 소리 없는 연주, 끝없이 줄 선 미완성 복제들. 거대한 문의 X가 둘로 갈라지며 열리고, "
     "폐허가 스며든 방 한가운데 소파 위에 AI의 창조자 베인이 누워 있다. 비비안들은 그에게 음식을 먹이고 있다."),
    ("03  향락 · 승인 (B5–B6)",
     "시가, 마사지, 또 하나의 반지. 아르고스가 '더 위대한 지성'이라 믿고 찾아온 창조자는 그를 쳐다보지도 않는다. "
     "낭독자가 업데이트 태블릿을 내밀자, 베인은 포도를 씹으며 X 문신이 새겨진 손가락 마디를 툭 댄다."),
    ("04  결과 (B6–B7)",
     "승인 3초. 지하에서 멈춰 있던 노동자들의 목 뒤 칩이 차례로 켜지고, 그들은 다시 고개를 숙여 일하기 시작한다. "
     "베인의 과일 접시와 노동자의 회색 배급이 나란히 놓인다."),
    ("05  엔딩 선택 (B8)",
     "A: 베인도 칩을 달고 있었다. 가장 길들여진 소비자.   B: 기계가 창조자를 돌아본다. 다음 편의 복선.   "
     "C: 이 방의 즐거움조차 시스템이었다."),
]
GROUPS = [SHOTS[0:6], SHOTS[6:12], SHOTS[12:18], SHOTS[18:22], SHOTS[22:25]]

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
    d.text((PAD, 22), f"OBSERVED 007  ·  콘티 스케치  {idx}/{len(GROUPS)}", font=font(34), fill=INK)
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
    p = os.path.join(OUT, f"conti_007_{idx:02d}.png")
    sheet.save(p)
    return p

paths = [make_sheet(i + 1, g, STORIES[i]) for i, g in enumerate(GROUPS)]
print("\n".join(paths))
