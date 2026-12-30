Die Service-Schlüssel-Allowlist in `tools/pruefe_compose_konsistenz.py` spiegelt `SERVICE_KEYS` aus
der Infra-Policy. Bei Änderungen an der Policy im Repo `Urinet-ch/infomaniak-vps` sind die Allowlist
und die zugehörigen Tests zeitgleich nachzuführen.

Die Prüfung verwendet die im Archiv-Repository hinterlegte Liste; sie lädt die Infra-Policy nicht
nach. Der Abgleich mit der dort geltenden Fassung ist deshalb bei Änderungen separat nötig.
