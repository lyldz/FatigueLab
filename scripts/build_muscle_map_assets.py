#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Build app/src/main/assets/muscle_map_paths.json from Barbellistics muscle vectors.

Source vectors: Jsplice/MuscleMap (MIT)
  Revision: 170cfacda79376dd59ac0cf2f7dfab8ff9f4443a
Adapted via: marceauboul/barbellistics (MIT, v0.2.18)
  js/local-muscle-illustrations.js

The script only transforms the upstream vector data into a compact, deterministic
asset schema (view key, computed viewBox, outline path, ordered muscle path list).
Path data is copied verbatim; no geometry is invented or altered.

Usage:
    python3 scripts/build_muscle_map_assets.py \
        --source /tmp/local-muscle-illustrations.js \
        --output app/src/main/assets/muscle_map_paths.json

    # Or download directly from the pinned upstream tag:
    python3 scripts/build_muscle_map_assets.py --download
"""

from __future__ import annotations

import argparse
import json
import re
import urllib.request
from pathlib import Path

DEFAULT_SOURCE_URL = (
    "https://raw.githubusercontent.com/marceauboul/barbellistics/"
    "v0.2.18/js/local-muscle-illustrations.js"
)
VIEW_ORDER = ("male-front", "male-back", "female-front", "female-back")
NUMBER_RE = re.compile(r"-?\d+(?:\.\d+)?")
VIEW_META = {
    "male-front": ("male", "front"),
    "male-back": ("male", "back"),
    "female-front": ("female", "front"),
    "female-back": ("female", "back"),
}
PADDING = 6.0


def extract_payload(js_text: str) -> dict:
    marker = "window.BarbellisticsMuscleIllustrations ="
    start = js_text.find(marker)
    if start < 0:
        raise ValueError("window.BarbellisticsMuscleIllustrations bulunamadı")
    payload = js_text[start + len(marker):].strip()
    if payload.endswith(";"):
        payload = payload[:-1].rstrip()
    return json.loads(payload)


def path_bounds(paths: list[str]) -> list[float]:
    xs: list[float] = []
    ys: list[float] = []
    for path in paths:
        numbers = [float(value) for value in NUMBER_RE.findall(path)]
        xs.extend(numbers[0::2])
        ys.extend(numbers[1::2])
    if not xs or not ys:
        raise ValueError("Boş SVG path verisi")
    min_x = min(xs) - PADDING
    min_y = min(ys) - PADDING
    width = (max(xs) + PADDING) - min_x
    height = (max(ys) + PADDING) - min_y
    if width <= 0 or height <= 0:
        raise ValueError("Geçersiz viewBox")
    return [round(min_x, 1), round(min_y, 1), round(width, 1), round(height, 1)]


def build(payload: dict) -> dict:
    views = []
    total_paths = 0
    unique_ids: set[str] = set()
    for key in VIEW_ORDER:
        if key not in payload:
            raise ValueError(f"Görünüm eksik: {key}")
        raw_view = payload[key]
        outline = raw_view.get("outline", "")
        if not isinstance(outline, str) or not outline.strip():
            raise ValueError(f"{key}: outline boş")
        raw_muscles = raw_view.get("muscles", [])
        muscles = []
        for entry in raw_muscles:
            if not isinstance(entry, (list, tuple)) or len(entry) != 2:
                raise ValueError(f"{key}: geçersiz kas kaydı")
            muscle_id, path = entry
            muscle_id = str(muscle_id).strip()
            path = str(path).strip()
            if not muscle_id or not path:
                raise ValueError(f"{key}: boş kas kimliği veya path")
            unique_ids.add(muscle_id)
            muscles.append({"id": muscle_id, "path": path})
        if not muscles:
            raise ValueError(f"{key}: muscles boş")
        total_paths += len(muscles)
        all_paths = [outline] + [muscle["path"] for muscle in muscles]
        gender, side = VIEW_META[key]
        views.append(
            {
                "key": key,
                "gender": gender,
                "side": side,
                "viewBox": path_bounds(all_paths),
                "outline": outline,
                "muscles": muscles,
            }
        )
    views.sort(key=lambda view: VIEW_ORDER.index(view["key"]))
    return {
        "meta": {
            "source": "Jsplice/MuscleMap",
            "sourceUrl": "https://github.com/Jsplice/MuscleMap",
            "adaptedVia": "marceauboul/barbellistics v0.2.18 js/local-muscle-illustrations.js",
            "adaptedViaUrl": "https://github.com/marceauboul/barbellistics",
            "muscleMapRevision": "170cfacda79376dd59ac0cf2f7dfab8ff9f4443a",
            "license": "MIT",
            "copyright": "Copyright (c) 2026 Jsplice / MuscleMap contributors",
            "notice": (
                "Kas haritası vektör yolları Jsplice/MuscleMap deposundan uyarlanmıştır "
                "(MIT, revizyon 170cfacda79376dd59ac0cf2f7dfab8ff9f4443a); "
                "marceauboul/barbellistics v0.2.18 js/local-muscle-illustrations.js "
                "üzerinden dönüştürülmüştür. Ayrıntılar için depo kökündeki NOTICE dosyasına bakın."
            ),
            "generatedBy": "scripts/build_muscle_map_assets.py",
            "viewCount": len(views),
            "pathCount": total_paths,
            "uniqueMuscleCount": len(unique_ids),
        },
        "views": views,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="Yerel local-muscle-illustrations.js yolu")
    parser.add_argument("--download", action="store_true", help="Kaynağı upstream URL'den indir")
    parser.add_argument("--url", default=DEFAULT_SOURCE_URL, help="İndirilecek kaynak URL")
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("app/src/main/assets/muscle_map_paths.json"),
    )
    args = parser.parse_args()

    if args.download:
        with urllib.request.urlopen(args.url, timeout=60) as response:
            js_text = response.read().decode("utf-8")
    elif args.source:
        js_text = args.source.read_text(encoding="utf-8")
    else:
        parser.error("--source veya --download belirtilmelidir")

    asset = build(extract_payload(js_text))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(asset, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8",
    )
    meta = asset["meta"]
    print(
        f"Yazıldı: {args.output} — {meta['viewCount']} görünüm, "
        f"{meta['pathCount']} kas yolu, {meta['uniqueMuscleCount']} benzersiz kas kimliği"
    )


if __name__ == "__main__":
    main()
