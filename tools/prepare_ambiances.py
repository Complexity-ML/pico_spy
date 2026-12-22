"""Prépare les panoramas d'ambiance (générés par IA, voir docs) pour l'APK.

- fond la couture gauche/droite sur quelques pixels (raccord invisible derrière l'utilisateur) ;
- agrandit ×2 (Lanczos) pour limiter le flou dans le casque ;
- transpose l'image (TRANSVERSE) : la sphère du SDK PICO place U du pôle haut au pôle bas
  et V autour de l'horizon, à l'inverse de la convention équirectangulaire ;
- décale d'un quart de tour pour que le centre du panorama soit face à l'utilisateur ;
- enregistre en JPEG dans app/src/main/assets/ambiances/<nom>.jpg.

Usage : python3 tools/prepare_ambiances.py <dossier_png>
"""
import sys
from pathlib import Path

from PIL import Image, ImageChops

OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/ambiances"
BLEND = 24  # pixels fondus de chaque côté de la couture
SCALE = 2


def blend_seam(image: Image.Image) -> Image.Image:
    image = image.convert("RGB")
    w, h = image.size
    px = image.load()
    for y in range(h):
        for i in range(BLEND):
            t = 0.5 * (1 - i / BLEND)  # 0.5 au bord, 0 à l'intérieur
            left, right = px[i, y], px[w - 1 - i, y]
            px[i, y] = tuple(round(l * (1 - t) + r * t) for l, r in zip(left, right))
            px[w - 1 - i, y] = tuple(round(r * (1 - t) + l * t) for l, r in zip(left, right))
    return image


def main() -> None:
    source = Path(sys.argv[1])
    OUT.mkdir(parents=True, exist_ok=True)
    for png in sorted(source.glob("*.png")):
        if png.stem.endswith("_test"):
            continue
        image = blend_seam(Image.open(png))
        image = image.resize((image.width * SCALE, image.height * SCALE), Image.LANCZOS)
        image = ImageChops.offset(image, image.width // 4, 0)  # centre du panorama face à -Z
        image = image.transpose(Image.Transpose.TRANSVERSE)
        target = OUT / f"{png.stem}.jpg"
        image.save(target, quality=86, optimize=True, progressive=True)
        print(f"{png.stem}: {image.width}x{image.height}, {target.stat().st_size // 1024} Ko")


if __name__ == "__main__":
    main()
