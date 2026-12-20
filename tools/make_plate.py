"""v21 — PLAQUE du dashboard : photo Iron Man (1024x576) nettoyeée des zones
de donnees variables ; l'appli redessine les VRAIES donnees par-dessus."""
from PIL import Image
import statistics

SRC = "s_h_i_e_l_d__iron_man_desktop_screenshot_by_mtllca_d8674co-fullview.jpg"
OUT = "app/src/main/res/drawable-nodpi/shield_plate.jpg"
img = Image.open(SRC).convert("RGB")
px = img.load()

def med(x0, y0, x1, y1):
    c = []
    for x in range(max(0, x0 - 2), min(1023, x1 + 2)):
        c.append(px[x, max(0, y0 - 2)]); c.append(px[x, min(575, y1 + 2)])
    for y in range(max(0, y0 - 2), min(575, y1 + 2)):
        c.append(px[max(0, x0 - 2), y]); c.append(px[min(1023, x1 + 2), y])
    return tuple(int(statistics.median(ch[i] for ch in c)) for i in range(3))

# (x0, y0, x1, y1, fill|None)  fill=None -> median bord
BLACK = (10, 11, 13)
zones = [
    (100, 28, 185, 44, None), (100, 44, 168, 57, None), (100, 58, 188, 77, None),
    (238, 88, 302, 115, BLACK), (240, 115, 302, 268, BLACK), (238, 268, 302, 288, BLACK),
    (422, 292, 488, 332, BLACK),
    (626, 286, 720, 360, None),
    (326, 326, 424, 354, BLACK), (326, 381, 424, 410, BLACK), (381, 351, 424, 394, BLACK),
    (825, 133, 880, 188, (12, 35, 55)),
    (856, 296, 965, 444, BLACK),
    (678, 478, 727, 497, None), (703, 503, 747, 522, None), (733, 528, 772, 547, None),
    (783, 543, 832, 562, None), (893, 478, 947, 497, None), (878, 503, 937, 522, None),
    (853, 528, 912, 547, None),
    (1000, 286, 1018, 546, None),
    (44, 372, 90, 404, None), (34, 398, 50, 562, None),
    (168, 452, 252, 472, None), (168, 476, 238, 522, None), (238, 476, 305, 522, None),
    (166, 520, 345, 558, None), (503, 448, 527, 472, None),
    (413, 83, 467, 117, BLACK), (573, 423, 612, 442, BLACK),
    (818, 303, 852, 322, None),
]
for i in range(6):
    zones.append((582 + i * 68, 20, 646 + i * 68, 38, BLACK))
for i in range(6):
    zones.append((70, 132 + i * 38, 158, 158 + i * 38, (24, 27, 31)))
zones += [(855, 55, 880, 70, None), (880, 70, 905, 88, None), (900, 90, 925, 108, None),
          (915, 112, 940, 130, None), (920, 135, 945, 153, None), (918, 158, 943, 176, None),
          (908, 182, 933, 200, None)]

for (x0, y0, x1, y1, fill) in zones:
    img.paste(fill if fill else med(x0, y0, x1, y1), (x0, y0, x1, y1))
img.save(OUT, quality=90)
print("plaque :", OUT)
