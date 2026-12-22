"""
Builds the Zepp app for the Bip Max and opens the install QR as an image.

    python zepp/preview.py             (la app JJAS Tools)
    python zepp/preview.py caratula    (la carátula)

Why so roundabout: `zeus` fails inside Documents («Source and destination must not be the
same»), so the project is copied to a work folder outside it; and `zeus preview` prints the
QR as characters, which are turned back into a scannable image (OpenCV) and opened.
"""
import os
import re
import shutil
import subprocess
import sys

import cv2
import numpy as np

PROJECT = sys.argv[1] if len(sys.argv) > 1 else 'jjas-tools'
SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), PROJECT)
WORK = os.path.join(os.environ['LOCALAPPDATA'], 'jjas-zepp-build', PROJECT)
QR_PNG = os.path.join(os.environ['LOCALAPPDATA'], 'jjas-zepp-build', 'instalar.png')


def sync():
    """Copies the sources over the work folder (node_modules is installed there once)."""
    os.makedirs(WORK, exist_ok=True)
    for name in os.listdir(SRC):
        if name in ('node_modules', 'dist', '.preview', 'design'):
            continue
        s, d = os.path.join(SRC, name), os.path.join(WORK, name)
        if os.path.isdir(d):
            shutil.rmtree(d)
        (shutil.copytree if os.path.isdir(s) else shutil.copy2)(s, d)
    shutil.rmtree(os.path.join(WORK, 'dist'), ignore_errors=True)  # an empty dist breaks the build
    # A visible build stamp (menu) so you can tell on the watch that the new version is installed.
    import datetime
    stamp = datetime.datetime.now().strftime('%d/%m %H:%M')
    if os.path.isdir(os.path.join(WORK, 'utils')):
        with open(os.path.join(WORK, 'utils', 'build.js'), 'w', encoding='utf-8') as f:
            f.write("export const BUILD = '" + stamp + "'\n")
    if not os.path.isdir(os.path.join(WORK, 'node_modules')):
        subprocess.run('npm install', cwd=WORK, shell=True, check=True)


def preview() -> str:
    """Runs `zeus preview` (Enter picks the only watch) and returns its output."""
    p = subprocess.Popen('zeus preview', cwd=WORK, shell=True, stdin=subprocess.PIPE,
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    out, _ = p.communicate(b'\r\n' * 3, timeout=300)
    return re.sub(r'\x1b\[[0-9;]*[A-Za-z]', '', out.decode('utf-8', 'ignore'))


def qr_image(text: str) -> str:
    rows = [l for l in text.split('\n') if any(c in l for c in '█▄▀')]
    if not rows:
        raise SystemExit('No hubo QR:\n' + '\n'.join(text.splitlines()[-15:]))
    w = max(len(r) for r in rows)
    img = np.zeros((len(rows) * 2, w), np.uint8)
    for y, r in enumerate(rows):
        for x, c in enumerate(r.ljust(w)):
            img[2 * y, x] = 255 if c in '█▀' else 0
            img[2 * y + 1, x] = 255 if c in '█▄' else 0
    img = cv2.copyMakeBorder(img, 8, 8, 8, 8, cv2.BORDER_CONSTANT, value=255)
    img = cv2.resize(img, None, fx=10, fy=10, interpolation=cv2.INTER_NEAREST)
    url, _, _ = cv2.QRCodeDetector().detectAndDecode(cv2.cvtColor(img, cv2.COLOR_GRAY2BGR))
    if not url:
        raise SystemExit('No pude leer el QR de la consola')
    cv2.imwrite(QR_PNG, img)
    return url


if __name__ == '__main__':
    sync()
    out = preview()
    if 'SyntaxError' in out or '✘' in out:
        print('\n'.join(l for l in out.splitlines() if 'Error' in l or '✘' in l))
        sys.exit(1)
    print('QR:', qr_image(out))
    os.startfile(QR_PNG)
