#!/usr/bin/env python3
"""Membuat ikon vektor Android (dari SVG versi PC) dan ikon launcher (dari icons/icon.png PC).
Jalankan dari folder proyek:  python3 tools/make_assets.py <folder-SVG-PC> <icon.png-PC>"""
import re, sys, os, xml.etree.ElementTree as ET
from PIL import Image

svg_dir, icon_png = sys.argv[1], sys.argv[2]
RES = "app/src/main/res"
os.makedirs(f"{RES}/drawable", exist_ok=True)
NUM = re.compile(r"[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")

def fmt(v):
    s = ("%.4f" % v).rstrip("0").rstrip(".")
    return s if s not in ("", "-0") else "0"

def norm_path(d):
    """Pecah path SVG jadi token eksplisit (flag busur dipisah) supaya aman untuk parser Android."""
    i, out, n = 0, [], len(d)
    cmd = None
    ARGS = dict(M=2, L=2, H=1, V=1, C=6, S=4, Q=4, T=2, A=7, Z=0)
    while i < n:
        ch = d[i]
        if ch in " ,\t\n\r":
            i += 1; continue
        if ch.isalpha():
            cmd = ch; i += 1
            if ch in "Zz": out.append("Z")
            continue
        k = ARGS[cmd.upper()]
        args = []
        for j in range(k):
            while i < n and d[i] in " ,\t\n\r": i += 1
            if cmd in "Aa" and j in (3, 4):      # flag busur = satu karakter 0/1
                args.append(d[i]); i += 1
            else:
                m = NUM.match(d, i)
                args.append(fmt(float(m.group()))); i = m.end()
        out.append(cmd + " " + " ".join(args))
        if cmd == "M": cmd = "L"
        elif cmd == "m": cmd = "l"
    return " ".join(out)

def circle(cx, cy, r):
    return f"M {fmt(cx-r)} {fmt(cy)} a {fmt(r)} {fmt(r)} 0 1 0 {fmt(2*r)} 0 a {fmt(r)} {fmt(r)} 0 1 0 {fmt(-2*r)} 0 Z"

def rect(x, y, w, h, rx):
    if rx <= 0:
        return f"M {fmt(x)} {fmt(y)} h {fmt(w)} v {fmt(h)} h {fmt(-w)} Z"
    r = fmt(rx)
    return (f"M {fmt(x+rx)} {fmt(y)} h {fmt(w-2*rx)} a {r} {r} 0 0 1 {r} {r} v {fmt(h-2*rx)} "
            f"a {r} {r} 0 0 1 -{r} {r} h {fmt(-(w-2*rx))} a {r} {r} 0 0 1 -{r} -{r} v {fmt(-(h-2*rx))} "
            f"a {r} {r} 0 0 1 {r} -{r} Z")

def convert(svg_text, sw_default=1.7):
    root = ET.fromstring(svg_text)
    sw = root.get("stroke-width", str(sw_default))
    paths = []
    for el in root.iter():
        tag = el.tag.split("}")[-1]
        filled = el.get("fill") not in (None, "none")
        if tag == "path": d = norm_path(el.get("d"))
        elif tag == "circle": d = circle(float(el.get("cx")), float(el.get("cy")), float(el.get("r")))
        elif tag == "rect": d = rect(float(el.get("x", 0)), float(el.get("y", 0)), float(el.get("width")), float(el.get("height")), float(el.get("rx", 0)))
        else: continue
        paths.append((d, filled))
    body = ""
    for d, filled in paths:
        if filled:
            body += f'    <path android:fillColor="#FFFFFFFF" android:pathData="{d}" />\n'
        else:
            body += (f'    <path android:pathData="{d}" android:strokeColor="#FFFFFFFF" android:strokeWidth="{sw}" '
                     f'android:strokeLineCap="round" android:strokeLineJoin="round" />\n')
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
            + body + '</vector>\n')

extra = {  # ikon tambahan untuk Android (gaya garis yang sama)
    "menu":  '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><path d="M4 7h16M4 12h16M4 17h16"/></svg>',
    "back":  '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><path d="M19 12H5M11 6l-6 6 6 6"/></svg>',
    "close": '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><path d="M6 6l12 12M18 6L6 18"/></svg>',
    "sort":  '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><path d="M7 5v14M7 19l-3-3M7 19l3-3M17 19V5M17 5l-3 3M17 5l3 3"/></svg>',
    "globe": '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><path d="M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9s1.3-6.3 3.8-9z"/></svg>',
    "forward": '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><path d="M5 12h14M13 6l6 6-6 6"/></svg>',
    "info":  '<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.7"><circle cx="12" cy="12" r="8.5"/><path d="M12 11v5M12 8v.01"/></svg>',
}
count = 0
for f in sorted(os.listdir(svg_dir)):
    if f.endswith(".svg"):
        name = "ic_" + f[:-4].replace("-", "_")
        open(f"{RES}/drawable/{name}.xml", "w").write(convert(open(os.path.join(svg_dir, f)).read())); count += 1
for k, v in extra.items():
    open(f"{RES}/drawable/ic_{k}.xml", "w").write(convert(v)); count += 1
print("ikon vektor:", count)

# ---- ikon launcher adaptif dari icon.png PC ----
im = Image.open(icon_png).convert("RGBA")
bbox = im.split()[3].getbbox()
im = im.crop(bbox)
sizes = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for dpi, px in sizes.items():
    os.makedirs(f"{RES}/mipmap-{dpi}", exist_ok=True)
    canvas = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    target = int(px * 0.60)                       # zona aman adaptive icon = 66/108
    w, h = im.size
    s = target / max(w, h)
    r = im.resize((max(1, int(w * s)), max(1, int(h * s))), Image.LANCZOS)
    canvas.paste(r, ((px - r.width) // 2, (px - r.height) // 2), r)
    canvas.save(f"{RES}/mipmap-{dpi}/ic_launcher_foreground.png")
os.makedirs(f"{RES}/mipmap-anydpi-v26", exist_ok=True)
for n in ("ic_launcher", "ic_launcher_round"):
    open(f"{RES}/mipmap-anydpi-v26/{n}.xml", "w").write(
        '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@color/ic_bg" />\n    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n</adaptive-icon>\n')
# logo untuk dipakai di dalam aplikasi (layar Tentang)
os.makedirs(f"{RES}/drawable-nodpi", exist_ok=True)
Image.open(icon_png).convert("RGBA").resize((256, 256), Image.LANCZOS).save(f"{RES}/drawable-nodpi/logo.png")
Image.open(icon_png).convert("RGBA").save("icon.png")
print("ikon launcher selesai")
