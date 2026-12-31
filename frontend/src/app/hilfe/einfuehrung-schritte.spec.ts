import { Aktion, Rolle, WISSEN_AKTIONEN, darf } from '../gemeinsam/anmeldung/rechte';
import { MENUE } from '../gemeinsam/navigation';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { HILFE_KATALOG } from './hilfe-katalog';
import { sichtbareAnker, sichtbareAbschnitte } from './hilfe-sichtbar';
import { einfuehrungSchritte } from './einfuehrung-schritte';

describe('Einführung nach Rechten', () => {
  it.each<{ rolle: Rolle; titel: string[]; bereiche: string[] }>([
    {
      rolle: 'inhaber',
      titel: [
        'Willkommen im Archiv',
        'Dokumente erfassen',
        'Prüfen und bestätigen',
        'Finden',
        'Bestand und Abschluss',
        'Hilfe finden',
      ],
      bereiche: [
        'Kontakte',
        'Importe',
        'Jahresexport',
        'Dokumentarten',
        'Zugriffsprotokoll',
        'API-Tokens',
      ],
    },
    {
      rolle: 'mitarbeiter',
      titel: [
        'Willkommen im Archiv',
        'Dokumente erfassen',
        'Ihre erfassten Dokumente',
        'Finden',
        'Hilfe finden',
      ],
      bereiche: [],
    },
    {
      rolle: 'treuhaender',
      titel: [
        'Willkommen im Archiv',
        'Eingangskorb ansehen',
        'Finden',
        'Bestand und Abschluss',
        'Hilfe finden',
      ],
      bereiche: ['Jahresexport'],
    },
    {
      rolle: 'geschaeftsstelle',
      titel: [
        'Willkommen im Archiv',
        'Dokumente erfassen',
        'Prüfen und bestätigen',
        'Finden',
        'Bestand und Abschluss',
        'Hilfe finden',
      ],
      bereiche: ['Kontakte'],
    },
  ])('zeigt für $rolle nur erlaubte Schritte und Bereiche', ({ rolle, titel, bereiche }) => {
    const schritte = einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle);
    expect(schritte.map((schritt) => schritt.titel)).toEqual(titel);
    expect(
      schritte.flatMap((schritt) => schritt.bereiche?.map((bereich) => bereich.text) ?? []),
    ).toEqual(bereiche);
    expect(schritte.length).toBeLessThanOrEqual(6);
  });

  it.each<Rolle>(['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'])(
    'ändert bei %s nur den Branding-Namen, nicht die Einführungstexte (Req 2.4)',
    (rolle) => {
      const aktionen = (aktion: Aktion) => darf(rolle, aktion);
      const erste = einfuehrungSchritte(aktionen, 'Muster Eins', rolle);
      const zweite = einfuehrungSchritte(aktionen, 'Muster Zwei', rolle);
      expect(erste[0].titel).toContain('Muster Eins');
      expect(zweite[0].titel).toContain('Muster Zwei');
      expect({ ...erste[0], titel: '' }).toEqual({ ...zweite[0], titel: '' });
      expect(erste.slice(1)).toEqual(zweite.slice(1));
    },
  );

  it.each<Rolle>(['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'])(
    'verweist bei %s nur auf vorhandene und sichtbare Hilfe-Anker',
    (rolle) => {
      const anker = sichtbareAnker(sichtbareAbschnitte(HILFE_KATALOG, rolle));
      const schritte = einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle);

      for (const schritt of schritte) {
        expect(
          HILFE_KATALOG.some((eintrag) => eintrag.anker === schritt.anker),
          schritt.anker,
        ).toBe(true);
        expect(anker.has(schritt.anker), `${rolle}: ${schritt.anker}`).toBe(true);
      }
    },
  );

  it.each<Rolle>(['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'])(
    'nennt bei %s ohne freigeschaltetes Wissen die Wissensbasis nicht (Spec 04, Req 22.5)',
    (rolle) => {
      const ohne = einfuehrungSchritte(
        (aktion) => darf(rolle, aktion) && !WISSEN_AKTIONEN.has(aktion),
        'Archiv',
        rolle,
      );
      const mit = einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle);
      expect(ohne.some((schritt) => schritt.text.includes(TEXTE.einfuehrung.wissen))).toBe(false);
      expect(mit.some((schritt) => schritt.text.includes(TEXTE.einfuehrung.wissen))).toBe(true);
    },
  );

  it('sagt Treuhändern, dass im Eingangskorb nur bestätigte Dokumente sichtbar sind', () => {
    const schritt = einfuehrungSchritte(
      (aktion) => darf('treuhaender', aktion),
      'Archiv',
      'Treuhänder',
    ).find(({ titel }) => titel === 'Eingangskorb ansehen');

    expect(schritt?.text).toBe(
      'Im Eingangskorb sehen Sie die für Sie sichtbaren, bereits bestätigten Dokumente nur zur Ansicht. Unbestätigte Dokumente bleiben ausgeblendet. Prüfen und Bestätigen sind anderen Rollen vorbehalten.',
    );
  });

  it.each(['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'] as const)(
    'prüft bei %s die für die Rolle vorgesehenen Bereiche und Hinweise',
    (rolle) => {
      const schritte = einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle);
      const text = [
        ...schritte.flatMap(({ titel, text, bereiche }) => [
          titel,
          text,
          ...(bereiche ?? []).flatMap((bereich) => [bereich.text, bereich.beschreibung]),
        ]),
      ]
        .join(' ')
        .toLowerCase();

      for (const punkt of MENUE.filter(({ aktion }) => !darf(rolle, aktion))) {
        expect(text, `${rolle}: ${punkt.text}`).not.toContain(punkt.text.toLowerCase());
      }
      // Ohne A7 nennt der Text nach design.md («Schritte der Einführung») höchstens, dass andere bestätigen.
      const pruefen = schritte.filter(({ titel }) => titel === 'Prüfen und bestätigen');
      expect(pruefen).toHaveLength(darf(rolle, 'A7') ? 1 : 0);
    },
  );

  it('prüft die Einführungstexte', () => {
    const text = (['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'] as const)
      .flatMap((rolle) =>
        einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle).flatMap(
          ({ titel, text, bereiche }) => [
            titel,
            text,
            ...(bereiche ?? []).flatMap((bereich) => [bereich.text, bereich.beschreibung]),
          ],
        ),
      )
      .join(' ');

    expect(text).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.-]+/);
    expect(text).not.toMatch(/(?:\+|00)\d{2}[\s\d]{6,}/);
    expect(text).not.toMatch(/\b0\d{2}[ /]?\d{3}[ ]?\d{2}[ ]?\d{2}\b/);
    expect(text).not.toMatch(/\b[A-Z]{2}\d{2}(?: ?[A-Z0-9]{4}){3,}/);
  });

  it('zeigt die Steuerübersicht nur bei Verfügbarkeit und Recht A32', () => {
    const bereiche = (rolle: Rolle, aktiv: boolean) =>
      einfuehrungSchritte((aktion) => darf(rolle, aktion), 'Archiv', rolle, aktiv).flatMap(
        (schritt) => schritt.bereiche?.map((bereich) => bereich.text) ?? [],
      );
    expect(bereiche('inhaber', true)).toContain('Steuerübersicht');
    expect(bereiche('inhaber', false)).not.toContain('Steuerübersicht');
    expect(bereiche('treuhaender', true)).toContain('Steuerübersicht');
    expect(bereiche('mitarbeiter', true)).not.toContain('Steuerübersicht');
    expect(bereiche('geschaeftsstelle', true)).not.toContain('Steuerübersicht');
  });

  it('erwähnt Steuerfragen in der Einführung nur bei aktiver Steuerfunktion', () => {
    const finden = (aktiv: boolean) =>
      einfuehrungSchritte((aktion) => darf('inhaber', aktion), 'Archiv', 'Inhaber', aktiv).find(
        ({ titel }) => titel === 'Finden',
      )?.text ?? '';

    expect(finden(false)).not.toContain('Steuerunterlagen');
    expect(finden(true)).toContain('nach bestätigten Steuerunterlagen fragen');
    expect(finden(true)).toContain('wird der Durchgang nicht gespeichert');
  });

  it('erwähnt Steuervorschläge nur mit aktiver Funktion und Rechten zur Auswahl', () => {
    const pruefen = (aktiv: boolean, fehlendesRecht?: Aktion) =>
      einfuehrungSchritte(
        (aktion) => darf('inhaber', aktion) && aktion !== fehlendesRecht,
        'Archiv',
        'Inhaber',
        aktiv,
      ).find(({ titel }) => titel === 'Prüfen und bestätigen')?.text ?? '';

    expect(pruefen(true)).toContain('Ohne Auswahl bestätigt das Dokument keinen Steuervorschlag');
    expect(pruefen(false)).not.toContain('Steuervorschlag');
    expect(pruefen(true, 'A31')).not.toContain('Steuervorschlag');
    expect(pruefen(true, 'A32')).not.toContain('Steuervorschlag');
  });

  it('nennt die Steuermappe in der Einführung nur bei A34 und aktiver Steuerfunktion', () => {
    const beschreibung = (rolle: Rolle, aktiv: boolean, mappe: boolean) =>
      einfuehrungSchritte(
        (aktion) => darf(rolle, aktion) && (aktion !== 'A34' || mappe),
        'Archiv',
        rolle,
        aktiv,
        true,
      )
        .flatMap((schritt) => schritt.bereiche ?? [])
        .find((bereich) => bereich.text === 'Steuerübersicht')?.beschreibung;

    expect(beschreibung('inhaber', true, true)).toContain(
      'PDF-Steuermappen anfordern und herunterladen',
    );
    expect(beschreibung('treuhaender', true, true)).toContain(
      'PDF-Steuermappen anfordern und herunterladen',
    );
    expect(beschreibung('inhaber', true, false)).not.toContain('PDF-Steuermappe');
    expect(beschreibung('treuhaender', false, true)).toBeUndefined();
    expect(beschreibung('mitarbeiter', true, true)).toBeUndefined();
  });

  it('beschreibt für Treuhänder den Jahresexport mit Jahresfreigabe und Sichtfilter', () => {
    const jahresexport = einfuehrungSchritte(
      (aktion) => darf('treuhaender', aktion),
      'Archiv',
      'Treuhänder',
    )
      .flatMap((schritt) => schritt.bereiche ?? [])
      .find((bereich) => bereich.text === 'Jahresexport')?.beschreibung;

    expect(jahresexport).toContain('eigene Jahresexporte nur für Jahre mit aktiver Freigabe');
    expect(jahresexport).toContain('nur Dokumente, die Sie sehen dürfen');
    expect(jahresexport).toContain('nur der Inhaber');
    expect(jahresexport).toContain('eine Bedienfläche dafür gibt es derzeit nicht');
  });
});
