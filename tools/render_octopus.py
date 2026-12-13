"""
把 mascot.svg 渲染成 PNG 图标。

为什么不用浏览器截图：这台机器的 Edge headless 起不来 --screenshot（无输出、exit 2）。
而这个 SVG 本身就是**像素画** —— 945 个 10x10 的 <rect> 拼出来的，
所以直接解析矩形、自己填像素，比任何截图/栅格化工具都准确：
没有抗锯齿误差，也不会因为动画正好播到一半而偏移。

只依赖 zlib + struct，不需要 Pillow。

用法：
    python tools/render_octopus.py <mascot.svg> <输出目录>
然后手工把 octo-*.png 复制到 app/src/main/res/mipmap-*dpi/ic_launcher.png
（或参考记忆里的 install 步骤）。
"""
import io
import os
import re
import struct
import sys
import zlib

SVG = sys.argv[1] if len(sys.argv) > 1 else \
    'assets/mascot.svg'
OUT = sys.argv[2] if len(sys.argv) > 2 else 'build/octopus'
os.makedirs(OUT, exist_ok=True)

svg = io.open(SVG, encoding='utf-8').read()

# 只取 frameA：frameB 是同一只章鱼的另一个像素帧，叠在一起会重影
start = svg.index('<g class="frameA">')
end = svg.index('<g class="frameB">')
frame = svg[start:end]

rects = re.findall(
    r'<rect x="(-?\d+)" y="(-?\d+)" width="(\d+)" height="(\d+)" fill="#([0-9a-fA-F]{6})"',
    frame,
)
rects = [(int(x), int(y), int(w), int(h), c.lower()) for x, y, w, h, c in rects]
print('rects:', len(rects))

# 内容 bbox 约 x[60,400] y[20,490]，取正方形并留出 adaptive icon 的安全边距
MINX, MINY, SIDE = -30.0, -5.0, 520.0


def render(size):
    """按目标边长直接渲染。每条边的像素位置由同一个公式 round 出来，
    相邻矩形的边界因此严丝合缝，不会出现透明缝。"""
    scale = size / SIDE
    buf = bytearray(size * size * 4)  # 全透明

    for (x, y, w, h, hexc) in rects:
        px0 = max(0, round((x - MINX) * scale))
        py0 = max(0, round((y - MINY) * scale))
        px1 = min(size, round((x + w - MINX) * scale))
        py1 = min(size, round((y + h - MINY) * scale))
        if px1 <= px0 or py1 <= py0:
            continue
        r = int(hexc[0:2], 16)
        g = int(hexc[2:4], 16)
        b = int(hexc[4:6], 16)
        row = bytes((r, g, b, 255)) * (px1 - px0)
        for yy in range(py0, py1):
            off = (yy * size + px0) * 4
            buf[off:off + len(row)] = row
    return buf


def write_png(path, size, buf):
    raw = bytearray()
    stride = size * 4
    for y in range(size):
        raw.append(0)  # filter type 0
        raw += buf[y * stride:(y + 1) * stride]

    def chunk(tag, data):
        c = struct.pack('>I', len(data)) + tag + data
        return c + struct.pack('>I', zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b'\x89PNG\r\n\x1a\n'
    png += chunk(b'IHDR', struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0))
    png += chunk(b'IDAT', zlib.compress(bytes(raw), 9))
    png += chunk(b'IEND', b'')
    io.open(path, 'wb').write(png)


def downscale(buf, src, dst):
    """面积平均缩小。忽略全透明像素，否则边缘会被拉黑。"""
    ratio = src / dst
    out = bytearray(dst * dst * 4)
    for y in range(dst):
        y0 = int(y * ratio)
        y1 = max(y0 + 1, int((y + 1) * ratio))
        for x in range(dst):
            x0 = int(x * ratio)
            x1 = max(x0 + 1, int((x + 1) * ratio))
            r = g = b = a = n = 0
            for yy in range(y0, min(y1, src)):
                base = (yy * src) * 4
                for xx in range(x0, min(x1, src)):
                    o = base + xx * 4
                    al = buf[o + 3]
                    if al == 0:
                        continue
                    r += buf[o]
                    g += buf[o + 1]
                    b += buf[o + 2]
                    a += al
                    n += 1
            if n:
                o = (y * dst + x) * 4
                out[o] = r // n
                out[o + 1] = g // n
                out[o + 2] = b // n
                out[o + 3] = a // n
    return out


base = render(512)
write_png(OUT + '/octo-512.png', 512, base)
print('512 done')

for s in (192, 144, 96, 72, 48):
    write_png('%s/octo-%d.png' % (OUT, s), s, downscale(base, 512, s))
    print(s, 'done')
