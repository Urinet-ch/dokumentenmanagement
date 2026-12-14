#!/usr/bin/env python3
"""Erzeugt das App-Icon des UriNet Archivs (einfache Variante, 14.12.2026).

Motiv: der gelbe UriNet-Berg mit Schneekappe auf einer Archivschublade, auf dunklem Grund.
Schreibt die SVG-Vorlagen nach docs/oberflaeche/app-icon/ und die daraus gerenderten Dateien
der PWA nach frontend/public/ (icons/, favicon.ico, favicon.svg, apple-touch-icon.png).

Aufruf aus dem Repo-Wurzelverzeichnis:  python3 tools/erzeuge_app_icon.py
Braucht rsvg-convert (librsvg) und Pillow.
"""

import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

NACHT, LINIE, GELB, HELL = "#05070C", "#1F2430", "#EEB111", "#F2EFE7"
BERG = [(0, 173), (53, 87), (70, 105), (102, 1), (134, 58), (195, 173)]
KAPPE = [(102, 1), (85, 64), (94, 46), (108, 67), (122, 46), (134, 58)]

PWA_GROESSEN = [72, 96, 128, 144, 152, 192, 384, 512]
MASKABLE_GROESSEN = [192, 512]
FAVICON_GROESSEN = [16, 32, 48]
APPLE_GROESSE = 180


def motiv(griff=True):
    s = 1.6
    w = 195 * s
    x0 = 256 - w / 2
    hb, dh, abstand = 173 * s, 60, 20
    y0 = (512 - (hb + abstand + dh)) / 2

    def punkte(liste):
        return " ".join(f"{x0 + x * s:.1f},{y0 + y * s:.1f}" for x, y in liste)

    yb = y0 + hb + abstand
    teile = [
        f'<polygon fill="{GELB}" points="{punkte(BERG)}"/>',
        f'<polygon fill="{HELL}" points="{punkte(KAPPE)}"/>',
        f'<rect x="{x0:.1f}" y="{yb:.1f}" width="{w:.1f}" height="{dh}" rx="14" fill="{HELL}"/>',
    ]
    if griff:
        teile.append(f'<rect x="{256 - 40}" y="{yb + dh / 2 - 7:.1f}" width="80" height="14" rx="7" fill="{NACHT}"/>')
    return "\n  ".join(teile)


def svg(form, griff=True, skala=1.0, titel="UriNet Archiv"):
    if form == "kachel":
        grund = (f'<rect x="3" y="3" width="506" height="506" rx="112" fill="{NACHT}" '
                 f'stroke="{LINIE}" stroke-width="6"/>')
    else:
        grund = f'<rect width="512" height="512" fill="{NACHT}"/>'
    inhalt = motiv(griff)
    if skala != 1.0:
        inhalt = f'<g transform="translate(256 256) scale({skala}) translate(-256 -256)">\n  {inhalt}\n  </g>'
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" role="img" aria-label="{titel}">
  <title>{titel}</title>
  {grund}
  {inhalt}
</svg>
'''


VORLAGEN = {
    "icon.svg": svg("kachel"),
    "icon-maskable.svg": svg("voll", skala=0.80),
    "apple-touch-icon.svg": svg("voll", skala=0.88),
    "favicon.svg": svg("kachel", griff=False, skala=1.08),
}


def rendere(quelle, ziel, groesse):
    subprocess.run(["rsvg-convert", "-w", str(groesse), "-h", str(groesse), "-o", str(ziel), str(quelle)], check=True)


def main():
    wurzel = Path(__file__).resolve().parent.parent
    vorlagen = wurzel / "docs" / "oberflaeche" / "app-icon"
    public = wurzel / "frontend" / "public"
    if shutil.which("rsvg-convert") is None:
        sys.exit("rsvg-convert fehlt (Paket librsvg2-bin bzw. librsvg).")
    from PIL import Image

    vorlagen.mkdir(parents=True, exist_ok=True)
    for name, inhalt in VORLAGEN.items():
        (vorlagen / name).write_text(inhalt, encoding="utf-8")

    (public / "icons").mkdir(parents=True, exist_ok=True)
    for g in PWA_GROESSEN:
        rendere(vorlagen / "icon.svg", public / "icons" / f"icon-{g}x{g}.png", g)
    for g in MASKABLE_GROESSEN:
        rendere(vorlagen / "icon-maskable.svg", public / "icons" / f"icon-maskable-{g}x{g}.png", g)
    rendere(vorlagen / "apple-touch-icon.svg", public / "apple-touch-icon.png", APPLE_GROESSE)
    shutil.copyfile(vorlagen / "favicon.svg", public / "favicon.svg")

    with tempfile.TemporaryDirectory() as tmp:
        bilder = []
        for g in FAVICON_GROESSEN:
            datei = Path(tmp) / f"favicon-{g}.png"
            rendere(vorlagen / "favicon.svg", datei, g)
            bilder.append(Image.open(datei).convert("RGBA"))
        bilder[-1].save(public / "favicon.ico", format="ICO", sizes=[(g, g) for g in FAVICON_GROESSEN],
                        append_images=bilder[:-1])
    print("App-Icon erzeugt:", vorlagen.relative_to(wurzel), "und", public.relative_to(wurzel))


if __name__ == "__main__":
    main()
