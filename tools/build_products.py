"""Prépare app/src/main/assets/products.jsonl à partir de l'export Open Beauty Facts filtré.

Usage : python3 tools/build_products.py [source.jsonl]
Source par défaut : ~/SpaceProgram/data/produits_bio.jsonl
Données : Open Beauty Facts, licence ODbL (photos CC BY-SA).
"""
import csv
import gzip
import json
import re
import sys
from pathlib import Path

SRC = Path(sys.argv[1] if len(sys.argv) > 1 else Path.home() / "SpaceProgram/data/produits_bio.jsonl")
OBF_EXPORT = Path.home() / "SpaceProgram/downloads/obf/obf.csv.gz"
OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/products.jsonl"

FAMILIES = {"visage", "corps", "cheveux", "bain-douche", "solaire", "maquillage"}
CERTIFIED = ("ecocert", "cosmebio", "cosmos", "natrue", "bdih", "usda-organic", "soil-association")


# Étape de routine, déduite des catégories et du nom (premier motif qui correspond).
STEP_RULES = [
    ("makeup_remover", r"make-?up-remov|d[ée]maquill|micellar|micellaire"),
    ("conditioner", r"conditioner|apr[èe]s-?shamp|hair-mask|masque.{0,12}cheveu|sp[üu]lung"),
    ("mask", r"mask|masque"),
    ("serum", r"serum|s[ée]rum|face-oil|huile.{0,10}visage|[ée]lixir"),
    ("sunscreen", r"suncare|sunscreen|solaire|spf|sonnen"),
    ("face_cleanser", r"face-cleans|cleanser|nettoyant|cleansing"),
    ("face_cream", r"facial-cream|face-cream|day-cream|night-cream|cr[èe]me.{0,10}(visage|jour|nuit|hydrat)"
                   r"|anti-wrinkle|anti-aging|moistur|feuchtigkeit|gesichtscreme|fluide"),
    ("lips", r"lip|l[èe]vre"),
    ("hands", r"hand-cream|cr[èe]me.{0,6}mains|handcreme"),
    ("body_care", r"body-cream|body-milk|body-oil|body-lotion|lait.{0,10}corps"
                  r"|huile.{0,15}(corps|massage|v[ée]g[ée]tale|s[èe]che)|beurre|butter|k[öo]rper|massage"),
    ("shampoo", r"shampo"),
    ("shower", r"shower|douche|soap|savon|seife|bath|bain"),
]


def routine_step(p: dict) -> str | None:
    text = " ".join(p["categories"]) + " " + p["nom"].lower()
    is_face = p["famille"] == "visage" or "en:face" in p["categories"]
    for step, pattern in STEP_RULES:
        if re.search(pattern, text, re.I):
            if step == "face_cleanser" and not is_face:
                return "shower"
            return step
    return None


def load_brand_names() -> dict[str, str]:
    """Nom de marque lisible (« Les Savons d'Orely ») par code produit, depuis l'export OBF."""
    if not OBF_EXPORT.exists():
        return {}
    csv.field_size_limit(10**8)
    with gzip.open(OBF_EXPORT, "rt", encoding="utf-8", newline="") as f:
        return {
            row["code"]: pretty_brand(row["brands_en"])
            for row in csv.DictReader(f, delimiter="\t")
            if row.get("brands_en")
        }


# Ambiance immersive : univers de l'ingrédient « à univers » le plus concentré.
# La liste INCI est triée par concentration décroissante : on prend le premier qui correspond.
AMBIANCES = [
    ("aloe_vera", ("aloe",)),
    ("karite", ("butyrospermum", "shea", "karité")),
    ("tournesol", ("helianthus annuus",)),
    ("olive", ("olea europaea", "olive")),
    ("coco", ("cocos nucifera", "coconut")),
    ("jojoba", ("simmondsia", "jojoba")),
    ("argan", ("argania", "argan")),
    ("rose", ("rosa ", "rosa damascena", "rose ")),
    ("amande", ("prunus amygdalus", "almond", "amande")),
    ("argile", ("clay", "argile", "kaolin", "illite", "montmorillonite")),
    ("agrumes", ("citrus", "orange peel", "lemon peel")),
    ("lavande", ("lavandula", "lavender", "lavande")),
    ("eucalyptus", ("eucalyptus", "mentha", "menthol", "peppermint", "menthe")),
]


def ambiance(ingredients: list[str]) -> str:
    for ingredient in ingredients:
        padded = f" {ingredient} "
        for name, keys in AMBIANCES:
            if any(k in padded for k in keys):
                return name
    return "spa"


def pretty_brand(raw: str) -> str:
    """« les-savons-d-orely » -> « Les Savons d'Orely » ; garde tel quel un nom déjà mis en forme."""
    raw = raw.split(",")[0].strip().removeprefix("xx:")
    if raw != raw.lower() or "-" not in raw and " " in raw:
        return raw
    name = re.sub(r"-s\b", "'s", raw)
    name = re.sub(r"\b([dl])-", r"\1'", name)
    words = name.replace("-", " ").split()
    small = {"de", "du", "des", "la", "le", "et", "and", "of"}
    out = []
    for i, w in enumerate(words):
        if i and (w in small or re.match(r"[dl]'", w)):
            out.append(w[:2] + w[2:].capitalize() if re.match(r"[dl]'", w) else w)
        else:
            out.append(w[:1].upper() + w[1:])
    return " ".join(out)


def clean_ingredients(text: str) -> list[str]:
    """Découpe la liste INCI en noms courts et normalisés, en écartant le bruit OCR."""
    text = re.sub(r"(?i)^.*?ingr[eé]dients?\s*:", "", text)
    out = []
    for part in re.split(r"[,;•]", text):
        name = re.sub(r"\(.*?\)|[*^°†]+|\d+(\.\d+)?\s*%", "", part).strip(" .:-\n\t").lower()
        name = re.sub(r"\s+", " ", name)
        if 2 < len(name) <= 40 and len(name.split()) <= 5 and name not in out:
            out.append(name)
    return out


def main() -> None:
    brands = load_brand_names()
    kept = []
    for line in SRC.open(encoding="utf-8"):
        p = json.loads(line)
        if p["famille"] not in FAMILIES:
            continue
        ingredients = clean_ingredients(p["ingredients"])
        step = routine_step(p)
        if len(ingredients) < 2 or step is None:
            continue
        labels = [l.split(":", 1)[-1] for l in p["labels"]]
        kept.append({
            "id": p["id"],
            "name": p["nom"].strip(),
            "brand": brands.get(p["id"]) or pretty_brand(p["marque"]),
            "family": p["famille"],
            "step": step,
            "ambiance": ambiance(ingredients),
            "certified": any(c in l for l in labels for c in CERTIFIED),
            "vegan": bool(p["vegan"]),
            "labels": labels[:6],
            "ingredients": ingredients[:40],
            "image": p["image"],
            "source": p["source"],
        })
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8") as f:
        for p in kept:
            f.write(json.dumps(p, ensure_ascii=False) + "\n")
    print(f"{len(kept)} produits -> {OUT}")


if __name__ == "__main__":
    main()
