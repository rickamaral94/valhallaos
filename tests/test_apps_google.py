import json
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from apps_plan import recommend, validate


class AppsGoogleTest(unittest.TestCase):
    def test_catalog_and_google_policy_valid(self):
        self.assertEqual(validate(), [])

    def test_apps_categories_cover_steam_like_needs(self):
        data = json.loads((ROOT / "config" / "apps.json").read_text(encoding="utf-8"))
        categories = {c["id"]: [a["id"] for a in c["apps"]] for c in data["categories"]}
        self.assertIn("browser", categories["internet"])
        self.assertIn("files", categories["arquivos"])
        self.assertIn("play_store", categories["lojas"])
        self.assertIn("android_settings", categories["sistema"])
        self.assertTrue(data["launcher_rules"]["apps_tab"])

    def test_recommendations(self):
        self.assertEqual(recommend()["edition"], "lite")
        self.assertEqual(recommend(needs_play_store=True)["edition"], "full")
        self.assertEqual(recommend(needs_google_login=True)["edition"], "full")
        self.assertEqual(
            recommend(wants_degoogle=True, accepts_experimental=True)["edition"],
            "microg_experimental",
        )
        self.assertEqual(recommend(wants_degoogle=True)["edition"], "lite")

    def test_no_edition_guarantees_strong_integrity(self):
        data = json.loads((ROOT / "config" / "google-services.json").read_text(encoding="utf-8"))
        for edition in data["editions"].values():
            self.assertFalse(edition["play_integrity"]["device_or_strong_guaranteed"])
        self.assertEqual(data["recommended_default"], "lite")

    def test_frontend_has_apps_section_and_google_editions(self):
        html = (ROOT / "frontend" / "index.html").read_text(encoding="utf-8")
        for text in [
            "Aplicativos", "Chrome / Navegador", "Arquivos", "Google Play Store",
            "Configurações Android", "Todos os aplicativos", "Full — Google real",
            "Lite — sem Google", "microG experimental", "Play Integrity",
        ]:
            self.assertIn(text, html)


if __name__ == "__main__":
    unittest.main()
