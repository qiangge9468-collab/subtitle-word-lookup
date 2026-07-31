import csv
import re
import sqlite3
import sys
from pathlib import Path


PHRASE_RE = re.compile(r"^[a-z][a-z' -]*[a-z]$")
PHRASE_PARTICLES = {
    "about", "across", "after", "against", "along", "around", "at", "away", "back", "before",
    "behind", "by", "down", "for", "forward", "from", "in", "into", "of", "off", "on", "out",
    "over", "through", "to", "together", "toward", "towards", "under", "up", "upon", "with",
    "without",
}


def pick(row, *names):
    for name in names:
        value = row.get(name)
        if value:
            return value.strip()
    return ""


def normalize_term(value):
    return " ".join(value.lower().replace("’", "'").split())


def phrase_candidate(word, verb_lemmas):
    tokens = word.split()
    return (
        2 <= len(tokens) <= 5
        and bool(PHRASE_RE.fullmatch(word))
        and tokens[0] in verb_lemmas
        and tokens[1] in PHRASE_PARTICLES
    )


def load_verb_lemmas(csv_path):
    verbs = set()
    with csv_path.open("r", encoding="utf-8-sig", newline="") as source:
        for row in csv.DictReader(source):
            word = normalize_term(pick(row, "word"))
            exchange = pick(row, "exchange")
            if " " not in word and any(f"{kind}:" in exchange for kind in ("p", "d", "i", "3")):
                verbs.add(word)
    return verbs


def exchange_forms(word, exchange):
    values = {}
    for item in exchange.split("/"):
        if ":" not in item:
            continue
        kind, value = item.split(":", 1)
        value = normalize_term(value)
        if value and " " not in value:
            values[kind] = value
    lemma = values.get("0", word)
    result = {(word, lemma), (lemma, lemma)}
    for kind, value in values.items():
        if kind != "0":
            result.add((value, lemma))
    return result


def create_schema(conn):
    conn.executescript(
        """
        CREATE TABLE entries (
            word TEXT PRIMARY KEY,
            phonetic TEXT NOT NULL DEFAULT '',
            translation TEXT NOT NULL DEFAULT '',
            definition TEXT NOT NULL DEFAULT ''
        );
        CREATE TABLE word_forms (
            surface TEXT PRIMARY KEY,
            lemma TEXT NOT NULL
        );
        CREATE TABLE phrases (
            canonical TEXT PRIMARY KEY,
            normalized TEXT NOT NULL UNIQUE,
            meaning TEXT NOT NULL,
            example TEXT NOT NULL DEFAULT '',
            type TEXT NOT NULL DEFAULT 'dictionary_phrase',
            separable INTEGER NOT NULL DEFAULT 0,
            max_gap INTEGER NOT NULL DEFAULT 0,
            priority INTEGER NOT NULL DEFAULT 75,
            source TEXT NOT NULL DEFAULT 'ecdict'
        );
        """
    )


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
        create_schema(conn)
        verb_lemmas = load_verb_lemmas(csv_path)
        word_count = phrase_count = 0
        word_batch, form_batch, phrase_batch = [], [], []

        def flush():
            nonlocal word_count, phrase_count
            if word_batch:
                conn.executemany(
                    "INSERT OR REPLACE INTO entries(word, phonetic, translation, definition) VALUES (?, ?, ?, ?)",
                    word_batch,
                )
                word_count += len(word_batch)
                word_batch.clear()
            if form_batch:
                conn.executemany(
                    "INSERT OR IGNORE INTO word_forms(surface, lemma) VALUES (?, ?)", form_batch
                )
                form_batch.clear()
            if phrase_batch:
                conn.executemany(
                    """
                    INSERT OR REPLACE INTO phrases(
                        canonical, normalized, meaning, type, priority, source
                    ) VALUES (?, ?, ?, ?, ?, ?)
                    """,
                    phrase_batch,
                )
                phrase_count += len(phrase_batch)
                phrase_batch.clear()

        with csv_path.open("r", encoding="utf-8-sig", newline="") as source:
            for row in csv.DictReader(source):
                raw_word = pick(row, "word")
                word = normalize_term(raw_word)
                translation = pick(row, "translation", "trans")
                definition = pick(row, "definition")
                if not word or not (translation or definition):
                    continue
                if " " in word:
                    if raw_word == raw_word.lower() and phrase_candidate(word, verb_lemmas):
                        phrase_batch.append(
                            (word, word, translation or definition, "dictionary_phrase", 75, "ecdict")
                        )
                else:
                    phonetic = pick(row, "phonetic", "phonetic_uk", "phonetic_us")
                    word_batch.append((word, phonetic, translation, definition))
                    form_batch.extend(exchange_forms(word, pick(row, "exchange")))
                if len(word_batch) + len(phrase_batch) >= 5000:
                    flush()
        flush()

        conn.executescript(
            """
            CREATE INDEX idx_entries_word ON entries(word);
            CREATE INDEX idx_word_forms_lemma ON word_forms(lemma);
            CREATE INDEX idx_phrases_normalized ON phrases(normalized);
            PRAGMA user_version=100;
            """
        )
        conn.commit()
        conn.execute("VACUUM")
        print(f"Created {db_path} with {word_count} words and {phrase_count} phrase rows")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
