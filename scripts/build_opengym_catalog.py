#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
FatigueLab — openGym egzersiz kataloğu üretici.

Bu betik, `DuarteSantos8/openGym` deposunun `catalogue/exercises/*.json` ve
`catalogue/i18n/tr.json` dosyalarını okuyup FatigueLab'in gömülü (asset)
kataloğu olan `app/src/main/assets/opengym_exercises.json` dosyasını üretir.

Kaynak ve lisans notu (ZORUNLU):
  openGym — Copyright (C) 2026 Duarte Santos.
  Kaynak: https://github.com/DuarteSantos8/openGym
  Lisans: GNU Affero General Public License v3.0 (AGPLv3)
          https://www.gnu.org/licenses/agpl-3.0.html
  Bu betikle üretilen türetilmiş katalog verisi de AGPLv3 kapsamındadır;
  dağıtımlarda kaynak ve lisans bildirimi korunmalıdır. Ayrıntılar için
  depo kökündeki NOTICE dosyasına bakın.

Kullanım:
  python3 scripts/build_opengym_catalog.py --source /tmp/openGym-build
  python3 scripts/build_opengym_catalog.py --source /tmp/openGym-build \
      --output app/src/main/assets/opengym_exercises.json

Çıktı şeması (her egzersiz):
  {
    "id": "0025",
    "nameEn": "barbell bench press",
    "nameTr": "barbell bench press" | "<Türkçe ad>",
    "bodyPart": "chest",
    "equipment": "barbell",
    "category": "strength",
    "primaryMuscles": ["chest"],
    "secondaryMuscles": ["triceps", "shoulders"],
    "instructionsTr": ["..."],
    "variantOf": "5266"   # yalnızca varyant (female/male drawing) kayıtlarında
  }

Üst düzey çıktı:
  { "meta": { ...lisans/kaynak/istatistik... }, "exercises": [ ... ] }

Notlar:
  - Deterministik sıralama: sayısal `id` artan sırada (aynı sayıda ise metinsel).
  - UTF-8, `ensure_ascii=False`, kompakt (minified) JSON.
  - `catalogue/exercises/` içinde adı/alanları olmayan ve yalnızca
    `variantOf` taşıyan varyant dosyaları (ör. female/male çizim varyantları)
    katalogdan düşürülmez; temel egzersizin meta verisini devralır ve
    `variantOf` alanıyla işaretlenir. Böylece openGym kataloğundaki tüm
    kimlikler korunur.
  - `primaryMuscles`, openGym `target` alanının standart kas adlarına
    normalize edilmiş hâlidir; `secondaryMuscles` da aynı sözlükle normalize
    edilir ve birincil kaslarla tekrar etmeyen benzersiz değerlerden oluşur.
  - `instructionsTr`: `tr.json` içinde Türkçe adımlar varsa Türkçe, yoksa
    İngilizce adımlar (temizlenmiş); ikisi de yoksa boş liste.
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import re
import subprocess
import sys
from typing import Any

# openGym hedef/yardımcı kas adlarını FatigueLab'in standart kas sözlüğüne eşler.
# Yeni bir openGym kas adı gelirse normalize_lowercase ile aynen korunur.
MUSCLE_NORMALIZATION: dict[str, str] = {
    "abs": "abdominals",
    "abdominals": "abdominals",
    "core": "abdominals",
    "lower abs": "abdominals",
    "obliques": "obliques",
    "hip flexors": "hip flexors",
    "lower back": "lower back",
    "upper back": "upper back",
    "back": "upper back",
    "lats": "lats",
    "latissimus dorsi": "lats",
    "traps": "traps",
    "trapezius": "traps",
    "rhomboids": "rhomboids",
    "rear delts": "rear delts",
    "side delts": "side delts",
    "front delts": "front delts",
    "rotator cuff": "rotator cuff",
    "serratus anterior": "serratus anterior",
    "levator scapulae": "levator scapulae",
    "neck": "neck",
    "sternocleidomastoid": "neck",
    "pectorals": "chest",
    "chest": "chest",
    "upper chest": "chest",
    "biceps": "biceps",
    "triceps": "triceps",
    "brachialis": "brachialis",
    "forearms": "forearms",
    "grip muscles": "forearms",
    "wrists": "wrists",
    "wrist flexors": "wrists",
    "wrist extensors": "wrists",
    "glutes": "glutes",
    "quads": "quads",
    "quadriceps": "quads",
    "hamstrings": "hamstrings",
    "adductors": "adductors",
    "inner thighs": "adductors",
    "groin": "adductors",
    "abductors": "abductors",
    "calves": "calves",
    "soleus": "calves",
    "shins": "shins",
    "ankles": "ankles",
    "ankle stabilizers": "ankles",
    "feet": "feet",
    "hands": "hands",
    "spine": "spine",
    "cardiovascular system": "cardiovascular system",
}

_WHITESPACE_RE = re.compile(r"\s+")
_ZERO_WIDTH_RE = re.compile(r"[\u200b\u200c\u200d\ufeff]")
_MAX_INSTRUCTION_LENGTH = 420


def normalize_text(value: Any) -> str:
    """Boşlukları ve görünmez karakterleri temizler."""
    if value is None:
        return ""
    text = _ZERO_WIDTH_RE.sub("", str(value))
    text = _WHITESPACE_RE.sub(" ", text).strip()
    return text


def normalize_muscle(value: Any) -> str:
    key = normalize_text(value).lower()
    if not key:
        return ""
    return MUSCLE_NORMALIZATION.get(key, key)


def normalize_muscles(values: Any) -> list[str]:
    result: list[str] = []
    if not isinstance(values, (list, tuple)):
        return result
    for item in values:
        muscle = normalize_muscle(item)
        if muscle and muscle not in result:
            result.append(muscle)
    return result


def clean_instructions(values: Any) -> list[str]:
    """Adım listesini kısa, temiz ve tek satırlık stringlere dönüştürür."""
    result: list[str] = []
    if not isinstance(values, (list, tuple)):
        return result
    for item in values:
        step = normalize_text(item)
        if not step:
            continue
        if len(step) > _MAX_INSTRUCTION_LENGTH:
            step = step[: _MAX_INSTRUCTION_LENGTH - 1].rstrip() + "…"
        result.append(step)
    return result


def load_json(path: str) -> Any:
    with open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def load_upstream_commit(source_dir: str) -> str | None:
    try:
        commit = subprocess.check_output(
            ["git", "-C", source_dir, "rev-parse", "HEAD"],
            stderr=subprocess.DEVNULL,
            text=True,
        ).strip()
        return commit or None
    except Exception:  # pragma: no cover - git yoksa/klon değilse zarif düşüş
        return None


def resolve_base_entry(
    exercise_id: str,
    raw_by_id: dict[str, dict[str, Any]],
    cache: dict[str, dict[str, Any]],
) -> dict[str, Any] | None:
    """Varyant zincirini güvenli (döngü korumalı) şekilde temel kayda çözer."""
    if exercise_id in cache:
        return cache[exercise_id]
    seen: set[str] = set()
    current_id = exercise_id
    current = raw_by_id.get(current_id)
    while current is not None:
        if "name" in current and normalize_text(current.get("name")):
            cache[exercise_id] = current
            return current
        if current_id in seen:
            return None
        seen.add(current_id)
        parent_id = current.get("variantOf")
        if not isinstance(parent_id, str) or parent_id not in raw_by_id:
            return None
        current_id = parent_id
        current = raw_by_id[current_id]
    return None


def build_exercise(
    raw: dict[str, Any],
    raw_by_id: dict[str, dict[str, Any]],
    tr_by_id: dict[str, dict[str, Any]],
    base_cache: dict[str, dict[str, Any]],
) -> dict[str, Any] | None:
    exercise_id = normalize_text(raw.get("id"))
    if not exercise_id:
        return None

    is_variant = "name" not in raw
    source = raw
    if is_variant:
        base = resolve_base_entry(exercise_id, raw_by_id, base_cache)
        if base is not None:
            source = base
        else:
            # Temel kayıt bulunamazsa kimliği korumak için güvenli minimal kayıt.
            return {
                "id": exercise_id,
                "nameEn": f"exercise {exercise_id}",
                "nameTr": f"egzersiz {exercise_id}",
                "bodyPart": "",
                "equipment": "",
                "category": "",
                "primaryMuscles": [],
                "secondaryMuscles": [],
                "instructionsTr": [],
                "variantOf": normalize_text(raw.get("variantOf")) or None,
            }

    base_id = normalize_text(source.get("id")) or exercise_id
    name_en = normalize_text(source.get("name")) or f"exercise {base_id}"
    translation = tr_by_id.get(base_id) or tr_by_id.get(exercise_id) or {}
    if not isinstance(translation, dict):
        translation = {}

    name_tr = normalize_text(translation.get("name")) or name_en

    primary = normalize_muscles([source.get("target")])
    secondary = [
        muscle
        for muscle in normalize_muscles(source.get("secondaryMuscles"))
        if muscle not in primary
    ]

    if clean_instructions(translation.get("instructions")):
        instructions_tr = clean_instructions(translation.get("instructions"))
    else:
        instructions_tr = clean_instructions(source.get("instructions"))

    record: dict[str, Any] = {
        "id": exercise_id,
        "nameEn": name_en,
        "nameTr": name_tr,
        "bodyPart": normalize_text(source.get("bodyPart")).lower(),
        "equipment": normalize_text(source.get("equipment")).lower(),
        "category": normalize_text(source.get("category")).lower(),
        "primaryMuscles": primary,
        "secondaryMuscles": secondary,
        "instructionsTr": instructions_tr,
    }
    if is_variant:
        variant_of = normalize_text(raw.get("variantOf"))
        if variant_of:
            record["variantOf"] = variant_of
    return record


def sort_key(exercise: dict[str, Any]) -> tuple[int, str]:
    raw_id = exercise["id"]
    try:
        numeric = int(raw_id)
    except ValueError:
        numeric = sys.maxsize
    return numeric, raw_id


def build_catalog(source_dir: str) -> tuple[dict[str, Any], dict[str, int]]:
    exercises_dir = os.path.join(source_dir, "catalogue", "exercises")
    tr_path = os.path.join(source_dir, "catalogue", "i18n", "tr.json")

    if not os.path.isdir(exercises_dir):
        raise SystemExit(f"Hata: openGym egzersiz dizini bulunamadı: {exercises_dir}")
    if not os.path.isfile(tr_path):
        raise SystemExit(f"Hata: openGym Türkçe çeviri dosyası bulunamadı: {tr_path}")

    tr_raw = load_json(tr_path)
    tr_by_id: dict[str, dict[str, Any]] = {}
    if isinstance(tr_raw, dict):
        # openGym tr.json şeması: { "<id>": { "name": "...", "instructions": [...] } }
        for key, value in tr_raw.items():
            if isinstance(value, dict):
                tr_by_id[normalize_text(key)] = value
    else:
        raise SystemExit("Hata: tr.json beklenen { \"<id>\": {...} } şemasında değil.")

    raw_by_id: dict[str, dict[str, Any]] = {}
    for path in sorted(glob.glob(os.path.join(exercises_dir, "*.json"))):
        data = load_json(path)
        if not isinstance(data, dict):
            continue
        exercise_id = normalize_text(data.get("id")) or os.path.splitext(os.path.basename(path))[0]
        data["id"] = exercise_id
        raw_by_id[exercise_id] = data

    base_cache: dict[str, dict[str, Any]] = {}
    exercises: list[dict[str, Any]] = []
    for exercise_id in sorted(raw_by_id.keys(), key=lambda i: (int(i) if i.isdigit() else sys.maxsize, i)):
        record = build_exercise(raw_by_id[exercise_id], raw_by_id, tr_by_id, base_cache)
        if record is not None:
            exercises.append(record)
    exercises.sort(key=sort_key)

    canonical = [ex for ex in exercises if "variantOf" not in ex]
    # Çeviri dosyasında adı bulunan temel kayıtlar ve bu adı devralan
    # varyantlar dahil toplam Türkçe ad sayısı.
    translated_name_ids = 0
    translated_instr_ids = 0
    for ex in exercises:
        lookup_id = ex["id"]
        if lookup_id not in tr_by_id and ex.get("variantOf"):
            lookup_id = ex["variantOf"]
        entry = tr_by_id.get(lookup_id)
        if entry and normalize_text(entry.get("name")):
            translated_name_ids += 1
        if entry and clean_instructions(entry.get("instructions")):
            translated_instr_ids += 1

    translated_names_in_tr = sum(
        1 for value in tr_by_id.values() if isinstance(value, dict) and normalize_text(value.get("name"))
    )
    translated_instr_in_tr = sum(
        1
        for value in tr_by_id.values()
        if isinstance(value, dict) and clean_instructions(value.get("instructions"))
    )

    meta: dict[str, Any] = {
        "source": "DuarteSantos8/openGym",
        "sourceUrl": "https://github.com/DuarteSantos8/openGym",
        "license": "GNU AGPLv3",
        "licenseUrl": "https://www.gnu.org/licenses/agpl-3.0.html",
        "copyright": "openGym — Copyright (C) 2026 Duarte Santos",
        "notice": (
            "Egzersiz kataloğu DuarteSantos8/openGym deposundan türetilmiştir; "
            "openGym ve bu türetilmiş veri GNU AGPLv3 lisansı altındadır. "
            "Kaynak ve lisans bildirimi için depo kökündeki NOTICE dosyasına bakın."
        ),
        "generatedBy": "scripts/build_opengym_catalog.py",
        "languageFallback": "tr -> en",
        "muscleVocabulary": "normalized",
        "exerciseCount": len(exercises),
        "canonicalExerciseCount": len(canonical),
        "variantExerciseCount": len(exercises) - len(canonical),
        "translatedNameCount": translated_name_ids,
        "translatedInstructionCount": translated_instr_ids,
        "upstreamTrNameEntries": translated_names_in_tr,
        "upstreamTrInstructionEntries": translated_instr_in_tr,
    }
    upstream_commit = load_upstream_commit(source_dir)
    if upstream_commit:
        meta["upstreamCommit"] = upstream_commit

    catalog = {"meta": meta, "exercises": exercises}
    stats = {
        "total": len(exercises),
        "canonical": len(canonical),
        "variants": len(exercises) - len(canonical),
        "translatedNames": translated_name_ids,
        "translatedInstr": translated_instr_ids,
        "trNameEntries": translated_names_in_tr,
        "trInstrEntries": translated_instr_in_tr,
    }
    return catalog, stats


def default_output_path() -> str:
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(repo_root, "app", "src", "main", "assets", "opengym_exercises.json")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="openGym kataloğunu FatigueLab'in gömülü JSON asset'ine dönüştürür."
    )
    parser.add_argument(
        "--source",
        required=True,
        help="Klonlanmış DuarteSantos8/openGym deposunun kök dizini.",
    )
    parser.add_argument(
        "--output",
        default=default_output_path(),
        help="Üretilecek JSON dosyası (varsayılan: app/src/main/assets/opengym_exercises.json).",
    )
    parser.add_argument(
        "--pretty",
        action="store_true",
        help="Hata ayıklama için girintili JSON üret (varsayılan: kompakt).",
    )
    args = parser.parse_args(argv)

    source_dir = os.path.abspath(args.source)
    output_path = os.path.abspath(args.output)
    catalog, stats = build_catalog(source_dir)

    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    if args.pretty:
        payload = json.dumps(catalog, ensure_ascii=False, indent=2)
    else:
        payload = json.dumps(catalog, ensure_ascii=False, separators=(",", ":"))
    with open(output_path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(payload)
        handle.write("\n")

    size_bytes = os.path.getsize(output_path)
    total = stats["total"] or 1
    print(f"Kaynak dizin       : {source_dir}")
    print(f"Çıktı              : {output_path}")
    print(f"Toplam egzersiz    : {stats['total']} "
          f"(temel: {stats['canonical']}, varyant: {stats['variants']})")
    print(f"Türkçe ad          : {stats['translatedNames']}/{stats['total']} "
          f"(%{stats['translatedNames'] * 100 / total:.1f})")
    print(f"Türkçe adım        : {stats['translatedInstr']}/{stats['total']} "
          f"(%{stats['translatedInstr'] * 100 / total:.1f}; "
          f"tr.json'da adımı olan kayıt: {stats['trInstrEntries']})")
    print(f"Boyut              : {size_bytes} bayt ({size_bytes / 1024:.1f} KB, "
          f"{size_bytes / (1024 * 1024):.2f} MiB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
