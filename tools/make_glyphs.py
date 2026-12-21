#!/usr/bin/env python3
"""Turns the MintOS glyphs in tools/glyphs/*.svg into Android vector drawables (res/drawable/g_<name>.xml).

Most glyphs come from MintDE 6.0 (MintOS27/mintde/shell/ui/icons and apps/settings/ui/icons); a few phone and
tablet ones (phone, contacts, photos, maps, store, calendar, media controls...) were drawn for mintUI in the same
style: a 24 x 24 view box, white shapes, round caps. Settings icons whose name clashes with a shell icon are kept
as s-<name>.

Handles what the glyphs use: path, rect (with rx/ry), circle, ellipse, line, polyline, polygon, groups that pass
fill and stroke down, opacity, fill-rule and linear gradients (objectBoundingBox units).

usage: tools/make_glyphs.py [OUT_DIR]   (default: the app's res/drawable)

Not wired into the app yet: it was the first step of the MintDE 6.0 rework, paused on 2026-12-21.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "glyphs")
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "app", "src", "main", "res", "drawable")
NS = "{http://www.w3.org/2000/svg}"
INHERITED = ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "fill-rule", "opacity",
             "fill-opacity", "stroke-opacity")


def num(v, default=0.0):
    return float(v) if v not in (None, "") else default


def fmt(x):
    s = ("%.3f" % x).rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def color(c, alpha=1.0):
    c = c.strip()
    if c.startswith("#"):
        h = c[1:]
        if len(h) == 3:
            h = "".join(ch * 2 for ch in h)
        a = max(0, min(255, round(alpha * 255)))
        return "#%02X%s" % (a, h.upper())
    named = {"white": "FFFFFF", "black": "000000"}
    if c in named:
        return color("#" + named[c], alpha)
    raise ValueError("colour " + c)


def circle_path(cx, cy, rx, ry):
    return "M%s,%s a%s,%s 0 1,0 %s,0 a%s,%s 0 1,0 %s,0 Z" % (
        fmt(cx - rx), fmt(cy), fmt(rx), fmt(ry), fmt(2 * rx), fmt(rx), fmt(ry), fmt(-2 * rx))


def rect_path(x, y, w, h, rx, ry):
    if rx <= 0 and ry <= 0:
        return "M%s,%s h%s v%s h%s Z" % (fmt(x), fmt(y), fmt(w), fmt(h), fmt(-w))
    rx = min(rx, w / 2)
    ry = min(ry, h / 2)
    return ("M%s,%s h%s a%s,%s 0 0,1 %s,%s v%s a%s,%s 0 0,1 %s,%s h%s a%s,%s 0 0,1 %s,%s v%s a%s,%s 0 0,1 %s,%s Z" % (
        fmt(x + rx), fmt(y), fmt(w - 2 * rx), fmt(rx), fmt(ry), fmt(rx), fmt(ry), fmt(h - 2 * ry),
        fmt(rx), fmt(ry), fmt(-rx), fmt(ry), fmt(-(w - 2 * rx)), fmt(rx), fmt(ry), fmt(-rx), fmt(-ry),
        fmt(-(h - 2 * ry)), fmt(rx), fmt(ry), fmt(rx), fmt(-ry)))


TOKEN = re.compile(r"[MmLlHhVvCcSsQqTtAaZz]|-?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
ARGS = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "T": 2, "A": 7, "Z": 0}


def path_points(d):
    """Every end point and control point of a path, in absolute numbers (enough for a bounding box)."""
    toks = TOKEN.findall(d)
    pts = []
    x = y = sx = sy = 0.0
    cmd = None
    i = 0
    while i < len(toks):
        t = toks[i]
        if t.isalpha():
            cmd = t
            i += 1
            if cmd in "Zz":
                x, y = sx, sy
                continue
        n = ARGS[cmd.upper()]
        a = [float(v) for v in toks[i:i + n]]
        i += n
        rel = cmd.islower()
        c = cmd.upper()
        if c == "M":
            x, y = (x + a[0], y + a[1]) if rel else (a[0], a[1])
            sx, sy = x, y
            pts.append((x, y))
            cmd = "l" if rel else "L"
        elif c == "L" or c == "T":
            x, y = (x + a[0], y + a[1]) if rel else (a[0], a[1])
            pts.append((x, y))
        elif c == "H":
            x = x + a[0] if rel else a[0]
            pts.append((x, y))
        elif c == "V":
            y = y + a[0] if rel else a[0]
            pts.append((x, y))
        elif c in "CSQ":
            for k in range(0, n, 2):
                px, py = (x + a[k], y + a[k + 1]) if rel else (a[k], a[k + 1])
                pts.append((px, py))
            x, y = pts[-1]
        elif c == "A":
            x, y = (x + a[5], y + a[6]) if rel else (a[5], a[6])
            pts.append((x, y))
    return pts


def shape_path(el):
    tag = el.tag.replace(NS, "")
    g = el.get
    if tag == "path":
        return g("d")
    if tag == "rect":
        rx = g("rx")
        ry = g("ry")
        rxv = num(rx if rx is not None else ry)
        ryv = num(ry if ry is not None else rx)
        return rect_path(num(g("x")), num(g("y")), num(g("width")), num(g("height")), rxv, ryv)
    if tag == "circle":
        r = num(g("r"))
        return circle_path(num(g("cx")), num(g("cy")), r, r)
    if tag == "ellipse":
        return circle_path(num(g("cx")), num(g("cy")), num(g("rx")), num(g("ry")))
    if tag == "line":
        return "M%s,%s L%s,%s" % (fmt(num(g("x1"))), fmt(num(g("y1"))), fmt(num(g("x2"))), fmt(num(g("y2"))))
    if tag in ("polyline", "polygon"):
        p = [float(v) for v in re.findall(r"-?(?:\d+\.?\d*|\.\d+)", g("points"))]
        d = "M" + " L".join("%s,%s" % (fmt(p[k]), fmt(p[k + 1])) for k in range(0, len(p), 2))
        return d + (" Z" if tag == "polygon" else "")
    return None


def gradient_xml(grad, d, alpha, indent):
    pts = path_points(d)
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)
    sx = x0 + grad["x1"] * (x1 - x0)
    sy = y0 + grad["y1"] * (y1 - y0)
    ex = x0 + grad["x2"] * (x1 - x0)
    ey = y0 + grad["y2"] * (y1 - y0)
    lines = ['%s<gradient android:type="linear" android:startX="%s" android:startY="%s" android:endX="%s" android:endY="%s">'
             % (indent, fmt(sx), fmt(sy), fmt(ex), fmt(ey))]
    for off, col, op in grad["stops"]:
        lines.append('%s    <item android:offset="%s" android:color="%s"/>' % (indent, fmt(off), color(col, op * alpha)))
    lines.append("%s</gradient>" % indent)
    return "\n".join(lines)


def convert(svg_file):
    root = ET.parse(svg_file).getroot()
    vb = [float(v) for v in root.get("viewBox", "0 0 24 24").split()]
    grads = {}
    for lg in root.iter(NS + "linearGradient"):
        stops = []
        for st in lg.findall(NS + "stop"):
            stops.append((num(st.get("offset")), st.get("stop-color", "#000"), num(st.get("stop-opacity"), 1.0)))
        grads[lg.get("id")] = {"x1": num(lg.get("x1"), 0), "y1": num(lg.get("y1"), 0),
                               "x2": num(lg.get("x2"), 1), "y2": num(lg.get("y2"), 0), "stops": stops}
    body = []
    uses_aapt = False

    def walk(el, inherited):
        nonlocal uses_aapt
        attrs = dict(inherited)
        for k in INHERITED:
            if el.get(k) is not None:
                if k == "opacity":
                    attrs[k] = attrs.get(k, 1.0) * float(el.get(k))
                else:
                    attrs[k] = el.get(k)
        tag = el.tag.replace(NS, "")
        if tag in ("defs", "linearGradient", "stop"):
            return
        if tag in ("svg", "g"):
            for ch in el:
                walk(ch, attrs)
            return
        d = shape_path(el)
        if d is None:
            raise ValueError("unsupported element %s in %s" % (tag, svg_file))
        op = attrs.get("opacity", 1.0)
        fill = attrs.get("fill")
        stroke = attrs.get("stroke")
        if fill is None:
            fill = "none" if stroke not in (None, "none") else "#000"
        a = ['android:pathData="%s"' % d.strip()]
        children = []
        if fill != "none":
            fa = op * num(attrs.get("fill-opacity"), 1.0)
            m = re.match(r"url\(#(.+)\)", fill)
            if m:
                uses_aapt = True
                children.append('        <aapt:attr name="android:fillColor">\n%s\n        </aapt:attr>'
                                % gradient_xml(grads[m.group(1)], d, fa, "            "))
            else:
                a.append('android:fillColor="%s"' % color(fill, fa))
            if attrs.get("fill-rule") == "evenodd":
                a.append('android:fillType="evenOdd"')
        if stroke not in (None, "none"):
            sa = op * num(attrs.get("stroke-opacity"), 1.0)
            m = re.match(r"url\(#(.+)\)", stroke)
            if m:
                uses_aapt = True
                children.append('        <aapt:attr name="android:strokeColor">\n%s\n        </aapt:attr>'
                                % gradient_xml(grads[m.group(1)], d, sa, "            "))
            else:
                a.append('android:strokeColor="%s"' % color(stroke, sa))
            a.append('android:strokeWidth="%s"' % fmt(num(attrs.get("stroke-width"), 1.0)))
            if attrs.get("stroke-linecap"):
                a.append('android:strokeLineCap="%s"' % attrs["stroke-linecap"])
            if attrs.get("stroke-linejoin"):
                a.append('android:strokeLineJoin="%s"' % attrs["stroke-linejoin"])
        if children:
            body.append("    <path\n        %s>\n%s\n    </path>" % ("\n        ".join(a), "\n".join(children)))
        else:
            body.append("    <path\n        %s/>" % "\n        ".join(a))

    walk(root, {})
    ns = ' xmlns:android="http://schemas.android.com/apk/res/android"'
    if uses_aapt:
        ns += '\n    xmlns:aapt="http://schemas.android.com/aapt"'
    head = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by tools/make_glyphs.py from tools/glyphs/%s. Do not edit. -->\n'
            '<vector%s\n    android:width="24dp"\n    android:height="24dp"\n    android:viewportWidth="%s"\n    android:viewportHeight="%s">\n'
            % (os.path.basename(svg_file), ns, fmt(vb[2]), fmt(vb[3])))
    return head + "\n".join(body) + "\n</vector>\n"


def main():
    os.makedirs(OUT, exist_ok=True)
    for old in glob.glob(os.path.join(OUT, "g_*.xml")):
        os.remove(old)
    files = sorted(glob.glob(os.path.join(SRC, "*.svg")))
    for f in files:
        name = "g_" + os.path.basename(f)[:-4].replace("-", "_")
        with open(os.path.join(OUT, name + ".xml"), "w") as out:
            out.write(convert(f))
    print("wrote %d glyphs to %s" % (len(files), os.path.normpath(OUT)))


if __name__ == "__main__":
    main()
