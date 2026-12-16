# language: de
@spec-09 @kbprivatablauf @infra-jahresfreigabe-privat-export
Funktionalität: Privater Scan-Eingang mit unverändertem Seed

  Szenario: Ein privates Trennblatt läuft mit dem zugeordneten Scan durch die Stapelverarbeitung
    Angenommen der Privatmandant mit dem unveränderten Seed ist angelegt
    Wenn ein Scan mit einem privaten Trennblatt über die Zuordnung «scan-fabian=fabian-aschwanden» eingeht
    Dann wird der Stapel im privaten Mandanten mit der vorbelegten Art «BANKAUSZUG» getrennt
