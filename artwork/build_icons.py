#!/usr/bin/env python3
"""从两张大图派生 Android 资源（应用内 logo + 启动器图标）。

    python artwork/build_icons.py

## 唯一真源

`docs/images/logo_light.png` / `logo_dark.png`（1254x1254）—— 手工设计的位图，
**不由本脚本生成，也不在这里改几何**。本脚本只做机械的三件事：

1. 把圆角底板以外的白区抠成透明（原图四角是白底，直接塞进界面会露出一圈白边）。
2. 按目标尺寸重采样。
3. 启动器图标要把猫从底板里单独摘出来（自适应图标的前景层不能自带底板）。

## 产出

    app/src/main/res/drawable-xxxhdpi/ic_app_logo_light.png        336（= 84dp @4x）
    app/src/main/res/drawable-xxxhdpi/ic_app_logo_dark.png         336
    app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png     432（= 108dp @4x）
    app/src/main/res/mipmap-night-xxxhdpi/ic_launcher_foreground.png
    app/src/main/res/mipmap-xxxhdpi/ic_launcher_monochrome.png     432
    app/src/main/res/drawable-xxxhdpi/ic_stat_download.png          96（= 24dp @4x，通知栏小图标）
    docs/images/logo_{light,dark}_256.png                          README 头图

## 为什么前景层出两份

猫压在底板上，边缘那圈反锯齿像素混的是**底板色**：深色底板的描边是深蓝的，
浅色底板的是近白的。拿深色版那一份放到近白底上，猫就套了一圈深蓝描边。
所以两份各自从同色的原始版本里摘，分别落到 `mipmap-xxxhdpi`（浅）与
`mipmap-night-xxxhdpi`（深），由系统的深浅色模式选一份。

## 抠白边的做法

底板之外的纯白与底板色之间是一条 20px 宽的软过渡（渲染糊的，不是设计的阴影：
剖面单调，没有暗谷）。过渡像素是白与底板色的线性混合，所以按两个端点反解出
**覆盖率**即可得到 alpha，比按颜色阈值硬切干净，不会留一圈半透明白。

底板内部（猫、书、阴影）离 白<->底板 这条连线很远，用「残差」筛掉，不参与反解，
原样保留 —— 这一步不能省：猫本身就是奶白色，按颜色键控会把猫一起抠掉。

## 通知栏小图标为什么要单独出一份

启动器那两份是 **108 单位的画布、主体只占 56 单位**（自适应图标的标准留白）。
系统把 `Notification.smallIcon` 按 **24dp** 画，直接复用那一份的话，猫只有约 12dp 高，
挖空的五官各约 1.5dp —— 在状态栏里就是一团糊。所以同一份剪影再铺进 24 单位画布、
主体取 22，内容占比从 49% 提到 92%。素材是同一份，没有第二个真源。
"""

from __future__ import annotations

import sys
from collections import deque
from pathlib import Path

try:
    import numpy as np
    from PIL import Image
except ImportError:
    sys.exit("需要 numpy 与 Pillow：pip install numpy pillow")

ROOT = Path(__file__).resolve().parent.parent
MASTERS = {
    "light": ROOT / "docs/images/logo_light.png",
    "dark": ROOT / "docs/images/logo_dark.png",
}
RES = ROOT / "app/src/main/res"

WHITE = np.array([255.0, 255.0, 255.0])

# 底板边缘那条软过渡的宽度（原图像素）。见 strip_plate 的说明。
EDGE_BAND = 24

# 边缘 alpha 过渡带的覆盖率宽度。越小边缘越锐；0.3 落在「还原正常反锯齿」上。
EDGE_WINDOW = 0.3

# 判定「这块是底板而不是猫」时允许的残差（原图色阶）。
ON_LINE_RESIDUAL = 7.0

# 判定「这块是猫而不是底板」时要求的最小色差。底板噪声在 2 以内，
# 而猫身上的阴影离底板约 8，必须判成实心 —— 阴影是原图的一部分，
# 挖掉它猫就是浮在空中的。
SUBJECT_DISTANCE = 5.0

# 前景层画布（自适应图标标准 108dp 画布）里猫占多高。108 的画布系统只露中央 72，
# 圆形遮罩半径 36。56 算下来整个主体（含阴影）离中心最远约 31.5 —— 留出一圈边，
# 不贴着遮罩。曾经取 64，那时半径 36.1 正好顶满圆边，看上去像撑破了图标。
LAUNCHER_SUBJECT_H = 56.0
LAUNCHER_CANVAS = 108.0

HEADER_PX = 336  # 84dp @ xxxhdpi
LAUNCHER_PX = 432  # 108dp @ xxxhdpi
# README 头图。主图 1254² 直接嵌进 README 是 1MB 一张，压到 256 只剩几十 KB，
# 缩到 180px 显示根本看不出差别。
README_PX = 256

# 通知栏小图标。系统按 24dp 画，所以 24dp @ xxxhdpi = 96px。
NOTIF_PX = 96
NOTIF_CANVAS = 24.0
# 主体取 22/24 —— 与状态栏图标的惯例一致，四周留一圈，贴满会顶到状态栏的边。
NOTIF_SUBJECT_H = 22.0

# 前景层落到哪个密度桶：浅色版是默认档，深色版走 -night（由系统深浅色选）。
FOREGROUND_DIRS = {"light": "mipmap-xxxhdpi", "dark": "mipmap-night-xxxhdpi"}


def load(variant: str) -> np.ndarray:
    return np.asarray(Image.open(MASTERS[variant]).convert("RGB")).astype(np.float64)


def plate_color(im: np.ndarray) -> np.ndarray:
    """底板色。取四边中点附近的窄条取中位数 —— 既避开圆角，也避开中间的猫。"""
    h, w, _ = im.shape
    strips = np.vstack([
        im[4:16, 400:900].reshape(-1, 3),
        im[h - 16:h - 4, 400:900].reshape(-1, 3),
        im[400:900, 4:16].reshape(-1, 3),
        im[400:900, w - 16:w - 4].reshape(-1, 3),
    ])
    return np.median(strips, axis=0)


def flood_from_border(seed: np.ndarray) -> np.ndarray:
    """从画布四边向内做四连通洪水填充 —— 只有跟边连通的才算「外面」。"""
    h, w = seed.shape
    seen = np.zeros((h, w), bool)
    queue: deque[tuple[int, int]] = deque()
    for x in range(w):
        for y in (0, h - 1):
            if seed[y, x] and not seen[y, x]:
                seen[y, x] = True
                queue.append((y, x))
    for y in range(h):
        for x in (0, w - 1):
            if seed[y, x] and not seen[y, x]:
                seen[y, x] = True
                queue.append((y, x))
    while queue:
        y, x = queue.popleft()
        for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            ny, nx = y + dy, x + dx
            if 0 <= ny < h and 0 <= nx < w and seed[ny, nx] and not seen[ny, nx]:
                seen[ny, nx] = True
                queue.append((ny, nx))
    return seen


def dilate(mask: np.ndarray, iterations: int) -> np.ndarray:
    for _ in range(iterations):
        grown = mask.copy()
        grown[1:, :] |= mask[:-1, :]
        grown[:-1, :] |= mask[1:, :]
        grown[:, 1:] |= mask[:, :-1]
        grown[:, :-1] |= mask[:, 1:]
        mask = grown
    return mask


def strip_plate(im: np.ndarray, plate: np.ndarray) -> tuple[Image.Image, np.ndarray]:
    """去掉底板以外的白区。返回带 alpha 的 RGBA，以及「底板内部」的掩码。

    掩码要一起交出去：下一步从底板里摘猫时只有底板内部才谈得上前景，
    否则四角那几颗没被洪水填满的过渡像素会被当成猫一起摘进来。

    ## 过渡带为什么要往外扩 [EDGE_BAND] 像素

    只按「残差 < [ON_LINE_RESIDUAL]」判定的话，那条 20px 软过渡会被判成
    「不是底板也不是白」而整条保留成不透明，深色版压到浅色卡片上就浮出一圈
    灰蓝光晕。所以过渡带取**跟白区连通之后往外扩 EDGE_BAND 像素**，带内一律
    按覆盖率给 alpha。扩这么大是安全的：猫离底板边界最近也有 200px 以上。

    扩到带内的像素一律换成纯底板色 —— 保留原色的话，半透明的过渡像素会带着
    混进去的白，等于在边缘又描了一圈白。
    """
    direction = plate - WHITE
    target = im - WHITE
    coverage = (target @ direction) / (direction @ direction)
    residual = np.linalg.norm(target - coverage[..., None] * direction, axis=2)
    on_line = residual < ON_LINE_RESIDUAL  # 落在 白<->底板 连线上 = 底板或其边缘

    outside = flood_from_border(on_line & (coverage < 0.5))
    ring = dilate(outside, EDGE_BAND) & ~outside

    alpha = np.ones(coverage.shape)
    alpha[outside] = 0.0
    # 软过渡太宽（20px，缩到 84dp 还剩 5px），直接拿来当 alpha 就是一圈糊边。
    # 取覆盖率 50% 处为边界、只留 EDGE_WINDOW 宽的过渡，还原成正常反锯齿的边缘。
    alpha[ring] = np.clip((coverage[ring] - 0.5) / EDGE_WINDOW + 0.5, 0.0, 1.0)

    rgb = im.copy()
    rgb[outside | ring] = plate
    inside = ~dilate(outside, EDGE_BAND)
    return Image.fromarray(np.dstack([rgb, alpha * 255.0]).astype(np.uint8), "RGBA"), inside


def subject_alpha(im: np.ndarray, plate: np.ndarray, inside: np.ndarray) -> np.ndarray:
    """从底板里摘出前景（猫 / 书 / 阴影）。

    ⚠️ 必须限定在 [inside] 内。底板之外的过渡像素离底板色很远（那是白混进来的），
    不设这道闸就会被当成前景，前景层于是多出一圈到画布边缘的亮边。
    """
    far = np.abs(im - plate).max(axis=2) > SUBJECT_DISTANCE
    return np.where(inside & far, 1.0, 0.0)


def place_on_canvas(
    art: Image.Image,
    subject_h: float,
    canvas_units: float = LAUNCHER_CANVAS,
    canvas_px: int = LAUNCHER_PX,
) -> Image.Image:
    """把前景放进正方形画布，主体占 subject_h 单位。

    画布默认是启动器那套 108 单位 / 432px；通知栏小图标传 24 / 96 覆盖，
    见模块头部那段说明。

    ## 水平按重心对齐，不按外接框

    猫的尾巴朝右下伸出去，把外接框撑宽了 —— 外接框居中时头与身体的重心落在
    圆心左边约 2.5%，看上去整体偏左。所以水平位置按**不透明像素的重心**对齐，
    把尾巴让到右边那块空白里。垂直仍按外接框居中：下方的阴影与尾巴本来就重，
    再按重心压上去会把猫顶得太高。
    """
    scale = subject_h / canvas_units * canvas_px / art.height
    size = (max(1, round(art.width * scale)), max(1, round(art.height * scale)))
    art = art.resize(size, Image.LANCZOS)

    ys, xs = np.nonzero(np.asarray(art)[..., 3] > 127)
    left = round(canvas_px / 2 - xs.mean())
    top = (canvas_px - size[1]) // 2
    out = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    out.paste(art, (left, top), art)
    return out


def main() -> None:
    header_dir = RES / "drawable-xxxhdpi"
    header_dir.mkdir(parents=True, exist_ok=True)

    subjects: dict[str, tuple[np.ndarray, np.ndarray, tuple[int, int, int, int]]] = {}
    for variant in ("light", "dark"):
        im = load(variant)
        plate = plate_color(im)
        art, inside = strip_plate(im, plate)
        art.resize((HEADER_PX, HEADER_PX), Image.LANCZOS).save(
            header_dir / f"ic_app_logo_{variant}.png"
        )
        art.resize((README_PX, README_PX), Image.LANCZOS).save(
            ROOT / f"docs/images/logo_{variant}_{README_PX}.png"
        )
        rgb = np.asarray(art.convert("RGB")).astype(np.float64)
        alpha = subject_alpha(rgb, plate, inside)
        ys, xs = np.where(alpha > 0.5)
        box = (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)
        subjects[variant] = (rgb, alpha, box)
        print(f"ic_app_logo_{variant}.png                 plate={plate.astype(int)}")

    for variant, (rgb, alpha, box) in subjects.items():
        out_dir = RES / FOREGROUND_DIRS[variant]
        out_dir.mkdir(parents=True, exist_ok=True)
        subject = Image.fromarray(
            np.dstack([rgb, alpha * 255.0]).astype(np.uint8), "RGBA"
        ).crop(box)
        place_on_canvas(subject, LAUNCHER_SUBJECT_H).save(
            out_dir / "ic_launcher_foreground.png"
        )
        print(f"{FOREGROUND_DIRS[variant]}/ic_launcher_foreground.png  "
              f"subject={box[2] - box[0]}x{box[3] - box[1]}")

    # monochrome 层（API 33+ 的主题化图标）只有一份，没有深浅之分。
    # 系统会把颜色全部拍平成主题色、只留 alpha，所以这一层只能有一个填充色；
    # 五官挖成洞，剪影才认得出是只猫而不是一坨。
    rgb, alpha, box = subjects["dark"]
    ink = alpha.copy()
    ink[rgb.max(axis=2) < 110] = 0.0  # 眼睛与鼻子是近黑色，书和猫都远亮于此
    glyph = Image.fromarray(
        np.dstack([np.full_like(rgb, 255.0), ink * 255.0]).astype(np.uint8), "RGBA"
    ).crop(box)

    place_on_canvas(glyph, LAUNCHER_SUBJECT_H).save(
        RES / "mipmap-xxxhdpi/ic_launcher_monochrome.png"
    )
    print("mipmap-xxxhdpi/ic_launcher_monochrome.png")

    # 通知栏小图标。与上面那份**同源不同画布**，理由见模块头部。
    place_on_canvas(glyph, NOTIF_SUBJECT_H, NOTIF_CANVAS, NOTIF_PX).save(
        RES / "drawable-xxxhdpi/ic_stat_download.png"
    )
    print(f"drawable-xxxhdpi/ic_stat_download.png  {NOTIF_PX}x{NOTIF_PX}")


if __name__ == "__main__":
    main()
