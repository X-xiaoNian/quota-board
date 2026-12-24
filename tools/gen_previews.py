# -*- coding: utf-8 -*-
"""Generate AppWidget previewImage PNGs (used by android:previewImage) — v6 design (glm_widget_redesign_demo)."""
from PIL import Image, ImageDraw, ImageFont

OUT = r"D:\rea\glm-quota-widget\app\src\main\res\drawable"

BG = "#F5F7FB"; SURF = "#FFFFFF"; INK = "#1D2939"; MUTED = "#7E8999"
BRAND = "#426CF4"; BRAND2 = "#6B61E8"; LINE = "#E9EDF3"; TRACK = "#EDF0F5"; GOOD = "#139D76"


def symfont(size):
    try:
        return ImageFont.truetype(r"C:\Windows\Fonts\seguisym.ttf", size)
    except Exception:
        return font(size)


def font(size, bold=False):
    for p in ([r"C:\Windows\Fonts\msyhbd.ttc", r"C:\Windows\Fonts\msyh.ttc"] if bold
              else [r"C:\Windows\Fonts\msyh.ttc", r"C:\Windows\Fonts\msyhbd.ttc"]):
        try:
            return ImageFont.truetype(p, size)
        except Exception:
            continue
    return ImageFont.load_default()


def glass(d, box, radius=40):
    d.rounded_rectangle(box, radius=radius, fill=(255, 255, 255, 240), outline=(255, 255, 255, 220), width=2)


def mark(d, x, y, s=42):
    d.rounded_rectangle((x, y, x + s, y + s), radius=max(6, s // 5), fill="#4B78FF")
    f = font(int(s * 0.56), bold=True)
    tw = d.textlength("G", font=f)
    d.text((x + (s - tw) / 2, y + s * 0.08), "G", font=f, fill="#FFFFFF")


def rtext(d, x, y, txt, f, fill):
    tw = d.textlength(txt, font=f)
    d.text((x - tw, y), txt, font=f, fill=fill)


def large():
    # 4x3 v6 设计稿
    w, h = 1100, 270
    img = Image.new("RGBA", (w, h), BG)
    d = ImageDraw.Draw(img)
    glass(d, (1, 1, w - 2, h - 2), 44)

    mark(d, 24, 16, 40)
    d.text((76, 18), "GLM 余量", font=font(25, bold=True), fill=INK)
    d.text((224, 22), "Coding Plan", font=font(17), fill=MUTED)
    rtext(d, w - 24, 20, "● 本地连接正常", font(16), GOOD)

    d.text((28, 76), "99%", font=font(66, bold=True), fill=GOOD)
    d.text((28, 152), "整体状态良好", font=font(16), fill=MUTED)
    d.line((190, 74, 190, 236), fill=LINE, width=2)

    # 5h column
    d.text((214, 72), "5 小时窗口", font=font(18, bold=True), fill="#596579")
    rtext(d, 620, 68, "99%", font(24, True), GOOD)
    d.rounded_rectangle((214, 105, 620, 118), radius=6, fill=TRACK)
    d.rounded_rectangle((214, 105, 214 + int(406 * 0.99), 118), radius=6, fill=BRAND)
    d.text((214, 124), "1,977 / 2,000", font=font(17, True), fill="#354256")
    d.text((214, 150), "4 小时 22 分后重置", font=font(15), fill=MUTED)

    # weekly column
    d.text((680, 72), "每周窗口", font=font(18, bold=True), fill="#596579")
    rtext(d, 1000, 68, "88%", font(24, True), GOOD)
    d.rounded_rectangle((680, 105, 1000, 118), radius=6, fill=TRACK)
    d.rounded_rectangle((680, 105, 680 + int(320 * 0.88), 118), radius=6, fill=BRAND2)
    d.text((680, 124), "8,779 / 10,000", font=font(17, True), fill="#354256")
    d.text((680, 150), "2 天 14 小时后重置", font=font(15), fill=MUTED)

    d.rounded_rectangle((1014, 104, 1064, 156), radius=16, fill="#F1F4F9")
    d.text((1027, 108), "↻", font=symfont(32), fill=MUTED)
    img.save(OUT + r"\widget_preview_large.png")


if __name__ == "__main__":
    large()
    print("ok")
