#!/usr/bin/env python3
"""从上游 Noto Serif SC 派生内置字体资源（子集 + 改名 + 对齐度量）。

    python artwork/build_font.py

若上游不可达，先设代理：`HTTPS_PROXY=http://127.0.0.1:7890`。

## 唯一真源

Google Fonts 仓库里的 `ofl/notoserifsc/NotoSerifSC[wght].ttf` 与同目录的 `OFL.txt`。
两者都**不入库**，按下面的 SHA-256 从上游取到 `artwork/build/` 后校验。
上游一改校验就会失败 —— 那时先人工确认改了什么，再更新常量，不要绕过。

## 为什么是宋体

参照是 OPPO Serif SC（ColorOS 16 的系统衬线字体，**没有公开发布**，不能内嵌）。
试过 Noto Sans SC：能覆盖、能上，但和衬线参照的观感差得太远 —— 宋体的横细竖粗、
起笔顿角是这套界面的观感基准，换黑体等于换了一套设计语言。

## 子集范围

两类之和：

1. **结构化区段**（[BLOCKS]）—— 拉丁与标点、假名、**CJK 基本区全量**、兼容表意、全角半角。
   CJK 基本区那 20992 个字是简体、繁体、日文汉字的实际全集，这一条是覆盖率的底。
2. **四套传统字符集的并集**（[LEGACY]，用标准库 codec 枚举）—— 汉字部分已经全在上面
   那条里了，这一步补的是它们各自的**符号区**（希腊文、西里尔、注音、制表符……）。
   枚举而不是抄字表：逐字节可复现，也不会随抄写漏字。按构造保证 GB2312 / Big5 /
   JIS X 0208 / GBK 一个字都不缺。

**不要为了省体积退回更窄的集合。** 实测过窄档（GB2312 ∪ JIS X 0208）：对 Big5 缺
6577 个字，而本站的标签大量是繁体，后果是繁体整片回落系统字体 —— 正是把字体
内置进来要消除的那个现象。体积买的就是这一条。

## 垂直度量对齐（[normalize_metrics]）

思源系的 `hhea` 是 1151/-286（自然行高 **1.437 em**），而 OPPO Serif 是 928/-244
（**1.172 em**）。差 23% —— 界面里每个 `lineHeight` 都不是硬上限，行盒会取
`max(lineHeight, 字体度量)`，于是整个 App 的行高被字体带着走，一屏能放的内容变少。

既然本来就在改这个字体，就把 `hhea` 与 `OS/2` 的度量改成参照字体那一组数。
**只动度量、不动轮廓** —— 字形位置由 `hmtx`/`glyf` 决定，与这里无关。

## 西文按比例缩（[LATIN_SCALE]）

思源系的拉丁（Source Serif）**x 高度比参照大一大截**：实测 `x` 高 525 vs 448，
小写普遍宽 15~28%，而大写与数字只差 5~7%（`0` 甚至完全一样）。整串西文因此比参照
宽 **19.5%** —— 切换线路页那些 URL 会被省略号截得比改造前还早。

所以把**基本拉丁 U+0020-007E** 的轮廓 / gvar delta / advance / HVAR 变化量一律 ×0.87。
只做这一段：带重音的拉丁扩展是复合字形，本 App 里基本不出现。

缩完：URL 宽度 +3.9%、x 高 +2%（都对上了），代价是大写与数字偏小 8%。

⚠️ gvar 是**稀疏**的 —— 只为部分点存 delta，其余是 `None`、靠轮廓插值补出来。
`None` 必须原样留着，换成 0 会把那些点的插值结果压平。
⚠️ HVAR 存的是**换字重时 advance 的变化量**，与 hmtx 是叠加关系。不一起缩的话，
默认档对了、粗体那几档会自己弹回原来的宽度 —— 等于白缩。

## 为什么要改名

⚠️ **这套字体并没有声明保留字名。** 上游 OFL.txt 的版权行只有
`Copyright 2012 Google Inc. All Rights Reserved.`、字体自身的 nameID 0 是
`(c) 2017-2024 Adobe (http://www.adobe.com/).`，两处都没有
`with Reserved Font Name '…'` 那样的后缀（这里原先写成「版权行里写着
`Reserved Font Name 'Source'`」，是错的）。所以 OFL §3 并不禁止沿用原名。

照做的理由是：子集的轮廓与度量都已改过，沿用 `Noto Serif SC` 会让人以为拿到的是原字体。
family 改成 [NEW_FAMILY]。
**Adobe 的版权行与 OFL 全文仍然必须随分发保留** —— 后者落一份到 `res/raw/`，
许可页读它渲染。

## 关于字重

上游是 `wght` 200-900 的单轴可变字体。**下限取 550 而不是上游的 400** —— 这是量出来的：
把常用汉字渲染成位图数暗像素，上游 400 的墨迹密度是 **0.229**，而参照字体 OPPO Serif
是 **0.282**，按 400 渲染明显偏细；550 约 **0.275**，与参照基本重合。
四档因此是 **550 / 650 / 750 / 850**，间距与改造前一样是 100。

⚠️ 所以 `ui/theme/Type.kt` 必须**显式**写 `variationSettings` 才能落到这四档 ——
`Font(weight = …)` 的默认映射是 weight→wght 原值，会落在 400/500/600/700 上。

另外上游的**默认值是 200（ExtraLight）**，`OS/2.usWeightClass` 也是 200。收轴后默认值
落到 550、`usWeightClass` 跟着变 —— 万一 `variationSettings` 在某个 ROM 上没生效，
Android 退回按 `usWeightClass` 匹配，拿到的是正常字重而不是极细。

## 产出

    app/src/main/res/font/nekotoon_serif.ttf
    app/src/main/res/raw/ofl.txt
"""

from __future__ import annotations

import hashlib
import shutil
import sys
import urllib.request
from collections.abc import Iterable
from pathlib import Path

try:
    from fontTools import subset, version as fonttools_version
    from fontTools.ttLib import TTFont
    from fontTools.ttLib.tables._f_v_a_r import NamedInstance
    from fontTools.varLib import instancer
except ImportError:
    sys.exit("需要 fontTools：pip install fonttools")

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
CACHE = ROOT / "artwork/build"

UPSTREAM_BASE = "https://raw.githubusercontent.com/google/fonts/main/ofl/notoserifsc"

# ⚠️ 上游文件一变这两条就失效。校验失败时**不要**直接改哈希了事，先确认上游改了什么。
FONT_URL = f"{UPSTREAM_BASE}/NotoSerifSC%5Bwght%5D.ttf"
FONT_SHA256 = "050080d9255a86808f2945bffac582b31ef32bc36411ce29563b4961670c66f9"
OFL_URL = f"{UPSTREAM_BASE}/OFL.txt"
OFL_SHA256 = "5e0da210fb04058a8c0087985d2d456b931c2579811a49655721d3cf0c36b6d6"

OUT_FONT = RES / "font/nekotoon_serif.ttf"
OUT_OFL = RES / "raw/ofl.txt"

NEW_FAMILY = "NekoToon Serif"
NEW_POSTSCRIPT = "NekoToonSerif"
# 上游名 → 新名。nameID 3 那种 `版本;厂商;PS名;厂商` 的复合串另有处理（见 [rename_family]），
# 只靠这里的子串替换会漏掉后半截的子族后缀。
RENAMES = (("Noto Serif SC", NEW_FAMILY), ("NotoSerifSC", NEW_POSTSCRIPT))
# 1 家族名 / 3 唯一标识 / 4 全名 / 6 PostScript 名 / 16 排版家族名 / 25 可变字体 PS 前缀。
# 版权（0）、版本（5）、13/14（OFL 声明与链接）等一律不动。
RENAME_NAME_IDS = {1, 3, 4, 6, 16, 25}

# `FontWeight` 四档 → 轴值 + 该档的名字。顺序即 fvar 具名实例的顺序。
WEIGHT_LADDER = ((550, "Regular"), (650, "Medium"), (750, "SemiBold"), (850, "Bold"))

# 基本拉丁整段按比例缩，理由见文件头「西文按比例缩」。
LATIN_SCALE = 0.87
LATIN = range(0x0020, 0x007F)

# 收轴到上表的首尾，理由见文件头「关于字重」。
AXIS_LIMITS = {"wght": (WEIGHT_LADDER[0][0], WEIGHT_LADDER[0][0], WEIGHT_LADDER[-1][0])}
# 收轴后默认实例落在 Regular，而 name 表里还是上游按 ExtraLight 写的记录，要一并纠正。
# ⚠️ fvar 具名实例引用的那几条（Regular / Medium / SemiBold / Bold）不在这里，别动。
DEFAULT_INSTANCE_NAMES = {
    1: NEW_FAMILY,
    2: "Regular",
    4: NEW_FAMILY,
    6: f"{NEW_POSTSCRIPT}-Regular",
    17: "Regular",
}

# 垂直度量，取自参照字体 OPPO Serif SC。理由见文件头「垂直度量对齐」。
METRICS = {
    "hhea": (928, -244, 0),          # ascender / descender / lineGap → 1.172 em
    "typo": (850, -150, 0),          # OS/2 sTypoAscender / sTypoDescender / sTypoLineGap
    "win": (1048, 271),              # OS/2 usWinAscent / usWinDescent
}

# 结构化保留的码位区段。四套传统字符集另外用标准库 codec 枚举后并进来（见 [LEGACY]）。
BLOCKS = (
    (0x0020, 0x007E),  # 基本拉丁（含全部 ASCII 标点）
    (0x00A0, 0x017F),  # 拉丁补充与扩展 A（带音标的西文名）
    (0x2000, 0x206F),  # 通用标点（— – … ‘ ’ “ ”）
    (0x2190, 0x21FF),  # 箭头
    (0x2460, 0x24FF),  # 带圈数字 ①②③
    (0x25A0, 0x25FF),  # 几何图形 ●■▲（界面里当项目符号用）
    (0x2600, 0x26FF),  # 杂项符号 ★☆♥
    (0x3000, 0x303F),  # CJK 标点（、。「」《》々）
    (0x3040, 0x30FF),  # 平假名与片假名
    (0x31F0, 0x31FF),  # 片假名扩展
    (0x4E00, 0x9FFF),  # CJK 统一表意文字基本区（简繁日汉字的实际全集）
    (0xF900, 0xFAFF),  # CJK 兼容表意（峯 / 峰 这类兼容写法）
    (0xFE30, 0xFE4F),  # CJK 兼容形式（﹏ ﹋ 这类）
    (0xFF00, 0xFFEF),  # 全角半角（！？：，与全角字母数字）
)

# 四套传统字符集全量。汉字部分已被 CJK 基本区覆盖，这一步补的是各自的**符号区**：
# 制表符、希腊文、西里尔、注音、数学符号。枚举出来而不是抄字表 —— 逐字节可复现。
LEGACY = (
    ("gb2312", range(0xA1, 0xF8), [*range(0xA1, 0xFF)]),
    ("big5", range(0xA1, 0xFA), [*range(0x40, 0x7F), *range(0xA1, 0xFF)]),
    ("euc_jp", range(0xA1, 0xFF), [*range(0xA1, 0xFF)]),
    ("gbk", range(0x81, 0xFF), [*range(0x40, 0x7F), *range(0x80, 0xFF)]),
)


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(url: str, name: str, digest: str) -> Path:
    """取上游文件，命中缓存则跳过下载。校验不符一律拒绝使用。"""
    dest = CACHE / name
    if dest.exists() and sha256(dest) == digest:
        return dest
    dest.parent.mkdir(parents=True, exist_ok=True)
    print(f"下载 {url}")
    with urllib.request.urlopen(url, timeout=180) as resp, open(dest, "wb") as f:
        shutil.copyfileobj(resp, f)
    actual = sha256(dest)
    if actual != digest:
        dest.unlink()
        sys.exit(
            f"上游文件已变，SHA-256 不符：{name}\n"
            f"  期望 {digest}\n"
            f"  实际 {actual}\n"
            f"先确认上游改了什么，再更新脚本里的常量 —— 不要直接改哈希了事。"
        )
    return dest


def codec_chars(codec: str, high: Iterable[int], low: Iterable[int]) -> set[int]:
    """把某套双字节编码的全部可用码位枚举出来。

    GB2312 / Big5 / JIS X 0208 / GBK 都定义在连续的双字节区段上，而标准库自带这几套
    codec —— 枚举比抄一张字表可靠得多，也不会随抄写漏字。
    """
    out: set[int] = set()
    for hi in high:
        for lo in low:
            try:
                ch = bytes((hi, lo)).decode(codec)
            except UnicodeDecodeError:
                continue
            if len(ch) == 1:
                out.add(ord(ch))
    return out


def charset() -> set[int]:
    points: set[int] = set()
    for start, end in BLOCKS:
        points.update(range(start, end + 1))
    for codec, high, low in LEGACY:
        points |= codec_chars(codec, high, low)
    return points


def normalize_metrics(font: TTFont) -> None:
    """把垂直度量改成参照字体那一组数。只动度量，不动轮廓。"""
    asc, desc, gap = METRICS["hhea"]
    font["hhea"].ascender, font["hhea"].descender, font["hhea"].lineGap = asc, desc, gap

    tasc, tdesc, tgap = METRICS["typo"]
    wasc, wdesc = METRICS["win"]
    os2 = font["OS/2"]
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = tasc, tdesc, tgap
    os2.usWinAscent, os2.usWinDescent = wasc, wdesc


def rename_family(font: TTFont) -> None:
    name = font["name"]
    # nameID 3 是 `版本;厂商;PS名;厂商` 的复合串，里面的子族后缀（ExtraLight 之类）
    # 随上游版本变。先取出上游默认实例的 PS 名，拿它整串替换，比按后缀猜稳。
    old_ps = next(
        (
            rec.toUnicode()
            for rec in name.names
            if rec.nameID == 6 and rec.platformID == 3
        ),
        None,
    )

    edits = []
    for rec in name.names:
        if rec.nameID in DEFAULT_INSTANCE_NAMES:
            value = DEFAULT_INSTANCE_NAMES[rec.nameID]
        elif rec.nameID in RENAME_NAME_IDS:
            try:
                old = rec.toUnicode()
            except UnicodeDecodeError:
                continue
            value = old
            if old_ps:
                value = value.replace(old_ps, f"{NEW_POSTSCRIPT}-Regular")
            for source, replacement in RENAMES:
                value = value.replace(source, replacement)
            if value == old:
                continue
        else:
            continue
        edits.append((value, rec.nameID, rec.platformID, rec.platEncID, rec.langID))

    for value, name_id, platform_id, plat_enc_id, lang_id in edits:
        name.setName(value, name_id, platform_id, plat_enc_id, lang_id)


def fix_instances(font: TTFont) -> None:
    """把 fvar 的具名实例改成 [WEIGHT_LADDER] 那四档。

    收轴之后剩下的是上游的 600/700/800（SemiBold / Bold / ExtraBold），与 App 实际
    请求的 550/650/750/850 对不上。具名实例只对字体选择器有意义、不参与渲染，
    但留着一段假自述不如写对。
    """
    name = font["name"]
    instances = []
    for index, (value, subfamily) in enumerate(WEIGHT_LADDER):
        name_id = 256 + index
        name.removeNames(nameID=name_id)
        # Windows(3,1,0x409) 与 Mac(1,0) 各一条 —— 与上游字体里的记录保持一致。
        name.setName(subfamily, name_id, 3, 1, 0x409)
        name.setName(subfamily, name_id, 1, 0, 0)

        instance = NamedInstance()
        instance.coordinates = {"wght": float(value)}
        instance.subfamilyNameID = name_id
        instance.postscriptNameID = 0xFFFF  # 无独立 PS 名
        instances.append(instance)
    font["fvar"].instances = instances


def scale_latin(font: TTFont) -> int:
    """把基本拉丁的轮廓、gvar delta、advance、HVAR 变化量按 [LATIN_SCALE] 缩。

    只处理**简单字形**：基本拉丁这一段全是简单字形，带重音的拉丁扩展是复合字形、
    本 App 里基本不出现，整个不碰。理由见文件头「西文按比例缩」。
    """
    sx = sy = LATIN_SCALE
    cmap = font.getBestCmap()
    glyf, hmtx, gvar = font["glyf"], font["hmtx"], font["gvar"]
    names = {cmap[cp] for cp in LATIN if cp in cmap}

    for name in names:
        glyph = glyf[name]
        if glyph.isComposite():
            continue
        # `getCoordinates` 顺带展开惰性字形；TrueType 的轮廓是整数坐标。
        coords, _end_pts, _flags = glyph.getCoordinates(glyf)
        arr = coords.array
        for i in range(0, len(arr), 2):
            arr[i] = round(arr[i] * sx)
            arr[i + 1] = round(arr[i + 1] * sy)
        glyph.recalcBounds(glyf)

        try:
            variations = gvar.variations[name]
        except KeyError:
            variations = []
        for variation in variations:
            if not variation.coordinates:
                continue
            # ⚠️ 稀疏表示：None 是「这一点靠轮廓插值补」，必须原样留着。改成 0 会把插值压平。
            variation.coordinates = [
                None if pt is None else (round(pt[0] * sx), round(pt[1] * sy))
                for pt in variation.coordinates
            ]

        advance, _ = hmtx[name]
        hmtx[name] = (max(1, round(advance * sx)), round(glyph.xMin))

    scale_hvar(font, names)
    return len(names)


def scale_hvar(font: TTFont, names: set[str]) -> None:
    """HVAR 存的是**换字重时 advance 的变化量**，与 hmtx 叠加 —— 不一起缩的话，
    默认档对了、粗体那几档会自己弹回原来的宽度。"""
    if "HVAR" not in font:
        return
    hvar = font["HVAR"]
    hvar.ensureDecompiled()
    var_store = getattr(hvar, "VarStore", None)
    if var_store is None:
        return
    # advMap 把字形映射到 VarStore 的行；只缩映射到的那几行。
    mapping = getattr(getattr(hvar, "advMap", None), "mapping", None)
    rows = {mapping[n] for n in names if mapping and mapping.get(n) is not None}
    for var_data in var_store.VarData:
        for index, item in enumerate(var_data.Item):
            if rows and index not in rows:
                continue
            for r in range(len(item)):
                item[r] = round(item[r] * LATIN_SCALE)


def build_font(source: Path) -> None:
    options = subset.Options()
    options.layout_features = ["*"]  # 标点挤压、竖排等特性要留着
    options.notdef_outline = True
    options.recommended_glyphs = True
    options.name_IDs = ["*"]
    options.name_legacy = True
    options.name_languages = ["*"]

    print("子集化…")
    font = subset.load_font(str(source), options)
    subsetter = subset.Subsetter(options=options)
    subsetter.populate(unicodes=charset())
    subsetter.subset(font)

    low, _, high = AXIS_LIMITS["wght"]
    print(f"收轴 wght={low}-{high}…")
    instancer.instantiateVariableFont(font, AXIS_LIMITS, inplace=True, updateFontNames=False)

    rename_family(font)
    normalize_metrics(font)
    fix_instances(font)
    print(f"缩西文 ×{LATIN_SCALE}…")
    scale_latin(font)

    OUT_FONT.parent.mkdir(parents=True, exist_ok=True)
    subset.save_font(font, str(OUT_FONT), options)
    font.close()
    print(f"  {OUT_FONT.relative_to(ROOT)}  {OUT_FONT.stat().st_size / 1048576:.2f} MB")


def copy_license(source: Path) -> None:
    OUT_OFL.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, OUT_OFL)
    print(f"  {OUT_OFL.relative_to(ROOT)}  {OUT_OFL.stat().st_size} B")


def main() -> None:
    print(f"fontTools {fonttools_version}")
    build_font(fetch(FONT_URL, "NotoSerifSC[wght].ttf", FONT_SHA256))
    copy_license(fetch(OFL_URL, "OFL.txt", OFL_SHA256))


if __name__ == "__main__":
    main()
