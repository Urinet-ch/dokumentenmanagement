#!/usr/bin/env python3
"""Speicherbudget des Zielhosts vor dem Deploy prüfen (Req 16.18, tech.md «Plattform und Betrieb»).

Liest `docker compose config --format json` auf stdin. Jeder Dienst braucht mem_limit und cpus; bei gültiger
Abhängigkeit ist der Spitzenwert die Summe der übrigen Dienste plus `max(api, migration)`. Der Betriebsweg muss zuvor
die alte API anhalten. Ohne erfolgreiche Migrationsabhängigkeit gilt die Summe aller Dienste. Aufruf:
  docker compose -f deploy/infomaniak/compose.yml config --format json | pruefe-speicherbudget.py <MiB> <cpus>
"""
import json
import sys
from decimal import Decimal

PROBE_BUDGET_MIB = Decimal(2048)
PROBE_BUDGET_CPUS = Decimal("0.6")  # Req 16.30, Entscheid Fabian 05.12.2026 (#945)
PROBE_PHASEN = (
    ("db", "restore-db"),
    ("db", "realm-import"),
    ("db", "kc", "api", "restore-auth"),
    ("db", "kc", "api", "restore-vorbereitung"),
    ("db", "kc", "api", "restore"),
)
PROBE_DIENSTE = set().union(*map(set, PROBE_PHASEN))


def pruefe_probe(dienste: dict) -> int:
    fehler = []
    if set(dienste) != PROBE_DIENSTE:
        fehler.append("Probe-Dienste entsprechen nicht den geprüften Budgetphasen.")
    phasen = []
    for phase in PROBE_PHASEN:
        if any(name not in dienste or "mem_limit" not in dienste[name] or "cpus" not in dienste[name]
               for name in phase):
            fehler.append(f"Probe-Budgetphase unvollständig: {', '.join(phase)}")
            continue
        speicher = sum(
            Decimal(int(dienste[name]["mem_limit"])) / (1024 * 1024) for name in phase
        )
        cpus = sum((Decimal(str(dienste[name]["cpus"])) for name in phase), Decimal(0))
        phasen.append((phase, speicher, cpus))
    if phasen:
        phase, speicher, cpus = max(phasen, key=lambda werte: (werte[1], werte[2]))
        print(f"Probe-Maximum gleichzeitig: {speicher:.0f} MiB, {cpus} CPU ({', '.join(phase)})")
        print(f"Probe-Budget: {PROBE_BUDGET_MIB:.0f} MiB, {PROBE_BUDGET_CPUS} CPU")
        if any(speicherwert > PROBE_BUDGET_MIB or cpuwert > PROBE_BUDGET_CPUS
               for _, speicherwert, cpuwert in phasen):
            fehler.append("Gleichzeitig laufende Probe-Dienste überschreiten den Anteil der Produktions-api.")
    for fehlertext in fehler:
        print(f"::error::{fehlertext}")
    return 1 if fehler else 0


def main() -> int:
    budget_mib, budget_cpus = Decimal(sys.argv[1]), Decimal(sys.argv[2])
    compose = json.load(sys.stdin)
    dienste = compose["services"]
    summe_mib, summe_cpus, fehler = Decimal(0), Decimal(0), []
    ressourcen = {}
    for name, dienst in sorted(dienste.items()):
        if "mem_limit" not in dienst or "cpus" not in dienst:
            fehler.append(f"Dienst {name} ohne mem_limit oder cpus")
            continue
        mib = Decimal(int(dienst["mem_limit"])) / (1024 * 1024)
        cpus = Decimal(str(dienst["cpus"]))
        ressourcen[name] = (mib, cpus)
        summe_mib += mib
        summe_cpus += cpus
        print(f"{name}: {mib:.0f} MiB, {cpus} CPU")
        if name == "sftp" and (mib != Decimal(96) or cpus != Decimal("0.1")):
            fehler.append("Dienst sftp muss nach E11 genau 96 MiB und 0.1 CPU erhalten.")
    if compose.get("name") == "archiv-probe":
        print(f"Deklarierte Summe (nicht gleichzeitig): {summe_mib:.0f} MiB, {summe_cpus} CPU")
        return pruefe_probe(dienste)

    spitzen_mib, spitzen_cpus = summe_mib, summe_cpus
    if "api" in ressourcen and "migration" in ressourcen:
        print(f"Deklarierte Summe (nicht gleichzeitig): {summe_mib:.0f} MiB, {summe_cpus} CPU")
        migration_abhaengigkeit = (
            dienste.get("api", {}).get("depends_on", {}).get("migration", {})
        )
        if migration_abhaengigkeit.get("condition") != "service_completed_successfully":
            fehler.append("API muss auf den erfolgreichen Abschluss der Migration warten.")
        else:
            sonstige = set(ressourcen) - {"api", "migration"}
            sonstige_mib = sum((ressourcen[name][0] for name in sonstige), Decimal(0))
            sonstige_cpus = sum((ressourcen[name][1] for name in sonstige), Decimal(0))
            spitzen_mib = sonstige_mib + max(ressourcen["api"][0], ressourcen["migration"][0])
            spitzen_cpus = sonstige_cpus + max(ressourcen["api"][1], ressourcen["migration"][1])
            print(f"Geordnete Startphase: höchstens {spitzen_mib:.0f} MiB, {spitzen_cpus} CPU "
                  "(API und Migration nacheinander)")

    print(f"Budgetierter Spitzenwert: {spitzen_mib:.0f} MiB (Budget {budget_mib}), "
          f"{spitzen_cpus} CPU (Budget {budget_cpus})")
    if spitzen_mib > budget_mib or spitzen_cpus > budget_cpus:
        fehler.append("Spitzenwert über dem Speicherbudget des Zielhosts: Req 16.18 tritt ein. Deploy abbrechen und Budget "
                      "anpassen.")
    for f in fehler:
        print(f"::error::{f}")
    return 1 if fehler else 0


if __name__ == "__main__":
    sys.exit(main())
