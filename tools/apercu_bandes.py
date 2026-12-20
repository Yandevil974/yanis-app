#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Apercu BANDES PORTRAIT — options B (Console) et D (Cockpit complet).
Utilise la VRAIE photo (jamais modifiee) posee dans un cadre Fold 5 portrait
1812x2176 ; les bandes haut/bas sont dessinees autour, comme le sera le code
Compose. Genere :
  tools/apercu_B_portrait.png
  tools/apercu_D_portrait.png
  tools/apercu_B_D_comparatif.png
"""
from PIL import Image, ImageDraw, ImageFont
import math

PHOTO = "app/src/main/res/drawable-nodpi/shield_bg.jpg"
W, H = 1812, 2176                 # Fold 5 interieur, portrait
PHW = W                           # photo ajustee en largeur
PHH = round(W * 576 / 1024)       # = 1019
Y0 = (H - PHH) // 2               # bord haut photo  = 578
Y1 = Y0 + PHH                     # bord bas photo   = 1597

CYAN = (53, 200, 240)
INK = (233, 237, 240)
DIM = (141, 148, 154)
GRAY = (97, 102, 108)
PANEL = (23, 25, 29)
RED = (224, 26, 51)

FD = "/usr/share/fonts/truetype/dejavu/"
def F(size, bold=False):
    return ImageFont.truetype(FD + ("DejaVuSansMono-Bold.ttf" if bold else "DejaVuSansMono.ttf"), size)

def base_canvas():
    """Fond commun : noir bleute + grille + scanlines + lueur d'arete + equerres."""
    img = Image.new("RGB", (W, H), (7, 9, 12))
    ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dr = ImageDraw.Draw(ov)

    # ---- grille d'ambiance (bandes uniquement, la photo reste intacte) ----
    step = 45
    for x in range(0, W + 1, step):
        major = (x // step) % 4 == 0
        dr.line([(x, 0), (x, Y0)], fill=(26, 34, 41, 255) if not major else (17, 43, 55, 255), width=2 if major else 1)
        dr.line([(x, Y1), (x, H)], fill=(26, 34, 41, 255) if not major else (17, 43, 55, 255), width=2 if major else 1)
    for y in list(range(0, Y0, step)) + list(range(Y1, H + 1, step)):
        major = (y // step) % 4 == 0
        dr.line([(0, y), (W, y)], fill=(26, 34, 41, 255) if not major else (17, 43, 55, 255), width=2 if major else 1)

    # ---- fines lignes de scan (bandes uniquement) ----
    for y in range(0, H, 5):
        if y < Y0 or y > Y1:
            dr.line([(0, y), (W, y)], fill=(53, 200, 240, 7), width=1)

    # ---- balayage doux (bande haut + bande bas) ----
    for i, (cy, hh) in enumerate([(Y0 // 2, 130), (Y1 + (H - Y1) // 2, 130)]):
        for k in range(-hh, hh + 1, 4):
            a = int(26 * (1 - abs(k) / hh))
            yy = cy + k
            if 0 <= yy < H and (yy < Y0 or yy > Y1):
                dr.line([(0, yy), (W, yy)], fill=(53, 200, 240, a), width=4)

    # ---- reglette de donnees tout en haut et tout en bas ----
    for (ya, yb, dirn) in [(26, 44, 1), (H - 44, H - 26, -1)]:
        dr.line([(0, (ya + yb) // 2), (W, (ya + yb) // 2)], fill=(97, 102, 108, 60), width=1)
        for x in range(0, W, 40):
            long_t = (x % 200 == 0)
            y2 = (ya + yb) // 2 + dirn * (16 if long_t else 8)
            dr.line([(x, (ya + yb) // 2), (x, y2)], fill=(*CYAN, 120) if long_t else (97, 102, 108, 60), width=1)

    img = Image.alpha_composite(img.convert("RGBA"), ov)

    # ---- lueur d'arete le long de la photo (dalle holographique) ----
    ov2 = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dr2 = ImageDraw.Draw(ov2)
    for k in range(26):
        a = int(46 * (1 - k / 26))
        dr2.line([(0, Y0 - 4 - k), (W, Y0 - 4 - k)], fill=(53, 200, 240, a), width=1)
        dr2.line([(0, Y1 + 4 + k), (W, Y1 + 4 + k)], fill=(53, 200, 240, a), width=1)
    dr2.line([(0, Y0 - 3), (W, Y0 - 3)], fill=(53, 200, 240, 120), width=2)
    dr2.line([(0, Y1 + 3), (W, Y1 + 3)], fill=(53, 200, 240, 120), width=2)

    # ---- equerres HUD aux 4 coins de la photo ----
    off, arm, wd = 16, 52, 5
    for (cx, cy, sx, sy) in [(Y0, 0, 1, 1), (Y0, W, -1, 1), (Y1, 0, 1, -1), (Y1, W, -1, -1)]:
        px, py = 0 if sx == 1 else W, cy + sy * off * (1 if sy == 1 else -1)
        hx = 0 if sx == 1 else W
        # horizontale
        dr2.line([(hx + sx * off, cy), (hx + sx * (off + arm), cy)], fill=(*CYAN, 210), width=wd)
        # verticale
        dr2.line([(hx + sx * off, cy), (hx + sx * off, cy - sy * arm)], fill=(*CYAN, 210), width=wd)

    img = Image.alpha_composite(img, ov2)

    # ---- LA PHOTO, INTACTE ----
    ph = Image.open(PHOTO).convert("RGBA").resize((PHW, PHH), Image.LANCZOS)
    img.paste(ph, (0, Y0))
    return img

def chip(dr, x, y, text, font, fg=INK, border=CYAN, alpha=170, dot_red=False, pad=(26, 14)):
    w = dr.textlength(text, font=font)
    h = font.size + 2 * pad[1]
    dr.rounded_rectangle([x, y, x + w + 2 * pad[0] + (26 if dot_red else 0), y + h],
                         radius=6, fill=(*PANEL, 235), outline=(*border, alpha), width=3)
    tx = x + pad[0]
    if dot_red:
        cy = y + h // 2
        dr.ellipse([tx, cy - 8, tx + 16, cy + 8], fill=(*RED, 255))
        tx += 26
    dr.text((tx, y + pad[1] - 2), text, font=font, fill=(*fg, 255))
    return w + 2 * pad[0] + (26 if dot_red else 0)

def draw_B(img):
    """B — Console : barre d'etat en haut, quai tactile en bas."""
    draw_B_top(img)
    draw_B_dock(img, (Y1 + (H - Y1) // 2) - 52)
    return img

def draw_B_top(img):
    """Bande HAUTE : barre d'etat EDITH (heure, date, capteurs)."""
    dr = ImageDraw.Draw(img)
    dr.text((70, 96), "EDITH - EN LIGNE", font=F(40, True), fill=(*CYAN, 185))
    dr.text((70, 168), "11:06", font=F(150, True), fill=(*INK, 255))
    dr.text((78, 356), "DIMANCHE 13 SEPTEMBRE", font=F(42, False), fill=(*DIM, 255))
    dr.line([(70, 340), (560, 340)], fill=(*GRAY, 120), width=2)

    fx = F(42, True)
    right = W - 70
    w3 = dr.textlength("28C - LE TAMPON", font=fx) + 52
    w2 = dr.textlength("WI-FI " + "|" * 4, font=fx) + 52
    w1 = dr.textlength("BAT 84%", font=fx) + 52
    x = right - w3
    chip(dr, x, 250, "28C - LE TAMPON", fx, fg=INK); x -= (w2 + 26)
    chip(dr, x, 250, "WI-FI ||||", fx, fg=INK); x -= (w1 + 26)
    chip(dr, x, 250, "BAT 84%", fx, fg=CYAN, border=CYAN)

    # petit motif de liaison
    for i in range(28):
        xx = 70 + i * 18
        dr.line([(xx, 470), (xx + 9, 458)], fill=(53, 200, 240, 60), width=2)

def draw_B_dock(img, y):
    """Quai tactile : APPLIS / COMMS / MUSIQUE / VERROUILLER."""
    dr = ImageDraw.Draw(img)
    label = F(44, True)
    items = [("APPLIS", False, False), ("COMMS (2)", False, True),
             ("MUSIQUE - EN COURS", True, False), ("VERROUILLER", False, False)]
    pads, heights, gaps = 30, 104, 34
    widths = []
    for (t, play, dot) in items:
        wdt = dr.textlength(t, font=label) + 2 * pads + (30 if play else 0) + (26 if dot else 0)
        widths.append(wdt)
    total = sum(widths) + gaps * (len(items) - 1)
    x = (W - total) // 2
    for (t, play, dot), wdt in zip(items, widths):
        chip(dr, x, y, t, label, fg=CYAN if (play or dot or t == "APPLIS") else INK,
             dot_red=dot, pad=(pads, 16))
        if play:
            # triangle lecture dessine a la main (pas d'emoji)
            ty = y + heights // 2
            dr.polygon([(x + pads, ty - 15), (x + pads + 26, ty), (x + pads, ty + 15)],
                       outline=(*CYAN, 255), width=3)
        x += wdt + gaps
    # hint discret sous le quai
    hint = F(30, False)
    ht = "TOUCHER UNE COMMANDE"
    hw = dr.textlength(ht, font=hint)
    dr.text(((W - hw) / 2, y + heights + 30), ht, font=hint, fill=(*GRAY, 160))

def dashed_arc(dr, cx, cy, r, a0, a1, color, width, dash=10, gap=8):
    a = a0
    while a < a1:
        dr.arc([cx - r, cy - r, cx + r, cy + r], a, min(a + dash, a1), fill=color, width=width)
        a += dash + gap

def draw_D(img):
    """D — Cockpit : B + arcs gradues (coins) + colonnes de donnees (bande basse)."""
    draw_B_top(img)
    dr = ImageDraw.Draw(img)

    # ---------- arcs gradues dans les 4 coins des bandes ----------
    corners = [(0, 0, 0, 90), (W, 0, 90, 180), (W, H, 180, 270), (0, H, 270, 360)]
    for (cx, cy, a0, a1) in corners:
        for r, col, wdt in [(196, (*CYAN, 110), 3), (238, (97, 102, 108, 90), 2)]:
            dashed_arc(dr, cx, cy, r, a0 + 8, a1 - 8, col, wdt, dash=14, gap=10)
        # graduations radiales
        for k in range(0, 82, 4):
            ang = math.radians(a0 + 8 + k * (74 / 82) * (a1 - a0 - 16) / 74)
            r0, r1 = 152, (170 if k % 4 == 0 else 162)
            dr.line([(cx + r0 * math.cos(ang), cy + r0 * math.sin(ang)),
                     (cx + r1 * math.cos(ang), cy + r1 * math.sin(ang))],
                    fill=(*CYAN, 90) if k % 4 == 0 else (97, 102, 108, 70), width=2)

    # ---------- colonne gauche : jours de la semaine ----------
    days = ["LUN", "MAR", "MER", "JEU", "VEN", "SAM", "DIM"]
    fy = F(30, True)
    x0, y0 = 210, Y1 + 80
    dr.text((x0, y0 - 46), "SEMAINE", font=F(26, False), fill=(*GRAY, 170))
    for i, dd in enumerate(days):
        yy = y0 + i * 44
        today = (dd == "DIM")
        dr.line([(x0, yy + 18), (x0 + 36, yy + 18)], fill=(*CYAN, 200) if today else (*GRAY, 110),
                width=3 if today else 2)
        dr.text((x0 + 54, yy - 2), dd, font=fy, fill=(*CYAN, 235) if today else (*DIM, 150))
        if today:
            dr.ellipse([x0 + 130, yy + 6, x0 + 144, yy + 20], outline=(*CYAN, 220), width=2)

    # ---------- colonne droite : mini-jaugees ----------
    vals = [("CPU", 0.46), ("MEM", 0.38), ("STO", 0.61), ("NET", 0.80)]
    fx = F(28, True)
    xr, yr = W - 210, Y1 + 80
    dr.text((xr - 150, yr - 46), "FLUX SYSTEME", font=F(26, False), fill=(*GRAY, 170))
    for i, (lbl, v) in enumerate(vals):
        yy = yr + i * 44
        dr.text((xr - 150, yy - 2), lbl, font=fx, fill=(*DIM, 190))
        bx = xr - 56
        dr.line([(bx, yy + 16), (bx + 60, yy + 16)], fill=(97, 102, 108, 110), width=8)
        dr.line([(bx, yy + 16), (bx + 60 * v, yy + 16)], fill=(*CYAN, 210), width=8)
        dr.text((bx + 68, yy - 4), f"{int(v*100)}", font=F(26, True), fill=(*INK, 200))

    # lignes de fuite verticales sur les cotes
    for xx in [120, W - 120]:
        for yy in range(Y1 + 70, H - 60, 90):
            dr.line([(xx, yy), (xx, yy + 44)], fill=(97, 102, 108, 70), width=2)
            dr.line([(xx - 6, yy), (xx + 6, yy)], fill=(*CYAN, 80), width=2)

    # ---------- quai tactile enfin, pres du bord bas ----------
    draw_B_dock(img, H - 200)
    return img


def label_phone(img, txt, sub):
    lab = Image.new("RGB", (W, 120), (5, 6, 8))
    d = ImageDraw.Draw(lab)
    t = F(56, True)
    tw = d.textlength(txt, font=t)
    d.text(((W - tw) / 2, 18), txt, font=t, fill=(*CYAN, 255))
    s = F(30, False)
    sw = d.textlength(sub, font=s)
    d.text(((W - sw) / 2, 84), sub, font=s, fill=(*DIM, 255))
    out = Image.new("RGB", (W, 120 + img.height), (5, 6, 8))
    out.paste(lab, (0, 0))
    out.paste(img.convert("RGB"), (0, 120))
    return out

b = draw_B(base_canvas())
d = draw_D(base_canvas())

b.save("tools/apercu_B_portrait.png")
d.save("tools/apercu_D_portrait.png")

# comparatif cote a cote
gap = 90
cw = W * 2 + gap * 3
ch = 120 + H + 60
comp = Image.new("RGB", (cw, ch), (5, 6, 8))
comp.paste(label_phone(b.convert("RGB"), "B - CONSOLE DE COMMANDES", "barre d'etat + quai tactile, ambiance grille"),
           (gap, 30))
comp.paste(label_phone(d.convert("RGB"), "D - COCKPIT COMPLET", "B + arcs gradues + colonnes de donnees"),
           (gap * 2 + W, 30))
comp = comp.resize((cw // 2, ch // 2), Image.LANCZOS)
comp.save("tools/apercu_B_D_comparatif.png")
print("OK", comp.size)
