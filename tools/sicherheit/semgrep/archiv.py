# Regeltest für archiv.yml (semgrep --test). Synthetisch.
import os

# ruleid: archiv-geheimnis-nicht-aus-umgebung
token = os.environ["ARCHIV_API_TOKEN"]
# ok: archiv-geheimnis-nicht-aus-umgebung
pfad = os.environ.get("ARCHIV_TOKEN_DATEI")
