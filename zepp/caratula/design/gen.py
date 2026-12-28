"""Carátula M3 Expressive para el Bip Max (432×514): genera las imágenes, la distribución y las maquetas.

    python design/gen.py   → assets/ del proyecto, watchface/layout.js y design/maqueta*.png

La hora y la fecha van del lado derecho (con chamarra o manga larga se ve esa mitad); clima, sol y
lo demás a la izquierda. Cinco espacios editables y cuatro temas de color (editables en el reloj).
Tipografía: Google Sans Flex (OFL), se baja a %LOCALAPPDATA%/jjas-zepp-build/fonts (no va al repo).
"""
import json
import math
import os
import shutil
from PIL import Image, ImageDraw, ImageFont

W, H = 432, 514
SS = 4  # supersampling para bordes suaves
HERE = os.path.dirname(os.path.abspath(__file__))
PROJ = os.path.dirname(HERE)
ASSETS = os.path.join(PROJ, 'assets')
FONT = os.path.join(os.environ.get('LOCALAPPDATA', ''), 'jjas-zepp-build', 'fonts', 'GoogleSansFlex.ttf')

# Tonos claros de M3 sobre negro: (fondo de la forma, texto sobre ella)
MINT = ((0xBF, 0xE3, 0xBC), (0x1E, 0x3A, 0x22))
CREAM = ((0xF6, 0xE2, 0xB0), (0x45, 0x34, 0x0A))
PINK = ((0xF5, 0xC6, 0xC6), (0x5A, 0x1A, 0x1A))
LILAC = ((0xD3, 0xC6, 0xF5), (0x2E, 0x23, 0x55))
SKY = ((0xBF, 0xE1, 0xEF), (0x0E, 0x33, 0x40))
PEACH = ((0xF8, 0xCB, 0xA6), (0x55, 0x2A, 0x0C))
DIM = (0x9A, 0xA4, 0x9A)
HORIZON = (0x5A, 0x5A, 0x50)
SUN = (0xF4, 0xB1, 0x6B)
CORAL = ((0xF2, 0x9C, 0x92), (0x55, 0x12, 0x10))  # pila baja si el espacio ya es rosa
RING = 1.35  # el círculo de la pila es un poco más grande que los demás íconos
PILLS = ('wide', 'right', 'left')  # donde los pasos se llenan hacia la meta
UVB = 66  # la estrella del UV junto a la hora (durazno: el color del sol)

# Temas: color de la hora y de cada espacio
THEMES = [
    dict(name='Menta', time=MINT, cookie=CREAM, wide=MINT, left=PINK, burst=LILAC, right=SKY),
    dict(name='Lavanda', time=LILAC, cookie=PINK, wide=LILAC, left=SKY, burst=CREAM, right=MINT),
    dict(name='Cielo', time=SKY, cookie=MINT, wide=SKY, left=CREAM, burst=PINK, right=LILAC),
    dict(name='Durazno', time=PEACH, cookie=SKY, wide=PEACH, left=LILAC, burst=MINT, right=PINK),
]


def tonal(name, acc, cont, mid, low=((0x3B, 0x1D, 0x1B), (0xFF, 0xB4, 0xAB))):
    """Estilo tonal (como el Pixel Watch): un solo color en tres tonos. Cifras e íconos brillantes
    (acc) sobre formas oscuras teñidas (cont); avance, arco del sol y adornos en el tono medio (mid)."""
    a = (cont, acc)
    return dict(name=name, time=(acc, cont), cookie=a, wide=a, left=a, burst=a, right=a, uv=a,
                mid=mid, arc=mid, spark=mid, low=low)


# Después de los cuatro de colores (así no cambia el que ya tienes elegido)
THEMES += [
    tonal('Lima', (0xC2, 0xF5, 0x4A), (0x1B, 0x24, 0x1C), (0x92, 0xB8, 0xAC)),
    tonal('Arena', (0xFF, 0xD3, 0xBE), (0x2C, 0x22, 0x1F), (0xE6, 0xB0, 0x98)),
    tonal('Menta tonal', (0xA8, 0xF0, 0xD0), (0x17, 0x25, 0x22), (0x7C, 0xC4, 0xB0)),
    tonal('Lavanda tonal', (0xD8, 0xC8, 0xFF), (0x23, 0x1F, 0x2E), (0xA9, 0x9A, 0xE0)),
    tonal('Azul', (0xA8, 0xC8, 0xFF), (0x19, 0x20, 0x2C), (0x84, 0xA2, 0xD4)),
    # En el vino la pila baja va en ámbar (el rosa no se notaría)
    tonal('Vino', (0xFF, 0xB3, 0xBA), (0x2D, 0x1B, 0x1E), (0xD4, 0x8C, 0x94), low=((0x3A, 0x2B, 0x12), (0xFF, 0xC8, 0x6B))),
]

# Distribución (la misma usa watchface/index.js vía layout.js)
TOP = 18  # margen de arriba (esquinas redondeadas del Bip Max)
RX, RW = 226, 184  # columna derecha (termina en 410: margen de 22)
LX, LW = 22, 190   # columna izquierda
SLOTS = {
    'cookie': dict(box=(LX + 6, TOP + 14, 178, 178), shape='cookie', size=40, icon=44, layout='v'),
    'left': dict(box=(LX, 414, 114, 60), shape='pill', size=26, icon=26, layout='h', pad=12),  # angosto: 3 cifras caben
    'burst': dict(box=(140, 406, 74, 74), shape='burst', size=22, icon=20, layout='v'),  # solo datos cortos (estrés, uv, temp, bat, hum, heart)
    'wide': dict(box=(RX, 344, RW, 58), shape='pill', size=28, icon=28, layout='h'),
    'right': dict(box=(RX, 414, RW, 60), shape='pill', size=30, icon=28, layout='h'),
}
TIME_SIZE = 154
ARC = dict(x=LX, y=228, w=LW, h=90)


def font(size, wght=650, rond=100, wdth=100):
    if size * 1 >= 140:
        wdth = 92  # la hora: un poco angosta para que quepan dos cifras grandes en la columna
    f = ImageFont.truetype(FONT, size * SS)
    f.set_variation_by_axes([min(144, size), wdth, wght, rond, 0])
    return f


def canvas(w, h):
    return Image.new('RGBA', (int(w * SS), int(h * SS)), (0, 0, 0, 0))


def down(img):
    return img.resize((max(1, img.width // SS), max(1, img.height // SS)), Image.LANCZOS)


def polar(cx, cy, r, lobes, amp, steps=720):
    return [((cx + r * (1 + amp * math.cos(lobes * t)) * math.cos(t)) * SS,
             (cy + r * (1 + amp * math.cos(lobes * t)) * math.sin(t)) * SS)
            for t in (2 * math.pi * i / steps for i in range(steps))]


def sparkle(d, cx, cy, r, color):
    pts = []
    for i in range(720):
        t = 2 * math.pi * i / 720
        x = math.copysign(abs(math.cos(t)) ** 2.4, math.cos(t))
        y = math.copysign(abs(math.sin(t)) ** 2.4, math.sin(t))
        pts.append(((cx + r * x) * SS, (cy + r * y) * SS))
    d.polygon(pts, fill=color)


def wave_img(w, h, amp, periods, width, color):
    im = canvas(w, h)
    d = ImageDraw.Draw(im)
    x0, x1, y = width, w - width, h / 2
    pts = [((x0 + (x1 - x0) * i / 200) * SS, (y + amp * math.sin(2 * math.pi * periods * i / 200)) * SS) for i in range(201)]
    d.line(pts, fill=color, width=width * SS, joint='curve')
    for px, py in (pts[0], pts[-1]):
        r = width * SS / 2
        d.ellipse([px - r, py - r, px + r, py + r], fill=color)
    return down(im)


def week_wave_img(w, h, done, color):
    """La onda partida en 7 días: los que pasaron en color fuerte, hoy un poco menos, lo que falta tenue."""
    im = canvas(w, h)
    d = ImageDraw.Draw(im)
    lw = 5
    x0, x1, cy = lw, w - lw, h / 2
    seg, gap = (x1 - x0) / 7, 5
    for i in range(7):
        a, b = x0 + i * seg + gap / 2, x0 + (i + 1) * seg - gap / 2
        k = 1 if i < done - 1 else .8 if i == done - 1 else .28
        col = tuple(int(v * k) for v in color)
        pts = [((a + (b - a) * j / 40) * SS, (cy + 6 * math.sin(2 * math.pi * 2.5 * ((a + (b - a) * j / 40) - x0) / (x1 - x0))) * SS) for j in range(41)]
        d.line(pts, fill=col, width=lw * SS, joint='curve')
        for px, py in (pts[0], pts[-1]):
            r = lw * SS / 2
            d.ellipse([px - r, py - r, px + r, py + r], fill=col)
    return down(im)


def ring_img(size, level, color):
    """Pila en círculo: el aro se vacía y en medio un rayito."""
    im = canvas(size, size)
    d = ImageDraw.Draw(im)
    lw = max(3, round(size * .12))
    box = [lw / 2 * SS, lw / 2 * SS, (size - lw / 2) * SS, (size - lw / 2) * SS]
    d.arc(box, 0, 360, fill=color + (70,), width=lw * SS)
    if level > 0:
        d.arc(box, -90, -90 + 360 * level / 100, fill=color, width=lw * SS)
    s = size * SS / 40
    c = size * SS / 2
    d.polygon([(c + 2 * s, c - 11 * s), (c - 6 * s, c + 2 * s), (c, c + 2 * s), (c - 2 * s, c + 11 * s), (c + 6 * s, c - 2 * s), (c, c - 2 * s)], fill=color)
    return down(im)


def pill_fill(w, h, color, frac):
    """La parte llena de la píldora de pasos (avance hacia la meta)."""
    full = shape_img('pill', w, h, color)
    mask = Image.new('L', full.size, 0)
    ImageDraw.Draw(mask).rectangle([0, 0, int(round(w * frac)), h], fill=255)
    out = Image.new('RGBA', full.size, (0, 0, 0, 0))
    out.paste(full, (0, 0), mask)
    return out


def shape_img(kind, w, h, color):
    im = canvas(w, h)
    d = ImageDraw.Draw(im)
    if kind == 'pill':
        d.rounded_rectangle([0, 0, w * SS - 1, h * SS - 1], radius=h * SS // 2, fill=color)
    elif kind == 'cookie':
        d.polygon(polar(w / 2, h / 2, w / 2 / 1.075, 9, 0.07), fill=color)
    elif kind == 'burst':
        d.polygon(polar(w / 2, h / 2, w / 2 / 1.13, 8, 0.12), fill=color)
    return down(im)


def outline_img(w, h, color, width, radius):
    im = canvas(w, h)
    ImageDraw.Draw(im).rounded_rectangle([0, 0, w * SS - 1, h * SS - 1], radius=radius * SS, outline=color, width=width * SS)
    return down(im)


def glyph_set(items, size, color, wght=700, tab=False):
    """Imágenes del mismo alto y línea base; los dígitos de ancho fijo (la hora no baila)."""
    f = font(size, wght=wght)
    tmp = ImageDraw.Draw(Image.new('L', (1, 1)))
    sample = '0123456789' + ''.join(items.values())
    top = min(tmp.textbbox((0, 0), c, font=f, anchor='ls')[1] for c in sample if c.strip())
    bot = max(tmp.textbbox((0, 0), c, font=f, anchor='ls')[3] for c in sample if c.strip())
    pad = SS * 2
    h = bot - top + 2 * pad
    digw = max(tmp.textlength(c, font=f) for c in '0123456789')
    out = {}
    for key, txt in items.items():
        w = digw if (tab and len(txt) == 1 and txt.isdigit()) else tmp.textlength(txt, font=f)
        w = int(math.ceil(w)) + 2 * pad
        im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
        ImageDraw.Draw(im).text((w / 2, pad - top), txt, font=f, fill=color, anchor='ms')
        out[key] = down(im)
    return out


DIGITS = {str(i): str(i) for i in range(10)}


def pad_to(imgs, width, align='center'):
    """Mismo ancho para todas (IMG_LEVEL / IMG_WEEK no centran): texto centrado o a la derecha."""
    out = {}
    for k, im in imgs.items():
        c = Image.new('RGBA', (width, im.size[1]), (0, 0, 0, 0))
        x = (width - im.size[0]) // 2 if align == 'center' else width - im.size[0]
        c.alpha_composite(im, (max(0, x), 0))
        out[k] = c
    return out


def icon(kind, size, color):
    S = size * SS
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    c = S / 2
    lw = max(2, int(S * 0.1))
    if kind == 'step':
        d.ellipse([S * .12, S * .30, S * .42, S * .78], fill=color)
        d.ellipse([S * .16, S * .80, S * .38, S * .96], fill=color)
        d.ellipse([S * .56, S * .06, S * .86, S * .54], fill=color)
        d.ellipse([S * .60, S * .56, S * .82, S * .72], fill=color)
    elif kind == 'heart':
        pts = []
        for i in range(360):
            t = 2 * math.pi * i / 360
            x = 16 * math.sin(t) ** 3
            y = 13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t)
            pts.append((c + x * S / 36, c * 0.96 - y * S / 36))
        d.polygon(pts, fill=color)
    elif kind == 'cal':
        pts = []
        for i in range(361):
            t = math.pi * 2 * i / 360
            r = 0.30 * (1 - 0.55 * math.sin(t / 2) ** 8)
            pts.append((c + S * r * math.sin(t), S * 0.62 - S * 0.34 * math.cos(t) * (1.35 if math.cos(t) > 0 else 1)))
        d.polygon(pts, fill=color)
    elif kind == 'bat':
        d.rounded_rectangle([S * .06, S * .28, S * .84, S * .72], radius=S * .1, outline=color, width=lw)
        d.rectangle([S * .17, S * .39, S * .62, S * .61], fill=color)
        d.rounded_rectangle([S * .86, S * .40, S * .96, S * .60], radius=S * .03, fill=color)
    elif kind == 'hum':
        pts = []
        for i in range(361):
            t = 2 * math.pi * i / 360
            pts.append((c + S * .3 * math.sin(t) * abs(math.sin(t / 2)) ** 1.2, S * .58 - S * .4 * math.cos(t) * (1 if math.cos(t) > 0 else .75)))
        d.polygon(pts, fill=color)
    elif kind == 'dist':
        d.ellipse([S * .2, S * .06, S * .8, S * .66], fill=color)
        d.polygon([(S * .24, S * .46), (S * .76, S * .46), (c, S * .96)], fill=color)
        d.ellipse([S * .38, S * .24, S * .62, S * .48], fill=(0, 0, 0, 0))
    elif kind == 'temp':
        d.rounded_rectangle([S * .38, S * .06, S * .62, S * .66], radius=S * .12, outline=color, width=lw)
        d.ellipse([S * .26, S * .56, S * .74, S * .96], fill=color)
        d.rectangle([S * .46, S * .3, S * .54, S * .7], fill=color)
    elif kind == 'uv':
        d.text((c, c), 'UV', font=font(int(size * 0.62), wght=800), fill=color, anchor='mm')
    elif kind == 'stress':
        pts = [(.06, .55), (.28, .55), (.4, .2), (.58, .85), (.7, .45), (.94, .45)]
        d.line([(S * x, S * y) for x, y in pts], fill=color, width=lw, joint='curve')
    return down(im)


# Zepp: índice del clima → (dibujo, nombre)
WEATHER = [
    ('cloud', 'Nublado'), ('rain', 'Chubascos'), ('snow', 'Chubascos de nieve'), ('sun', 'Soleado'),
    ('cloud', 'Cubierto'), ('rain', 'Lluvia ligera'), ('snow', 'Nieve ligera'), ('rain', 'Lluvia'),
    ('snow', 'Nieve'), ('snow', 'Nevada fuerte'), ('rain', 'Lluvia fuerte'), ('fog', 'Tolvanera'),
    ('snow', 'Aguanieve'), ('fog', 'Niebla'), ('fog', 'Bruma'), ('storm', 'Tormenta'),
    ('snow', 'Tormenta de nieve'), ('fog', 'Polvo'), ('rain', 'Lluvia intensa'), ('storm', 'Lluvia y granizo'),
    ('storm', 'Tormenta y granizo'), ('rain', 'Aguacero'), ('fog', 'Polvo'), ('fog', 'Tormenta de arena'),
    ('rain', 'Aguacero'), ('unknown', 'Sin datos'), ('cloudnight', 'Nublado'), ('rain', 'Chubascos'),
    ('moon', 'Despejado'),
]


def weather_icon(kind, size, color):
    S = size * SS
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    lw = max(2, int(S * 0.07))

    def sun(cx, cy, r):
        rr = r * 0.45
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], outline=color, width=lw)
        for i in range(8):
            t = 2 * math.pi * i / 8
            d.line([(cx + r * .68 * math.cos(t), cy + r * .68 * math.sin(t)), (cx + r * .95 * math.cos(t), cy + r * .95 * math.sin(t))], fill=color, width=lw)

    def cloud(y0):
        d.ellipse([S * .14, y0 + S * .16, S * .46, y0 + S * .44], fill=color)
        d.ellipse([S * .32, y0 + S * .02, S * .72, y0 + S * .42], fill=color)
        d.ellipse([S * .56, y0 + S * .14, S * .88, y0 + S * .44], fill=color)
        d.rectangle([S * .30, y0 + S * .28, S * .72, y0 + S * .44], fill=color)

    def moon(cx, cy, r):
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color)
        d.ellipse([cx - r * .35, cy - r * 1.1, cx + r * 1.5, cy + r * .5], fill=(0, 0, 0, 0))

    if kind == 'sun':
        sun(S / 2, S / 2, S * .48)
    elif kind == 'moon':
        moon(S * .5, S * .5, S * .36)
    elif kind == 'cloud':
        cloud(S * .2)
    elif kind == 'cloudnight':
        moon(S * .62, S * .3, S * .2)
        cloud(S * .24)
    elif kind in ('rain', 'snow', 'storm'):
        cloud(S * .02)
        for x in (.3, .5, .7):
            if kind == 'rain':
                d.line([(S * x, S * .58), (S * (x - .06), S * .82)], fill=color, width=lw)
            elif kind == 'snow':
                r = S * .045
                d.ellipse([S * x - r, S * .68 - r, S * x + r, S * .68 + r], fill=color)
        if kind == 'storm':
            d.polygon([(S * .52, S * .5), (S * .38, S * .74), (S * .5, S * .74), (S * .44, S * .96), (S * .64, S * .66), (S * .52, S * .66), (S * .6, S * .5)], fill=color)
    elif kind == 'fog':
        for y, (a, b) in zip((.32, .5, .68), ((.14, .86), (.22, .9), (.1, .78))):
            d.line([(S * a, S * y), (S * b, S * y)], fill=color, width=int(lw * 1.4))
    else:
        d.text((S / 2, S / 2), '?', font=font(int(size * .7), wght=800), fill=color, anchor='mm')
    return down(im)


ICONS = ['step', 'heart', 'cal', 'bat', 'uv', 'hum', 'dist', 'temp', 'stress']
UNITS = {'km': ' km', 'pct': '%', 'deg': '°'}
LABELS = {'step': 'pasos', 'heart': 'lpm', 'cal': 'kcal', 'bat': 'batería', 'uv': 'índice UV', 'hum': 'humedad', 'dist': 'km', 'temp': 'temperatura', 'stress': 'estrés'}
WEEK = ['LUN', 'MAR', 'MIÉ', 'JUE', 'VIE', 'SÁB', 'DOM']

saved = {}  # ruta relativa → imagen (para componer la maqueta)


def save(img, rel):
    saved[rel] = img
    for plat in ('common.s', 'common.w432-s'):
        path = os.path.join(ASSETS, plat, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def save_set(prefix, imgs):
    for k, im in imgs.items():
        save(im, f'{prefix}/{k}.png')


def build_assets():
    shutil.rmtree(ASSETS, ignore_errors=True)
    # Comunes a todos los temas
    save_set('sun', glyph_set(dict(DIGITS, colon=':'), 24, DIM, wght=600))
    im = canvas(24, 24)
    ImageDraw.Draw(im).ellipse([SS, SS, 23 * SS, 23 * SS], fill=SUN)
    save(down(im), 'deco/sun.png')
    im = canvas(24, 24)
    dm = ImageDraw.Draw(im)
    dm.ellipse([3 * SS, 3 * SS, 21 * SS, 21 * SS], fill=LILAC[0])
    dm.ellipse([9 * SS, 0, 27 * SS, 16 * SS], fill=(0, 0, 0, 0))
    save(down(im), 'deco/moon.png')
    # Sin teléfono: la estrellita chica se vuelve ✕ «sin cel» (encima de ella)
    nc = canvas(110, 28)
    dn = ImageDraw.Draw(nc)
    dn.ellipse([0, 0, 28 * SS - 1, 28 * SS - 1], fill=PINK[0])
    dn.line([(9 * SS, 9 * SS), (19 * SS, 19 * SS)], fill=PINK[1], width=3 * SS)
    dn.line([(19 * SS, 9 * SS), (9 * SS, 19 * SS)], fill=PINK[1], width=3 * SS)
    dn.text((34 * SS, 14 * SS), 'sin cel', font=font(18, wght=650), fill=PINK[0], anchor='lm')
    save(down(nc), 'deco/nocel.png')
    save(Image.new('RGBA', (W, H), (0, 0, 0, 255)), 'bg/black.png')
    save(Image.new('RGBA', (W, H), (0, 0, 0, 0)), 'edit/fg.png')
    im = canvas(170, 44)
    ImageDraw.Draw(im).rounded_rectangle([0, 0, 170 * SS - 1, 44 * SS - 1], radius=22 * SS, fill=(0x2B, 0x30, 0x38))
    save(down(im), 'edit/tips.png')
    for slot, cfg in SLOTS.items():
        x, y, w, h = cfg['box']
        save(outline_img(w + 8, h + 8, (0xFF, 0xFF, 0xFF), 3, min(h, w) // 2 + 4), f'edit/{slot}_sel.png')
        save(outline_img(w + 8, h + 8, (0x80, 0x80, 0x80), 2, min(h, w) // 2 + 4), f'edit/{slot}_unsel.png')
        save(Image.new('RGBA', (w, h), (0, 0, 0, 0)), f'edit/{slot}_tap.png')
    # Siempre encendida: hora delgada y tenue
    save_set('aod', glyph_set(dict(DIGITS), TIME_SIZE, (0x8A, 0xA8, 0x88), wght=260, tab=True))

    for n, th in enumerate(THEMES):
        t = f't{n}'
        tc = th['time'][0]
        save_set(f'{t}/time', glyph_set(dict(DIGITS), TIME_SIZE, tc, wght=560, tab=True))
        dates = glyph_set(dict(DIGITS, **{f'w{i + 1}': w + ' ' for i, w in enumerate(WEEK)}), 32, tc, wght=720)
        weeks = {k: v for k, v in dates.items() if k.startswith('w')}
        dates.update(pad_to(weeks, max(v.size[0] for v in weeks.values()), 'right'))
        save_set(f'{t}/date', dates)
        for i in range(7):
            save(week_wave_img(150, 24, i + 1, tc), f'{t}/wave{i + 1}.png')
        # Arco del sol (durazno en los de colores, el tono medio en los tonales)
        im = canvas(ARC['w'], ARC['h'])
        d = ImageDraw.Draw(im)
        base = ARC['h'] - 6
        d.line([(0, base * SS), (ARC['w'] * SS, base * SS)], fill=HORIZON, width=2 * SS)
        pts = [(ARC['w'] * u * SS, (base + 6 - (ARC['h'] - 4) * math.exp(-((u - 0.5) ** 2) / 0.045)) * SS) for u in (i / 200 for i in range(201))]
        d.line(pts, fill=th.get('arc', PEACH[0]), width=3 * SS, joint='curve')
        save(down(im), f'{t}/arc.png')
        # El UV junto a la hora (antes, la estrella grande): estrella con «UV» y la cifra
        ub, uf = th.get('uv', PEACH)
        im = shape_img('burst', UVB, UVB, ub)
        ImageDraw.Draw(im).text((UVB / 2, 17), 'UV', font=ImageFont.truetype(FONT, 13), fill=uf, anchor='mm')
        save(im, f'{t}/uvb/bg.png')
        save_set(f'{t}/uvb', glyph_set(dict(DIGITS, none='-'), 25, uf, wght=760))
        for name, r, col in (('spark_small', 10, th.get('spark', th['burst'][0])),):
            im = canvas(2 * r + 2, 2 * r + 2)
            sparkle(ImageDraw.Draw(im), r + 1, r + 1, r, col)
            save(down(im), f'{t}/{name}.png')
        for slot, cfg in SLOTS.items():
            bg, fg = th[slot]
            x, y, w, h = cfg['box']
            p = f'{t}/{slot}'
            save(shape_img(cfg['shape'], w, h, bg), f'{p}/bg.png')
            save_set(p, glyph_set(dict(DIGITS, dot='.', minus='-', none='--', **UNITS), cfg['size'], fg, wght=720))
            for k in ICONS:
                save(icon(k, cfg['icon'], fg), f'{p}/i_{k}.png')
            # Pila: círculo que se vacía (11 pasos) y, abajo del 15 %, todo el espacio en rosa
            rs = round(cfg['icon'] * RING)
            lbg, lfg = th['low'] if 'low' in th else CORAL if bg == PINK[0] else PINK
            for i in range(11):
                save(ring_img(rs, i * 10, fg), f'{p}/b{i}.png')
                save(ring_img(rs, i * 10, lfg), f'{p}/low/b{i}.png')
            save(shape_img(cfg['shape'], w, h, lbg), f'{p}/low/bg.png')
            save_set(f'{p}/low', glyph_set(dict(DIGITS, none='--', pct='%'), cfg['size'], lfg, wght=720))
            # Pasos: la píldora se llena hacia la meta del día
            if slot in PILLS:
                # Tonal: pista oscura y avance en el tono medio; de colores: pista clara y avance del color
                lite, fill = (bg, tuple(int(v * .55) for v in th['mid'])) if 'mid' in th else (tuple(int(v * .55) for v in bg), bg)
                save(shape_img('pill', w, h, lite), f'{p}/lite.png')
                for i in range(11):
                    save(pill_fill(w, h, fill, i / 10), f'{p}/s{i}.png')
            # Vista previa al editar: la forma de color con el ícono (sobre negro se ve)
            for k in ICONS:
                pv = Image.new('RGBA', (w + 8, h + 8), (0, 0, 0, 0))
                pv.alpha_composite(saved[f'{p}/bg.png'], (4, 4))
                ic = weather_icon('sun', 46, fg) if (slot == 'cookie' and k == 'temp') else saved[f'{p}/i_{k}.png']
                pv.alpha_composite(ic, ((w + 8 - ic.size[0]) // 2, (h + 8 - ic.size[1]) // 2))
                save(pv, f'{p}/p_{k}.png')
            if slot == 'cookie':
                labels = pad_to(glyph_set(LABELS, 22, fg, wght=650), w)
                for k, im in labels.items():
                    save(im, f'{p}/l_{k}.png')
                names = pad_to(glyph_set({str(i): nm for i, (_, nm) in enumerate(WEATHER)}, 22, fg, wght=650), w)
                for i, (kind, _) in enumerate(WEATHER):
                    save(weather_icon(kind, 46, fg), f'{p}/w{i}.png')
                    save(names[str(i)], f'{p}/wn{i}.png')
        # Muestra del tema para el editor de colores
        sw = canvas(120, 120)
        ImageDraw.Draw(sw).ellipse([0, 0, 120 * SS - 1, 120 * SS - 1], fill=th['time'][0])
        save(down(sw), f'edit/theme{n}.png')
    # Fecha de siempre encendida: delgada y tenue (menos píxeles prendidos), mismos anchos que la normal
    thin = glyph_set(dict(DIGITS, **{f'w{i + 1}': w + ' ' for i, w in enumerate(WEEK)}), 32, (0x8A, 0xA8, 0x88), wght=320)
    for k, im in thin.items():
        ref = saved[f't0/date/{k}.png']
        save(pad_to({k: im}, ref.size[0], 'right' if k.startswith('w') else 'center')[k], f'aod/date/{k}.png')
    print('assets:', len(saved))


def layout():
    """Posiciones calculadas a partir de los tamaños reales de las imágenes."""
    dw, dh = saved['t0/time/0.png'].size
    gap = -6  # los renglones de la hora se acercan (las cifras traen aire arriba y abajo)
    hour_x = RX + RW - 2 * dw + 4
    date_y = TOP + 2 * dh + gap + 2
    L = {
        'W': W, 'H': H,
        'hour': dict(x=hour_x, y=TOP, dw=dw, dh=dh),
        'minute': dict(x=hour_x, y=TOP + dh + gap),
        'date': dict(x=RX, y=date_y, w=RW, h=saved['t0/date/0.png'].size[1]),
        'wave': dict(x=RX + RW - 150, y=date_y + 40),
        'uvb': dict(x=LX + 174 - UVB // 2, y=TOP + 24 - UVB // 2, s=UVB, num_h=saved['t0/uvb/0.png'].size[1]),
        'spark_small': dict(x=LX, y=TOP + 186), 'nocel': dict(x=LX - 3, y=TOP + 183),
        'ring': RING, 'pills': list(PILLS),
        'arc': ARC,
        'sunrise': dict(x=LX, y=ARC['y'] + ARC['h'] + 4, w=LW // 2),
        'sunset': dict(x=LX + LW // 2, y=ARC['y'] + ARC['h'] + 4, w=LW // 2),
        'sun_h': saved['sun/0.png'].size[1],
        'slots': {k: dict(box=v['box'], layout=v['layout'], icon=v['icon'], pad=v.get('pad', 18),
                          num_h=saved[f't0/{k}/0.png'].size[1]) for k, v in SLOTS.items()},
        'themes': [th['name'] for th in THEMES],
        'cookie_label_h': saved['t0/cookie/l_step.png'].size[1],
        'week_w': saved['t0/date/w1.png'].size[0],
        'date_digit_w': [saved[f't0/date/{i}.png'].size[0] for i in range(10)],
        'weather_icon': 46,
        'name_h': saved['t0/cookie/wn0.png'].size[1],
    }
    os.makedirs(os.path.join(PROJ, 'watchface'), exist_ok=True)
    with open(os.path.join(PROJ, 'watchface', 'layout.js'), 'w', encoding='utf-8') as f:
        f.write('// Generado por design/gen.py: no editar a mano.\nexport const L = ' + json.dumps(L, ensure_ascii=False, indent=1) + '\n')
    return L


def compose(L, n, out, aod=False, empty_slots=False):
    """Maqueta con las imágenes reales (08:15, LUN 21, 19°, soleado, pasos, ritmo, UV, batería)."""
    img = Image.new('RGBA', (W, H), (0, 0, 0, 255))
    t = f't{n}'

    def put(rel, x, y):
        img.alpha_composite(saved[rel], (int(x), int(y)))

    def row(rels, x, y, w=None, align='center'):
        ims = [saved[r] for r in rels]
        tw = sum(i.size[0] for i in ims)
        cx = x + ((w - tw) / 2 if (w and align == 'center') else (w - tw if w and align == 'right' else 0))
        for i in ims:
            img.alpha_composite(i, (int(cx), int(y)))
            cx += i.size[0]

    tp = 'aod' if aod else f'{t}/time'
    row([f'{tp}/0.png', f'{tp}/8.png'], L['hour']['x'], L['hour']['y'])
    row([f'{tp}/1.png', f'{tp}/5.png'], L['minute']['x'], L['minute']['y'])
    dt = L['date']
    wk = saved[f'{t}/date/w1.png'].size[0]
    dp = 'aod/date' if aod else f'{t}/date'
    row([f'{dp}/w1.png', f'{dp}/2.png', f'{dp}/1.png'], dt['x'] + dt['w'] - wk - L['date_digit_w'][2] - L['date_digit_w'][1], dt['y'])
    if not aod:
        put(f'{t}/wave1.png', L['wave']['x'], L['wave']['y'])
        u = L['uvb']
        put(f'{t}/uvb/bg.png', u['x'], u['y'])
        row([f'{t}/uvb/3.png'], u['x'], u['y'] + 24, u['s'])
        put(f'{t}/spark_small.png', L['spark_small']['x'], L['spark_small']['y'])
        a = L['arc']
        put(f'{t}/arc.png', a['x'], a['y'])
        u = 0.3
        put('deco/sun.png', a['x'] + a['w'] * u - 12, a['y'] + a['h'] - (a['h'] - 4) * math.exp(-((u - 0.5) ** 2) / 0.045) - 12)
        row(['sun/0.png', 'sun/6.png', 'sun/colon.png', 'sun/3.png', 'sun/4.png'], L['sunrise']['x'], L['sunrise']['y'])
        row(['sun/1.png', 'sun/8.png', 'sun/colon.png', 'sun/2.png', 'sun/2.png'], L['sunset']['x'], L['sunset']['y'], L['sunset']['w'], 'right')
        demo = {'cookie': ('weather', ['1', '9', 'deg']), 'wide': ('step', ['8', '1', '2', '0']),
                'left': ('heart', ['7', '2']), 'burst': ('stress', ['2', '7']), 'right': ('bat', ['6', '4', 'pct'])}
        for slot, (kind, digits) in demo.items():
            x, y, w, h = SLOTS[slot]['box']
            p = f'{t}/{slot}'
            put(f'{p}/lite.png' if (kind == 'step' and slot in PILLS) else f'{p}/bg.png', x, y)
            if kind == 'step' and slot in PILLS:
                put(f'{p}/s8.png', x, y)
            if empty_slots:
                continue
            nh = saved[f'{p}/0.png'].size[1]
            rels = [f'{p}/{d}.png' for d in digits]
            ih = SLOTS[slot]['icon']
            if slot == 'cookie':
                put(f'{p}/w3.png', x + w / 2 - 23, y + 30)
                row(rels, x, y + 80, w)
                put(f'{p}/wn3.png', x, y + 80 + nh)
            elif SLOTS[slot]['layout'] == 'v':
                put(f'{p}/i_{kind}.png', x + (w - ih) / 2, y + (h - ih - nh) / 2 + 2)
                row(rels, x, y + (h - ih - nh) / 2 + ih, w)
            else:
                pad = SLOTS[slot].get('pad', 18)
                if kind == 'bat':
                    rs = round(ih * RING)
                    put(f'{p}/b6.png', x + pad + ih / 2 - rs / 2, y + (h - rs) / 2)
                else:
                    put(f'{p}/i_{kind}.png', x + pad, y + (h - ih) / 2)
                row(rels, x + pad + ih, y + (h - nh) / 2, w - pad - ih - 12)
    img.convert('RGB').save(out)
    return img


def main():
    build_assets()
    L = layout()
    for n in range(len(THEMES)):
        bg = compose(L, n, os.path.join(HERE, '_tmp.png'), empty_slots=True)
        save(bg.convert('RGBA'), f'bg/theme{n}.png')
        save(bg.convert('RGBA'), f'edit/theme{n}.png')  # el reloj la dibuja a tamaño real: pantalla completa
    os.remove(os.path.join(HERE, '_tmp.png'))
    shots = [compose(L, n, os.path.join(HERE, f'maqueta_{n}.png')) for n in range(len(THEMES))]
    shots.append(compose(L, 0, os.path.join(HERE, 'maqueta_aod.png'), aod=True))
    per = 6  # en renglones de 6
    rows = (len(shots) + per - 1) // per
    sheet = Image.new('RGB', (per * (W + 20) + 20, rows * (H + 20) + 20), (40, 40, 40))
    for i, s in enumerate(shots):
        sheet.paste(s.convert('RGB'), (20 + (i % per) * (W + 20), 20 + (i // per) * (H + 20)))
    sheet.save(os.path.join(HERE, 'maquetas.png'))
    for plat in ('common.s', 'common.w432-s'):
        shots[0].convert('RGB').resize((294, 350), Image.LANCZOS).save(os.path.join(ASSETS, plat, 'preview.png'))
        shots[0].convert('RGB').resize((248, 248), Image.LANCZOS).save(os.path.join(ASSETS, plat, 'icon.png'))
    print('maquetas ok')


if __name__ == '__main__':
    main()
