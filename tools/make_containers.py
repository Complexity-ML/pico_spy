"""Génère les contenants 3D (flacon pompe, pot, compte-gouttes, tube, savon) en USDZ.

Chaque forme est un profil (rayon, hauteur) tourné autour de l'axe Y, en mètres, à taille réelle.
Une variante par famille de produits (teinte du corps) ; bouchons dorés communs.

Usage : python3 tools/make_containers.py --exporter <export_mesh.py> --python <interpreteur usd>
Sortie : app/src/main/assets/models/<forme>_<famille>.usdz
"""
import argparse
import json
import math
import subprocess
import tempfile
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/models"
SEGMENTS = 40

FAMILIES = {  # teintes douces, verre dépoli / nacre
    "visage": [0.93, 0.74, 0.66],
    "corps": [0.74, 0.82, 0.66],
    "cheveux": [0.74, 0.66, 0.86],
    "bain_douche": [0.62, 0.80, 0.86],
    "solaire": [0.96, 0.80, 0.45],
    "maquillage": [0.92, 0.58, 0.66],
}
GOLD = dict(name="Gold", baseColor=[0.83, 0.68, 0.40], roughness=0.3, metallic=0.9)
RUBBER = dict(name="Rubber", baseColor=[0.12, 0.11, 0.10], roughness=0.8, metallic=0.0)


def arc(cx, cy, radius, start_deg, end_deg, steps):
    """Points (r, y) d'un arc, pour arrondir les épaules et les bords."""
    return [
        (cx + radius * math.cos(math.radians(a)), cy + radius * math.sin(math.radians(a)))
        for a in (start_deg + (end_deg - start_deg) * i / steps for i in range(steps + 1))
    ]


def lathe(profile, squash=None):
    """Surface de révolution fermée. profile : (r, y) de bas en haut, r=0 aux deux bouts."""
    points, triangles = [], []
    rings = len(profile)
    for j, (r, y) in enumerate(profile):
        for i in range(SEGMENTS):
            theta = 2 * math.pi * i / SEGMENTS
            x, py, z = r * math.cos(theta), y, r * math.sin(theta)
            if squash:
                x, py, z = squash(x, py, z)
            points.append([x, py, z])
    for j in range(rings - 1):
        for i in range(SEGMENTS):
            a = j * SEGMENTS + i
            b = j * SEGMENTS + (i + 1) % SEGMENTS
            c = a + SEGMENTS
            d = b + SEGMENTS
            triangles += [[a, c, b], [b, c, d]]
    return orient_outward(points, triangles)


def rounded_box(sx, sy, sz, exponent=4.0, steps=24):
    """Pain de savon : superellipsoïde centré, posé sur y=0."""
    def sgnpow(v, p):
        return math.copysign(abs(v) ** p, v)
    points, triangles = [], []
    e = 2.0 / exponent
    for j in range(steps + 1):
        v = -math.pi / 2 + math.pi * j / steps
        for i in range(SEGMENTS):
            u = 2 * math.pi * i / SEGMENTS
            points.append([
                sx * sgnpow(math.cos(v), e) * sgnpow(math.cos(u), e),
                sy * sgnpow(math.sin(v), e) + sy,
                sz * sgnpow(math.cos(v), e) * sgnpow(math.sin(u), e),
            ])
    for j in range(steps):
        for i in range(SEGMENTS):
            a = j * SEGMENTS + i
            b = j * SEGMENTS + (i + 1) % SEGMENTS
            triangles += [[a, a + SEGMENTS, b], [b, a + SEGMENTS, b + SEGMENTS]]
    return orient_outward(points, triangles)


def orient_outward(points, triangles):
    """Retourne les triangles si le volume signé est négatif (faces vers l'intérieur)."""
    volume = 0.0
    for a, b, c in triangles:
        (x1, y1, z1), (x2, y2, z2), (x3, y3, z3) = points[a], points[b], points[c]
        volume += x1 * (y2 * z3 - z2 * y3) - y1 * (x2 * z3 - z2 * x3) + z1 * (x2 * y3 - y2 * x3)
    if volume < 0:
        triangles = [[a, c, b] for a, b, c in triangles]
    return points, triangles


def smooth_normals(points, triangles):
    normals = [[0.0, 0.0, 0.0] for _ in points]
    for a, b, c in triangles:
        p, q, r = points[a], points[b], points[c]
        u = [q[k] - p[k] for k in range(3)]
        v = [r[k] - p[k] for k in range(3)]
        n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
        for idx in (a, b, c):
            for k in range(3):
                normals[idx][k] += n[k]
    out = []
    for n in normals:
        length = math.sqrt(sum(x * x for x in n))
        out.append([x / length for x in n] if length > 1e-12 else [0.0, 1.0, 0.0])
    return out


def part(path, geometry, material):
    points, triangles = geometry
    return dict(path=path, points=points, triangles=triangles,
                normals=smooth_normals(points, triangles), materialIndices=[material] * len(triangles))


# --- Formes (mètres, posées sur y = 0) -------------------------------------------------------------

def pump_bottle():
    body = [(0, 0)] + arc(0.026, 0.004, 0.004, -90, 0, 4) + arc(0.018, 0.118, 0.012, 0, 90, 8) \
        + [(0.011, 0.132), (0.011, 0.142), (0, 0.142)]
    pump = [(0, 0.140), (0.015, 0.140), (0.015, 0.152), (0.004, 0.152), (0.004, 0.170)] \
        + arc(0.006, 0.176, 0.006, -90, 0, 3) + arc(0.006, 0.182, 0.006, 0, 90, 3) + [(0, 0.188)]
    nozzle = lathe([(0, 0), (0.0035, 0), (0.0035, 0.024), (0, 0.024)],
                   squash=lambda x, y, z: (y, 0.180 + x, z))  # tige couchée vers +X
    return [part("Body", lathe(body), 0), part("Pump", lathe(pump), 1), part("Nozzle", nozzle, 1)]


def jar():
    body = [(0, 0)] + arc(0.034, 0.006, 0.006, -90, 0, 4) + [(0.040, 0.040), (0.036, 0.044), (0, 0.044)]
    lid = [(0, 0.043), (0.041, 0.043)] + arc(0.037, 0.058, 0.004, 0, 90, 4) + [(0, 0.062)]
    return [part("Body", lathe(body), 0), part("Lid", lathe(lid), 1)]


def dropper():
    body = [(0, 0)] + arc(0.016, 0.003, 0.003, -90, 0, 3) + arc(0.008, 0.058, 0.011, 0, 90, 8) \
        + [(0.007, 0.072), (0, 0.072)]
    collar = [(0, 0.070), (0.010, 0.070), (0.010, 0.084), (0, 0.084)]
    bulb = [(0, 0.083), (0.0065, 0.083), (0.0065, 0.100)] + arc(0, 0.100, 0.0065, 0, 90, 5)
    return [part("Body", lathe(body), 0), part("Collar", lathe(collar), 1), part("Bulb", lathe(bulb), 2)]


def tube():
    cap = [(0, 0), (0.013, 0), (0.013, 0.022), (0, 0.022)]
    body = [(0, 0.021), (0.010, 0.021)] + arc(0.012, 0.030, 0.008, -90, 0, 4) + [(0.020, 0.150), (0, 0.150)]

    def flatten(x, y, z):  # le tube s'aplatit vers le sertissage du haut
        t = max(0.0, min(1.0, (y - 0.03) / 0.12))
        return x * (1 + 0.35 * t), y, z * (1 - 0.88 * t ** 1.5)
    return [part("Cap", lathe(cap), 1), part("Body", lathe(body, squash=flatten), 0)]


def soap():
    return [part("Body", rounded_box(0.045, 0.014, 0.030), 0)]


SHAPES = {"pump": pump_bottle, "jar": jar, "dropper": dropper, "tube": tube, "soap": soap}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--exporter", required=True, help="scripts/export_mesh.py du skill pico-openusd-mesh")
    parser.add_argument("--python", required=True, help="interpréteur prêt (usd-core)")
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for shape, build in SHAPES.items():
            for family, color in FAMILIES.items():
                name = f"{shape}_{family}"
                body = dict(name="Body", baseColor=color, roughness=0.35, metallic=0.0)
                spec = dict(schemaVersion=1, name=name.title().replace("_", ""), materials=[body, GOLD, RUBBER],
                            meshes=build())
                spec_path = Path(tmp) / f"{name}.json"
                spec_path.write_text(json.dumps(spec))
                out_dir = Path(tmp) / name
                result = subprocess.run([args.python, args.exporter, "--spec", str(spec_path),
                                         "--output-dir", str(out_dir), "--name", name],
                                        capture_output=True, text=True, check=True)
                receipt = json.loads(result.stdout)
                (OUT / f"{name}.usdz").write_bytes((out_dir / f"{name}.usdz").read_bytes())
                size = receipt["boundsMeters"]
                print(f"{name}: {receipt['triangleCount']} triangles, bornes {size}")


if __name__ == "__main__":
    main()
