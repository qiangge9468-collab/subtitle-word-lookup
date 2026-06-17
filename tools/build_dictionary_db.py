import csv
import sqlite3
import sys
from pathlib import Path


def pick(row, *names):
    for name in names:
        value = row.get(name)
        if value:
            return value.strip()
    return ""


def main():
    if len(sys.argv) != 3:
        raise SystemExit("Usage: python tools/build_dictionary_db.py <ecdict.csv> <dictionary.db>")

    csv_path = Path(sys.argv[1])
    db_path = Path(sys.argv[2])
    if not csv_path.exists():
        raise SystemExit(f"CSV not found: {csv_path}")

    db_path.parent.mkdir(parents=True, exist_ok=True)
    if db_path.exists():
        db_path.unlink()

    conn = sqlite3.connect(db_path)
    try:
        conn.execute("PRAGMA journal_mode=OFF")
        conn.execute("PRAGMA synchronous=OFF")
        conn.execute(
            """
            CREATE TABLE entries (
                word TEXT PRIMARY KEY,
                phonetic TEXT NOT NULL DEFAULT '',
                translation TEXT NOT NULL DEFAULT '',
                definition TEXT NOT NULL DEFAULT ''
            )
            """
        )

        inserted = 0
        with csv_path.open("r", encoding="utf-8-sig", newline="") as f:
            reader = csv.DictReader(f)
            batch = []
            for row in reader:
                word = pick(row, "word").lower()
                if not word or " " in word:
                    continue
                translation = pick(row, "translation", "trans")
                definition = pick(row, "definition")
                if not translation and not definition:
                    continue
                phonetic = pick(row, "phonetic", "phonetic_uk", "phonetic_us")
                batch.append((word, phonetic, translation, definition))
                if len(batch) >= 5000:
                    conn.executemany(
                        "INSERT OR REPLACE INTO entries(word, phonetic, translation, definition) VALUES (?, ?, ?, ?)",
                        batch,
                    )
                    inserted += len(batch)
                    batch.clear()

            if batch:
                conn.executemany(
                    "INSERT OR REPLACE INTO entries(word, phonetic, translation, definition) VALUES (?, ?, ?, ?)",
                    batch,
                )
                inserted += len(batch)

        conn.execute("CREATE INDEX idx_entries_word ON entries(word)")
        conn.commit()
        conn.execute("VACUUM")
        print(f"Created {db_path} with {inserted} entries")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
