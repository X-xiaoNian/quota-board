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


def detail():
    # 2x1 详细卡预览（v5，未变）
    w, h = 560, 260
    img = Image.new("RGB", (w, h), BG)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((2, 2, w - 3, h - 3), radius=28, fill=SURF, outline=LINE, width=2)
    d.text((26, 50), "68%", font=font(88, bold=True), fill=INK)
    d.text((250, 52), "5 小时窗口", font=font(24), fill=MUTED)
    d.text((250, 92), "剩余 3,210 / 11,999", font=font(26), fill=INK)
    d.text((250, 140), "2 小时 15 分后重置", font=font(24), fill=BRAND)
    d.text((250, 190), "周窗口 82% · 剩余 1.2 万 / 1.5 万", font=font(20), fill=MUTED)
    d.text((438, 18), "12:30 更新", font=font(20), fill=MUTED)
    img.save(OUT + r"\widget_preview_detail.png")


def small():
    s = 240
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((1, 1, s - 2, s - 2), radius=44, fill=SURF, outline=LINE, width=3)
    box = (36, 36, s - 36, s - 36)
    d.arc(box, start=-90, end=270, fill=TRACK, width=20)
    d.arc(box, start=-90, end=-90 + int(360 * 0.68), fill=BRAND, width=20)
    f = font(58, bold=True)
    tw = d.textlength("68%", font=f)
    d.text(((s - tw) / 2, 78), "68%", font=f, fill=INK)
    f2 = font(20)
    tw2 = d.textlength("5h", font=f2)
    d.text(((s - tw2) / 2, 150), "5h", font=f2, fill=MUTED)
    img.save(OUT + r"\widget_preview_small.png")


def dashboard():
    # 2x2 v6 设计稿：玻璃卡 · GLM 标识 · 5h · 绿色百分比圆环 · 窗口名 + 更新时间
    s = 480
    img = Image.new("RGBA", (s, s), BG)
    d = ImageDraw.Draw(img)
    glass(d, (1, 1, s - 2, s - 2), 56)

    mark(d, 24, 24, 44)
    d.text((76, 28), "GLM 余量", font=font(27, bold=True), fill=INK)
    rtext(d, s - 24, 30, "5h", font(22), MUTED)

    # ring
    cx = cy = s // 2
    r = 112
    bw = 15
    d.arc((cx - r, cy - r - 8, cx + r, cy + r - 8), -90, 270, fill="#E8F1EE", width=bw)
    d.arc((cx - r, cy - r - 8, cx + r, cy + r - 8), -90, -90 + int(360 * 0.99), fill=GOOD, width=bw)
    f = font(76, bold=True)
    tw = d.textlength("99%", font=f)
    d.text(((s - tw) / 2, cy - 60), "99%", font=f, fill=GOOD)
    f2 = font(18)
    tw2 = d.textlength("剩余", font=f2)
    d.text(((s - tw2) / 2, cy + 28), "剩余", font=f2, fill=MUTED)

    d.text((24, 436), "5 小时窗口 · 周余额 88%", font=font(20), fill=MUTED)
    rtext(d, s - 24, 436, "19:30 更新", font(20), "#8993A2")
    img.save(OUT + r"\widget_preview_dashboard.png")


def wide():
    # 4x1 横条预览（v5，未变）
    w, h = 960, 240
    img = Image.new("RGB", (w, h), BG)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((1, 1, w - 2, h - 2), radius=36, fill=SURF, outline=LINE, width=2)
    d.text((30, 36), "68%", font=font(70, bold=True), fill=INK)
    d.text((240, 44), "5 小时窗口 · 2 小时 15 分后重置", font=font(24), fill=MUTED)
    d.rounded_rectangle((240, 92, 900, 112), radius=10, fill=TRACK)
    d.rounded_rectangle((240, 92, 240 + int(660 * 0.68), 112), radius=10, fill=BRAND)
    d.text((240, 134), "周窗口 82%", font=font(22), fill=MUTED)
    d.rounded_rectangle((400, 140, 900, 158), radius=9, fill=TRACK)
    d.rounded_rectangle((400, 140, 400 + int(500 * 0.82), 158), radius=9, fill=BRAND2)
    d.text((30, 178), "12:30 更新", font=font(20), fill=MUTED)
    img.save(OUT + r"\widget_preview_wide.png")


def medium():
    # 4x2 v6 设计稿
    w, h = 960, 294
    img = Image.new("RGBA", (w, h), BG)
    d = ImageDraw.Draw(img)
    glass(d, (1, 1, w - 2, h - 2), 46)

    mark(d, 28, 18, 40)
    d.text((78, 20), "GLM 余量", font=font(26, bold=True), fill=INK)
    d.text((210, 24), "/ 5 小时窗口", font=font(18), fill=MUTED)
    # refresh chip (right)
    def chip(x, y):
        d.rounded_rectangle((x, y, x + 52, y + 52), radius=16, fill="#F1F4F9")
        d.text((x + 16, y + 4), "↻", font=symfont(32), fill=MUTED)
    chip(w - 72, 14)

    d.text((28, 74), "99%", font=font(68, bold=True), fill=GOOD)
    d.text((28, 156), "当前剩余", font=font(18), fill=MUTED)

    d.text((230, 76), "剩余额度", font=font(20, bold=True), fill="#596579")
    rtext(d, w - 100, 76, "1,977 / 2,000", font(20, True), "#354256")
    d.rounded_rectangle((230, 118, w - 100, 132), radius=7, fill=TRACK)
    d.rounded_rectangle((230, 118, 230 + int((w - 330) * 0.99), 132), radius=7, fill=BRAND)
    d.text((230, 142), "约 4 小时 22 分后重置", font=font(16), fill=MUTED)
    rtext(d, w - 100, 142, "每周 88%", font(16), MUTED)
    chip(w - 72, 108)

    d.line((24, 196, w - 24, 196), fill=LINE, width=2)
    d.text((24, 212), "lite · 连接正常", font=font(16), fill="#8993A2")
    rtext(d, w - 24, 212, "更新于 19:30", font(16), "#8993A2")
    img.save(OUT + r"\widget_preview_medium.png")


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
    detail()
    small()
    dashboard()
    wide()
    medium()
    large()
    print("ok")
