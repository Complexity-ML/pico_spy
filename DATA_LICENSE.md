# Données produits

`app/src/main/assets/products.jsonl` est dérivé de la base **Open Beauty Facts**
(https://world.openbeautyfacts.org), mise à disposition sous licence
**Open Database License (ODbL) 1.0** : https://opendatacommons.org/licenses/odbl/1-0/

Les photos de produits (liens `image`) sont sous licence **CC BY-SA 3.0**.

Le fichier est produit par `tools/build_products.py` (filtrage des produits bio de soin,
nettoyage des listes d'ingrédients, classement par étape de routine). La base dérivée
reste sous ODbL.

# Panoramas d'ambiance

Les images de `app/src/main/assets/ambiances/` sont des panoramas à 360° **générés par IA**
(Google Gemini, filigrane invisible SynthID) pour ce projet, puis préparés par
`tools/prepare_ambiances.py`. Ils illustrent l'ingrédient principal des produits et ne
représentent aucun lieu réel.

# Flacons 3D

Les modèles de `app/src/main/assets/models/` sont générés de façon procédurale par
`tools/make_containers.py` (surfaces de révolution, export OpenUSD).
