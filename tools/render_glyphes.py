#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Rendu de contrôle VISUEL des glyphes EDITH (v14).
Reproduit à l'identique la géométrie du when(glyph) de
app/src/main/java/com/yanis/arc/ui/hud/EdithIcons.kt (mêmes coordonnées
normalisées 0..1, mêmes angles Compose, épaisseurs proportionnelles
strokeW = 0.060*s, strokeT = 0.042*s).
Sortie : apercu_glyphes.png  (planche contact à ouvrir pour contrôle).
Usage : .venv-preview/bin/python tools/render_glyphes.py
"""
import math
from PIL import Image, ImageDraw, ImageFont

CYAN = (0, 229, 255)
SS = 3                      # sur-échantillonnage (anti-aliasing)
CELL = 150                  # px finaux par case (hors label)
LAB_H = 26
COLS = 6
PAD = 0.125                 # padding du cadre (comme 5dp / 40dp)


class G:
    """Miroir Python du DrawScope Compose utilisé par EdithIcons.kt."""

    def __init__(self, dr, ox, oy, s):
        self.dr = dr
        self.ox = ox
        self.oy = oy
        self.s = s
        self.sw = s * 0.060
        self.st = s * 0.042
        self.col = CYAN   # v38 : couleur d'accent (marque) modifiable par glyphe

    def P(self, dx, dy):
        return (self.ox + self.s * dx, self.oy + self.s * dy)

    def _w(self, w):
        # w est déjà en pixels sur-échantillonnés (s est en unités SS)
        return max(1, int(round(w)))

    def line(self, a, b, w=None):
        w = w if w is not None else self.sw
        self.dr.line([self.P(*a), self.P(*b)], fill=self.col, width=self._w(w))

    def circle(self, c, r, fill=False, w=None):
        x, y = self.P(*c)
        r = self.s * r
        box = [x - r, y - r, x + r, y + r]
        if fill:
            self.dr.ellipse(box, fill=self.col)
        else:
            w = w if w is not None else self.sw
            self.dr.ellipse(box, outline=self.col, width=self._w(w))

    def oval(self, tl, sz, w=None):
        x0, y0 = self.P(*tl)
        x1, y1 = self.P(tl[0] + sz[0], tl[1] + sz[1])
        self.dr.ellipse([x0, y0, x1, y1], outline=self.col, width=self._w(w or self.sw))

    def arc(self, tl, sz, start, sweep, w=None):
        x0, y0 = self.P(*tl)
        x1, y1 = self.P(tl[0] + sz[0], tl[1] + sz[1])
        self.dr.arc([x0, y0, x1, y1], start, start + sweep, fill=self.col,
                    width=self._w(w or self.sw))

    def rect(self, tl, sz, fill=False, w=None):
        x0, y0 = self.P(*tl)
        x1, y1 = self.P(tl[0] + sz[0], tl[1] + sz[1])
        if fill:
            self.dr.rectangle([x0, y0, x1, y1], fill=self.col)
        else:
            self.dr.rectangle([x0, y0, x1, y1], outline=self.col, width=self._w(w or self.sw))

    def rrect(self, tl, sz, r, w=None):
        x0, y0 = self.P(*tl)
        x1, y1 = self.P(tl[0] + sz[0], tl[1] + sz[1])
        self.dr.rounded_rectangle([x0, y0, x1, y1], radius=self.s * r * SS,
                                  outline=self.col, width=self._w(w or self.sw))

    def path(self, pts, fill=False, w=None, close=True):
        pp = [self.P(*p) for p in pts]
        if close and pp[0] != pp[-1]:
            pp.append(pp[0])
        if fill:
            self.dr.polygon(pp, fill=self.col)
        else:
            self.dr.line(pp, fill=self.col, width=self._w(w or self.sw), joint="curve")

    def qpath(self, segs, w=None):
        """segs : liste ('M',p) ('L',p) ('Q',ctrl,p) -> trait continu."""
        pts = []
        for kind, *args in segs:
            if kind == "Q":
                (cx, cy), (ex, ey) = args
                x0, y0 = pts[-1]
                for i in range(1, 25):
                    t = i / 24.0
                    x = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * ex
                    y = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * ey
                    pts.append((x, y))
            else:
                pts.append(args[0])
        self.path(pts, fill=False, w=w)


def draw_glyph(g: G, name: str):
    sw, st = g.sw, g.st
    if name == "ASSISTANT":
        g.oval((0.37, 0.26), (0.26, 0.32))
        g.arc((0.22, 0.58), (0.56, 0.28), 180, 180)
    elif name == "PHONE":
        g.rrect((0.36, 0.22), (0.28, 0.56), 0.08)
        g.line((0.46, 0.70), (0.54, 0.70), w=st)
    elif name == "MESSAGE":
        g.rrect((0.17, 0.26), (0.66, 0.44), 0.10)
        g.path([(0.40, 0.70), (0.48, 0.82), (0.54, 0.70)])
        for dx in (0.32, 0.50, 0.68):
            g.circle((dx, 0.48), 0.045, fill=True)
    elif name == "CONTACTS":
        g.circle((0.5, 0.42), 0.14)
        g.arc((0.22, 0.56), (0.56, 0.28), 180, 180)
    elif name == "SETTINGS":
        g.circle((0.5, 0.5), 0.12)
        for i in range(8):
            a = math.radians(i * 45)
            g.rect((0.45 + 0.24 * math.cos(a) - 0.05, 0.5 + 0.24 * math.sin(a) - 0.05),
                   (0.10, 0.10))
    elif name == "BATTERY":
        g.rrect((0.20, 0.36), (0.54, 0.28), 0.02)
        g.rect((0.74, 0.43), (0.08, 0.14))
        g.rect((0.24, 0.40), (0.38, 0.20), fill=True)
    elif name == "WIFI":
        g.circle((0.5, 0.72), 0.050, fill=True)
        g.arc((0.26, 0.48), (0.48, 0.48), 210, 120)
        g.arc((0.14, 0.36), (0.72, 0.72), 210, 120)
    elif name == "LAMPE":
        g.rect((0.40, 0.60), (0.20, 0.14))
        g.path([(0.32, 0.60), (0.68, 0.60), (0.85, 0.20), (0.15, 0.20)])
    elif name == "BROWSER":
        g.circle((0.5, 0.5), 0.30)
        g.line((0.20, 0.5), (0.80, 0.5))
        g.line((0.5, 0.20), (0.5, 0.80))
    elif name == "MAIL":
        g.rect((0.18, 0.30), (0.64, 0.40))
        g.line((0.18, 0.30), (0.5, 0.5))
        g.line((0.5, 0.5), (0.82, 0.30))
    elif name == "WHATSAPP":
        g.rrect((0.20, 0.24), (0.60, 0.44), 0.16)
        g.path([(0.40, 0.68), (0.48, 0.80), (0.58, 0.68)])
        g.path([(0.38, 0.42), (0.48, 0.50), (0.58, 0.38)], close=False)
    elif name == "AI":
        for c in ((0.30, 0.38), (0.70, 0.38), (0.5, 0.68)):
            g.circle(c, 0.07)
        g.line((0.30, 0.38), (0.70, 0.38), w=st)
        g.line((0.30, 0.38), (0.5, 0.68), w=st)
        g.line((0.70, 0.38), (0.5, 0.68), w=st)
    elif name == "LOCK":
        g.rrect((0.28, 0.44), (0.44, 0.32), 0.03)
        g.arc((0.36, 0.22), (0.28, 0.28), 180, 180)
    elif name == "CAMERA":
        g.rect((0.18, 0.30), (0.64, 0.40))
        g.circle((0.5, 0.5), 0.18)
        g.circle((0.5, 0.5), 0.10, w=st)
        g.circle((0.5, 0.5), 0.06, fill=True)
    elif name == "GALLERY":
        g.rect((0.18, 0.30), (0.64, 0.40))
        g.circle((0.64, 0.42), 0.07, fill=True)
        g.path([(0.20, 0.68), (0.40, 0.46), (0.56, 0.60), (0.80, 0.44), (0.80, 0.68)])
    elif name == "CALC":
        g.rrect((0.24, 0.20), (0.52, 0.60), 0.03)
        g.rect((0.28, 0.24), (0.44, 0.12))
        for r in range(2):
            for c in range(3):
                g.rect((0.30 + c * 0.14, 0.52 + r * 0.14), (0.10, 0.10), w=st)
    elif name == "MAPS":
        g.qpath([("M", (0.5, 0.78)), ("L", (0.30, 0.48)),
                 ("Q", (0.30, 0.22), (0.5, 0.22)),
                 ("Q", (0.70, 0.22), (0.70, 0.48)), ("L", (0.5, 0.78))])
        g.circle((0.5, 0.40), 0.08, fill=True)
    elif name == "WAZE":
        g.circle((0.5, 0.5), 0.28)
        g.path([(0.40, 0.72), (0.5, 0.82), (0.60, 0.72)])
        g.path([(0.58, 0.50), (0.38, 0.44), (0.44, 0.50), (0.38, 0.56)], fill=True)
    elif name == "COMPAS":
        g.circle((0.5, 0.5), 0.30)
        g.path([(0.5, 0.25), (0.44, 0.5), (0.5, 0.75), (0.56, 0.5)], fill=True)
    elif name == "UBER":
        g.path([(0.20, 0.56), (0.32, 0.40), (0.64, 0.40), (0.80, 0.56),
                (0.80, 0.68), (0.20, 0.68)])
        g.circle((0.34, 0.68), 0.07)
        g.circle((0.68, 0.68), 0.07)
    elif name == "WEATHER":
        g.circle((0.5, 0.5), 0.16)
        for i in range(8):
            a = math.radians(i * 45)
            c1, s1 = math.cos(a), math.sin(a)
            g.line((0.5 + 0.22 * c1, 0.5 + 0.22 * s1), (0.5 + 0.32 * c1, 0.5 + 0.32 * s1))
    elif name == "TV":
        g.rrect((0.18, 0.28), (0.64, 0.44), 0.02)
        g.path([(0.42, 0.36), (0.58, 0.50), (0.42, 0.64)], fill=True)
    elif name == "SOUND":
        g.circle((0.5, 0.70), 0.050, fill=True)
        g.arc((0.12, 0.28), (0.76, 0.76), -60, 120)
        g.arc((0.24, 0.42), (0.52, 0.52), -60, 120, w=st)
    elif name == "WALLET":
        g.rrect((0.16, 0.30), (0.68, 0.40), 0.03)
        g.rect((0.16, 0.46), (0.68, 0.08), fill=True)
        g.rect((0.26, 0.56), (0.14, 0.10))
    elif name == "SPOTIFY":
        g.circle((0.5, 0.5), 0.28)
        g.arc((0.30, 0.36), (0.40, 0.28), 200, 140)
        g.arc((0.34, 0.39), (0.32, 0.22), 200, 140, w=st)
    elif name == "MUSIC":
        g.line((0.48, 0.24), (0.48, 0.66))
        g.line((0.48, 0.24), (0.70, 0.18))
        g.circle((0.42, 0.68), 0.10)
        g.circle((0.72, 0.60), 0.08)
    elif name == "NETFLIX":
        g.rect((0.20, 0.26), (0.60, 0.48))
        g.path([(0.40, 0.36), (0.66, 0.50), (0.40, 0.64)], fill=True)
    elif name == "SUNO":
        g.circle((0.5, 0.38), 0.10)
        g.line((0.5, 0.48), (0.5, 0.68))
        g.line((0.36, 0.56), (0.64, 0.56))
        g.line((0.30, 0.74), (0.70, 0.74))
    elif name == "APPS_GRID":
        for r in range(3):
            for c in range(3):
                g.rect((0.26 + c * 0.22, 0.26 + r * 0.22), (0.12, 0.12))
    elif name == "CLOCK":
        g.circle((0.5, 0.5), 0.30)
        g.line((0.5, 0.5), (0.5, 0.30))
        g.line((0.5, 0.5), (0.66, 0.56))
        g.line((0.5, 0.20), (0.5, 0.24), w=st)
        g.line((0.80, 0.5), (0.76, 0.5), w=st)
        g.line((0.5, 0.80), (0.5, 0.76), w=st)
        g.line((0.20, 0.5), (0.24, 0.5), w=st)
    elif name == "CALENDAR":
        g.rrect((0.20, 0.26), (0.60, 0.50), 0.02)
        g.line((0.20, 0.40), (0.80, 0.40))
        g.line((0.35, 0.20), (0.35, 0.30))
        g.line((0.65, 0.20), (0.65, 0.30))
        for r in range(2):
            for c in range(3):
                g.rect((0.30 + c * 0.15, 0.50 + r * 0.13), (0.09, 0.07), w=st)
    elif name == "NOTES":
        g.path([(0.26, 0.22), (0.62, 0.22), (0.74, 0.34), (0.74, 0.78), (0.26, 0.78)])
        g.line((0.62, 0.22), (0.62, 0.34), w=st)
        g.line((0.62, 0.34), (0.74, 0.34), w=st)
        for dy in (0.46, 0.56, 0.66):
            g.line((0.34, dy), (0.66, dy), w=st)
    elif name == "STORE":
        g.path([(0.26, 0.38), (0.74, 0.38), (0.68, 0.78), (0.32, 0.78)])
        g.arc((0.38, 0.20), (0.24, 0.30), 180, 180)
    elif name == "CLOUD":
        g.arc((0.30, 0.34), (0.40, 0.30), 180, 180)
        g.arc((0.18, 0.46), (0.26, 0.20), 180, 180)
        g.arc((0.56, 0.44), (0.26, 0.22), 180, 180)
        g.line((0.20, 0.66), (0.80, 0.66))
    elif name == "GAME":
        g.rrect((0.16, 0.36), (0.68, 0.30), 0.14)
        g.line((0.30, 0.44), (0.30, 0.58))
        g.line((0.23, 0.51), (0.37, 0.51))
        g.circle((0.63, 0.46), 0.045, fill=True)
        g.circle((0.71, 0.55), 0.045, fill=True)
    elif name == "SOCIAL":
        g.circle((0.38, 0.38), 0.11)
        g.arc((0.20, 0.52), (0.36, 0.24), 180, 180)
        g.circle((0.66, 0.34), 0.09)
        g.arc((0.52, 0.46), (0.30, 0.20), 180, 180)
    elif name == "BANK":
        g.path([(0.50, 0.20), (0.76, 0.38), (0.24, 0.38)])
        for dx in (0.34, 0.50, 0.66):
            g.line((dx, 0.44), (dx, 0.66))
        g.line((0.24, 0.72), (0.76, 0.72))
    elif name == "TOOL":
        g.line((0.28, 0.28), (0.60, 0.60))
        g.circle((0.68, 0.68), 0.10)
        g.line((0.72, 0.28), (0.44, 0.56))
        g.rect((0.30, 0.62), (0.12, 0.12))
    elif name == "SFR":
        g.path([(0.50, 0.22), (0.78, 0.50), (0.50, 0.78), (0.22, 0.50)])
        g.path([(0.50, 0.38), (0.62, 0.50), (0.50, 0.62), (0.38, 0.50)], fill=True)


    elif name == "FOLDER":
        g.path([(0.20, 0.34), (0.42, 0.34), (0.48, 0.42), (0.80, 0.42),
                (0.80, 0.72), (0.20, 0.72)])
        g.line((0.20, 0.50), (0.80, 0.50), w=st)
    elif name == "SEARCH":
        g.circle((0.42, 0.42), 0.22)
        g.line((0.58, 0.58), (0.78, 0.78))

    # ---- v38 : les 12 nouveaux glyphes (mêmes coordonnées normalisées que EdithIcons.kt) ----
    elif name == "MICROSOFT":
        sq, gp, c0 = 0.325, 0.0667, 0.142
        c1 = c0 + sq + gp
        g.col = (242, 80, 34);   g.rect((c0, c0), (sq, sq), fill=True)
        g.col = (127, 186, 0);   g.rect((c1, c0), (sq, sq))
        g.col = (0, 164, 239);   g.rect((c0, c1), (sq, sq))
        g.col = (255, 185, 0);   g.rect((c1, c1), (sq, sq))
        g.col = CYAN
    elif name == "SAMSUNG":
        pts = [(0.5 + 0.46 * math.cos(math.radians(i * 360.0 / 48 - 15.0)),
                0.5 + 0.235 * math.sin(math.radians(i * 360.0 / 48 - 15.0))) for i in range(49)]
        g.path(pts, close=True)
        g.arc((0.36, 0.20), (0.28, 0.26), 90, 180)
        g.arc((0.36, 0.54), (0.28, 0.26), -90, 180)
    elif name == "AQUATEMP":
        g.rrect((0.38, 0.04), (0.24, 0.58), 0.12)
        g.circle((0.5, 0.78), 0.17)
        g.line((0.5, 0.28), (0.5, 0.66), w=sw * 1.4)
        g.circle((0.5, 0.78), 0.085, fill=True)
        for k in (0, 1):
            pts = [(0.10 + t / 24 * 0.80, 0.89 + k * 0.06 + 0.03 * math.sin(t / 24 * 3 * math.pi + k * 1.2))
                   for t in range(25)]
            g.path(pts, close=False, w=st)
    elif name == "ARDOODLE":
        g.line((0.16, 0.82), (0.80, 0.12))
        g.path([(0.16, 0.82), (0.26, 0.62), (0.36, 0.72)], close=True, w=st)
        pts = [(0.06 + t / 32 * 0.84, 0.90 + 0.05 * math.sin(t / 32 * 4 * math.pi)) for t in range(33)]
        g.path(pts, close=False, w=st)
        for (scx, scy, sr) in ((0.87, 0.13, 0.08), (0.66, 0.10, 0.05)):
            for a in (0, 45, 90, 135):
                ar = math.radians(a)
                g.line((scx - sr * math.cos(ar), scy - sr * math.sin(ar)),
                       (scx + sr * math.cos(ar), scy + sr * math.sin(ar)), w=st)
    elif name == "ENKI":
        g.path([(0.325, 0.25), (0.083, 0.5), (0.325, 0.75)], close=False)
        g.line((0.467, 0.104), (0.533, 0.896), w=g.s * 0.05)
        g.path([(0.675, 0.25), (0.917, 0.5), (0.675, 0.75)], close=False)
    elif name == "FATSECRET":
        g.arc((0.17, 0.28), (0.66, 0.62), -60, 300)
        g.arc((0.25, 0.16), (0.22, 0.18), 170, 150)
        g.arc((0.53, 0.16), (0.22, 0.18), -140, 150)
        g.line((0.5, 0.26), (0.55, 0.10), w=st)
        g.oval((0.58, 0.03), (0.22, 0.10), w=st)
    elif name == "HEARING":
        pts = []
        for i in range(41):
            t = i / 40.0
            pts.append((0.55 + (-55 + 50 * math.sin(t * 2.6)) * 1.15 / 240.0,
                        0.5 + (-70 + 95 * t - 38 * math.sin(t * 3.4)) * 1.15 / 240.0))
        g.path(pts, close=False)
        g.circle((0.481, 0.605), 0.067, w=st)
        for k in range(3):
            r = 0.17 + k * 0.09
            g.arc((0.65 - r, 0.36 - r), (2 * r, 2 * r), -52, 104)
    elif name == "AVOCAT":
        g.line((0.5, 0.10), (0.5, 0.86))
        g.line((0.13, 0.10), (0.87, 0.10))
        g.line((0.28, 0.86), (0.72, 0.86))
        g.line((0.13, 0.10), (0.015, 0.36), w=st)
        g.line((0.13, 0.10), (0.245, 0.36), w=st)
        g.line((0.87, 0.10), (0.755, 0.36), w=st)
        g.line((0.87, 0.10), (0.985, 0.36), w=st)
        g.arc((0.015, 0.36), (0.23, 0.17), 0, 180)
        g.arc((0.755, 0.36), (0.23, 0.17), 0, 180)
    elif name == "LOVESPOUSE":
        def cub(p0, c1, c2, p1):
            out = []
            for i in range(25):
                t = i / 24.0
                mt = 1 - t
                out.append((mt**3 * p0[0] + 3 * mt * mt * t * c1[0] + 3 * mt * t * t * c2[0] + t**3 * p1[0],
                            mt**3 * p0[1] + 3 * mt * mt * t * c1[1] + 3 * mt * t * t * c2[1] + t**3 * p1[1]))
            return out
        pts = (cub((0.5, 0.74), (0.10, 0.46), (0.18, 0.08), (0.5, 0.26))
               + cub((0.5, 0.26), (0.82, 0.08), (0.90, 0.46), (0.5, 0.74)))
        g.path(pts, close=True)
        g.path([(0.14, 0.88), (0.34, 0.88), (0.42, 0.78), (0.52, 0.95), (0.60, 0.88), (0.86, 0.88)], close=False)
    elif name == "LOTUS":
        pts = [(0.5 + 0.14 * (2 * t / 24 - 1) ** 3, 0.164 + 0.336 * (2 * t / 24 - 1) ** 2) for t in range(25)]
        g.path(pts, close=False)
        for sgn in (-1, 1):
            pts = []
            for i in range(23):
                t = (i / 22.0) * 0.88
                pts.append((0.5 + sgn * (0.106 + 0.407 * t),
                            0.695 - 0.372 * math.sin(math.pi * min(1.15 * t, 1.0))))
            g.path(pts, close=False)
        g.arc((0.057, 0.599), (0.886, 0.241), 0, 180)
    elif name == "REMOTE":
        g.rrect((0.30, 0.10), (0.40, 0.80), 0.10)
        g.circle((0.5, 0.24), 0.085)
        for br in (0, 1):
            for bc in (0, 1, 2):
                g.circle((0.39 + bc * 0.11, 0.46 + br * 0.12), 0.028, fill=True)
        for k in (0, 1):
            rr = 0.10 + k * 0.07
            g.arc((0.78 - rr, 0.16 - rr), (2 * rr, 2 * rr), -60, 120, w=st)
    elif name == "SHOPPING":
        g.rrect((0.167, 0.271), (0.666, 0.667), 0.075)
        g.arc((0.3125, 0.021), (0.375, 0.375), 180, 180)
        g.line((0.358, 0.604), (0.567, 0.604))
        g.path([(0.508, 0.533), (0.625, 0.604), (0.508, 0.675)], close=False, w=st)


GLYPHS = ["ASSISTANT", "PHONE", "MESSAGE", "CONTACTS", "SETTINGS", "BATTERY",
          "WIFI", "LAMPE", "BROWSER", "MAIL", "WHATSAPP", "AI", "LOCK",
          "CAMERA", "GALLERY", "CALC", "MAPS", "WAZE", "COMPAS", "UBER",
          "WEATHER", "TV", "SOUND", "WALLET", "SPOTIFY", "MUSIC", "NETFLIX",
          "SUNO", "APPS_GRID", "CLOCK", "CALENDAR", "NOTES", "STORE", "CLOUD",
          "GAME", "SOCIAL", "BANK", "TOOL", "SFR", "FOLDER", "SEARCH",
          # v38 : les 12 derniers (couleur de marque)
          "MICROSOFT", "SAMSUNG", "AQUATEMP", "ARDOODLE", "ENKI", "FATSECRET",
          "HEARING", "AVOCAT", "LOVESPOUSE", "LOTUS", "REMOTE", "SHOPPING"]

# v38 : accent par glyphe (palette validée par Yanis) — les autres restent cyan
V38_COLORS = {
    "MICROSOFT": (0, 164, 239), "SAMSUNG": (91, 141, 255), "AQUATEMP": (34, 211, 197),
    "ARDOODLE": (240, 92, 232), "ENKI": (157, 123, 255), "FATSECRET": (130, 224, 76),
    "HEARING": (255, 148, 48), "AVOCAT": (255, 197, 49), "LOVESPOUSE": (255, 77, 94),
    "LOTUS": (255, 168, 201), "REMOTE": (232, 238, 246), "SHOPPING": (47, 224, 141),
}

ROWS = math.ceil(len(GLYPHS) / COLS)
W, H = COLS * CELL, ROWS * (CELL + LAB_H)
img = Image.new("RGB", (W * SS, H * SS), (2, 6, 10))
dr = ImageDraw.Draw(img)

for i, name in enumerate(GLYPHS):
    cx, cy = (i % COLS) * CELL, (i // COLS) * (CELL + LAB_H)
    x0, y0 = cx * SS, cy * SS
    x1, y1 = (cx + CELL) * SS, (cy + CELL) * SS
    # fond + cadre biseauté (comme EdithIcon)
    dr.rectangle([x0 + 4 * SS, y0 + 4 * SS, x1 - 4 * SS, y1 - 4 * SS], fill=(6, 16, 26))
    dr.rectangle([x0 + 4 * SS, y0 + 4 * SS, x1 - 4 * SS, y1 - 4 * SS],
                 outline=V38_COLORS.get(name, (0, 180, 205)), width=SS)
    chw = (x1 - 4 * SS) - (x1 - 4 * SS - 14 * SS)
    dr.polygon([(x1 - 4 * SS - chw, y0 + 4 * SS), (x1 - 4 * SS, y0 + 4 * SS + chw),
                (x1 - 4 * SS, y0 + 4 * SS)], fill=V38_COLORS.get(name, (0, 200, 225)))
    # zone glyphe
    pad = CELL * PAD * SS
    gx0, gy0 = x0 + pad, y0 + pad
    gs = min(x1 - gx0 - pad, y1 - gy0 - pad) * 0.85
    gox = gx0 + (x1 - 2 * pad - gx0 - gs) / 2 + pad / 2
    goy = gy0 + (y1 - 2 * pad - gy0 - gs) / 2 + pad / 2
    g = G(dr, gox, goy, gs)
    if name in V38_COLORS:
        g.col = V38_COLORS[name]
    draw_glyph(g, name)
    # label
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 11 * SS)
    except OSError:
        font = ImageFont.load_default()
    dr.text(((cx + CELL / 2) * SS, (cy + CELL + 6) * SS), name,
            fill=(150, 230, 245), font=font, anchor="ma")

img = img.resize((W, H), Image.LANCZOS)
img.save("apercu_glyphes.png")
print("apercu_glyphes.png écrit :", W, "x", H, "-", len(GLYPHS), "glyphes")
