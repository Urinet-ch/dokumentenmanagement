#!/usr/bin/env python3
"""Erzeugt einen SQL-Export für genau 50 gemessene Fotos, ohne DB-Verbindung."""

import argparse
import json
from pathlib import Path
from uuid import UUID

from bestand import pruefung, schreiben


def sql(ids):
    if not isinstance(ids, list) or len(ids) != 50 or not all(isinstance(wert, str) for wert in ids):
        raise ValueError("Genau 50 verschiedene Foto-IDs erforderlich.")
    ids = [str(UUID(wert)) for wert in ids]
    if len(set(ids)) != 50:
        raise ValueError("Genau 50 verschiedene Foto-IDs erforderlich.")
    liste = ",".join(f"'{wert}'::uuid" for wert in ids)
    return "\\set ON_ERROR_STOP on\nSET TIME ZONE 'UTC';\n" + pruefung() + f"""
COPY (
 SELECT d.id,
 CASE WHEN (SELECT count(*) FROM m_last.ki_texte
            WHERE id=1 AND ki_freigegeben=false)=1
      AND bool_and(a.status='FERTIG' AND a.gestartet IS NOT NULL
                    AND a.beendet IS NOT NULL AND a.beendet>=a.gestartet)
      AND count(a.id)=1 AND d.status='EINGANGSKORB'
      AND d.pdfa_fehlt=false AND d.seiten>0 AND length(btrim(coalesce(d.volltext,'')))>0
      AND NOT EXISTS (
          SELECT 1 FROM public.auftrag ki
          WHERE ki.mandant='last' AND ki.typ='KI_VORSCHLAG'
            AND ki.nutzlast->>'dokumentId'=d.id::text
      )
      THEN 'FERTIG' ELSE 'FEHLER' END AS status,
 sum(a.versuche) AS versuche, count(a.id) AS auftraege,
 min(a.gestartet) AS gestartet, max(a.beendet) AS beendet,
 CASE WHEN (SELECT ki_freigegeben FROM m_last.ki_texte WHERE id=1)
      THEN 'FREIGEGEBEN' ELSE 'NICHT_GEMESSEN' END AS ki_status
 FROM m_last.dokument d LEFT JOIN public.auftrag a
 ON a.mandant='last' AND a.nutzlast->>'dokumentId'=d.id::text
 AND a.typ='VERARBEITEN'
 WHERE d.id IN ({liste})
 GROUP BY d.id, d.status ORDER BY d.id
) TO STDOUT WITH CSV HEADER;
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ids", type=Path)
    parser.add_argument("ausgabe", type=Path)
    args = parser.parse_args()
    try:
        schreiben(args.ausgabe, sql(json.loads(args.ids.read_text())))
    except (OSError, ValueError, TypeError):
        parser.exit(2, "Auftrags-Export nicht erzeugt; IDs und neuen geschützten Ausgabepfad prüfen.\n")


if __name__ == "__main__":
    main()
