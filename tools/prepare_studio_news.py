"""Prepare local copies of both current OTA manifests with a newer news issue."""
import argparse
import json
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NAMES = ("gemini-latest.json", "gemini-lite-latest.json")


def validate(news):
    revision = news["revision"]
    if type(revision) is not int or not 1 <= revision <= 9999999999:
        raise ValueError("Проверьте номер выпуска")
    if not isinstance(news["items"], list) or not 1 <= len(news["items"]) <= 6:
        raise ValueError("Оставьте от одной до шести записей")
    for item in news["items"]:
        if date.fromisoformat(item["date"]).isoformat() != item["date"]:
            raise ValueError("Нужна дата ГГГГ-ММ-ДД")
        if item["action"] not in ("accessibility", "badges", "gestures", "guide", "telegram", "none"):
            raise ValueError("Неизвестная кнопка")
        for pair in (item["ru"], item.get("en", item["ru"])):
            if not isinstance(pair, list) or len(pair) != 2:
                raise ValueError("Нужны заголовок и текст")
            for text, limit in zip(pair, (68, 600)):
                if not isinstance(text, str) or not text.strip() or len(text.encode("utf-16-le")) > 2 * limit:
                    raise ValueError(f"Проверьте текст длиной до {limit} символов")
    return revision


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifests", type=Path)
    args = parser.parse_args()
    news = json.loads((ROOT / "app/assets/studio-news.json").read_bytes())
    revision = validate(news)
    result = {}
    for name in NAMES:
        data = json.loads((args.manifests / name).read_bytes())
        if revision <= data.get("studioNews", {}).get("revision", 0):
            raise ValueError(f"Увеличьте revision относительно {name}")
        data["studioNews"] = news
        result[name] = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    target = ROOT / "build/studio-news" / str(revision)
    if target.resolve() == args.manifests.resolve():
        raise ValueError("Выберите отдельную папку с исходными манифестами")
    target.mkdir(parents=True, exist_ok=True)
    for name, text in result.items():
        (target / name).write_text(text, encoding="utf-8")
    print(target)


if __name__ == "__main__":
    main()
