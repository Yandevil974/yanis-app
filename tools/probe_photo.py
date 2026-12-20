from PIL import Image
img = Image.open("s_h_i_e_l_d__iron_man_desktop_screenshot_by_mtllca_d8674co-fullview.jpg").convert("RGB")
W, H = img.size
px = img.load()
def bbox(x0, y0, x1, y1, pred):
    xs = []; ys = []
    for y in range(y0, min(y1, H)):
        for x in range(x0, min(x1, W)):
            r, g, b = px[x, y]
            if pred(r, g, b):
                xs.append(x); ys.append(y)
    if not xs: return None
    return (min(xs), min(ys), max(xs), max(ys), len(xs))
RED = lambda r, g, b: r > 150 and g < 70 and b < 90
CYAN = lambda r, g, b: b > 150 and g > 120 and r < 120
ORANGE = lambda r, g, b: r > 200 and 100 < g < 190 and b < 90
VIOLET = lambda r, g, b: r > 100 and b > 150 and g < 110
print("logo rouge      :", bbox(0, 0, 140, 140, RED))
print("violet silh.    :", bbox(180, 60, 420, 400, VIOLET))
print("roue bleue cyan :", bbox(700, 20, 1024, 320, CYAN))
print("orange barres   :", bbox(380, 280, 560, 380, ORANGE))
print("orange meteo T  :", bbox(140, 440, 300, 576, ORANGE))
print("ram rouge       :", bbox(30, 380, 80, 576, RED))
print("scroll rouge    :", bbox(960, 250, 1024, 576, RED))
print("radial rouge    :", bbox(640, 320, 900, 576, RED))
print("dayst orange    :", bbox(280, 320, 470, 440, ORANGE))
print("usb rouge       :", bbox(600, 280, 760, 420, RED))
print("tabs rouges     :", bbox(540, 30, 1024, 60, RED))
print("caps bridge     :", bbox(150, 120, 200, 430, RED))
