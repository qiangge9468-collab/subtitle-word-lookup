import csv
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


class DictionaryBuilderTest(unittest.TestCase):
    def test_imports_words_forms_and_phrases(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "sample.csv"
            target = root / "dictionary.db"
            with source.open("w", encoding="utf-8", newline="") as stream:
                writer = csv.DictWriter(
                    stream,
                    fieldnames=["word", "phonetic", "translation", "definition", "exchange"],
                )
                writer.writeheader()
                writer.writerow({
                    "word": "head", "translation": "前往", "exchange": "p:headed/i:heading/3:heads"
                })
                writer.writerow({"word": "head down", "translation": "前往；朝……方向去"})
                writer.writerow({
                    "word": "make", "translation": "制作", "exchange": "p:made/d:made/i:making/3:makes"
                })
                writer.writerow({"word": "making", "translation": "制作"})
                writer.writerow({"word": "New York", "translation": "纽约"})

            subprocess.run(
                [sys.executable, str(Path(__file__).with_name("build_dictionary_db.py")), str(source), str(target)],
                check=True,
            )
            database = sqlite3.connect(target)
            try:
                self.assertEqual(
                    ("head",),
                    database.execute("SELECT lemma FROM word_forms WHERE surface='headed'").fetchone(),
                )
                self.assertEqual(
                    ("head down",),
                    database.execute("SELECT canonical FROM phrases WHERE normalized='head down'").fetchone(),
                )
                self.assertEqual(
                    ("make",),
                    database.execute("SELECT lemma FROM word_forms WHERE surface='making'").fetchone(),
                )
                self.assertIsNone(
                    database.execute("SELECT canonical FROM phrases WHERE normalized='new york'").fetchone()
                )
            finally:
                database.close()


if __name__ == "__main__":
    unittest.main()
