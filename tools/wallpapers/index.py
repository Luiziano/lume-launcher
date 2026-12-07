"""
Monta wallpapers/index.json (a lista que o app lê) e as miniaturas em wallpapers/thumb/.

Para ADICIONAR um papel de parede novo:
  1. Coloque a imagem (vertical, de preferência 1440x3120 ou maior) em wallpapers/img/<id>.jpg
  2. Adicione uma linha em wallpapers/extra.json:  "<id>": {"category": "...", "title": "...", "subtitle": "..."}
  3. Rode:  python tools/wallpapers/index.py   e faça commit + push. O app já mostra, sem atualizar.
"""
import json, pathlib
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2] / "wallpapers"
ORDER = ["Ilustrados", "Nomes de Deus (hebraico)", "Versículos", "English", "Minimalistas"]


def load(name):
    p = ROOT / name
    return json.loads(p.read_text(encoding="utf-8")) if p.exists() else {}


meta = {}
for f in ["illustrated.json", "typographic.json", "extra.json"]:
    meta.update(load(f))

(ROOT / "thumb").mkdir(exist_ok=True)
items = []
for id_, m in meta.items():
    img = ROOT / "img" / f"{id_}.jpg"
    if not img.exists():
        print("faltando imagem:", id_)
        continue
    thumb = ROOT / "thumb" / f"{id_}.jpg"
    if not thumb.exists() or thumb.stat().st_mtime < img.stat().st_mtime:
        im = Image.open(img).convert("RGB")
        im.thumbnail((360, 780), Image.LANCZOS)
        im.save(thumb, quality=82, optimize=True, progressive=True)
    items.append({"id": id_, "title": m["title"], "subtitle": m.get("subtitle", ""), "category": m["category"],
                  "image": f"img/{id_}.jpg", "thumb": f"thumb/{id_}.jpg"})

cats = [c for c in ORDER if any(i["category"] == c for i in items)]
cats += sorted({i["category"] for i in items} - set(cats))
items.sort(key=lambda i: cats.index(i["category"]))
(ROOT / "index.json").write_text(json.dumps({"version": 1, "categories": cats, "wallpapers": items}, ensure_ascii=False, indent=1), encoding="utf-8")
print(len(items), "papéis de parede em", len(cats), "categorias")
