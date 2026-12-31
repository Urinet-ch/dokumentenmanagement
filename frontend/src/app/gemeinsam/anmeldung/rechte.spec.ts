import { darf, rolleAusRealmRollen } from './rechte';

describe('Rechte (Req 2.2, 2.6)', () => {
  it('nimmt bei mehreren Archiv-Rollen nur die stärkste', () => {
    expect(rolleAusRealmRollen(['treuhaender', 'mitarbeiter'])).toBe('mitarbeiter');
    expect(rolleAusRealmRollen(['mitarbeiter', 'inhaber', 'offline_access'])).toBe('inhaber');
    expect(rolleAusRealmRollen(['offline_access'])).toBeNull();
    expect(rolleAusRealmRollen(undefined)).toBeNull();
  });

  it('erlaubt nur, was die Rechtematrix erlaubt', () => {
    expect(darf('treuhaender', 'A2')).toBe(true);
    expect(darf('treuhaender', 'A1')).toBe(false);
    expect(darf('treuhaender', 'A3')).toBe(true);
    expect(darf('treuhaender', 'A4')).toBe(true);
    expect(darf('mitarbeiter', 'A1')).toBe(true);
    expect(darf('mitarbeiter', 'A3')).toBe(false);
    expect(darf('mitarbeiter', 'A4')).toBe(true);
    expect(darf('mitarbeiter', 'A12')).toBe(false);
    expect(darf('geschaeftsstelle', 'A13')).toBe(false);
    expect(darf('inhaber', 'A14')).toBe(true);
    expect(darf(null, 'A2')).toBe(false);
  });

  it('erlaubt den Jahresexport nur Inhaber und Treuhänder (Spec 02, Req 7.5)', () => {
    expect(darf('inhaber', 'EXPORT')).toBe(true);
    expect(darf('treuhaender', 'EXPORT')).toBe(true);
    expect(darf('mitarbeiter', 'EXPORT')).toBe(false);
    expect(darf('geschaeftsstelle', 'EXPORT')).toBe(false);
  });

  it('erlaubt Wissenseinstellungen und OKF-Export nur dem Inhaber (A19)', () => {
    expect(darf('inhaber', 'A19')).toBe(true);
    for (const rolle of ['treuhaender', 'mitarbeiter', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A19')).toBe(false);
    }
  });

  it('erlaubt die Markierung von Wissensquellen nur Inhaber und Geschäftsstelle (A16)', () => {
    expect(darf('inhaber', 'A16')).toBe(true);
    expect(darf('geschaeftsstelle', 'A16')).toBe(true);
    expect(darf('mitarbeiter', 'A16')).toBe(false);
    expect(darf('treuhaender', 'A16')).toBe(false);
  });

  it('erlaubt die Benutzerübersicht nur dem Inhaber (A21)', () => {
    expect(darf('inhaber', 'A21')).toBe(true);
    for (const rolle of ['treuhaender', 'mitarbeiter', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A21')).toBe(false);
    }
  });

  it('erlaubt die Chat-Auswertung nur dem Inhaber (A24)', () => {
    expect(darf('inhaber', 'A24')).toBe(true);
    for (const rolle of ['treuhaender', 'mitarbeiter', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A24')).toBe(false);
    }
  });

  it('erlaubt Stapel-Einsicht A25 lesend und Stapel-Aktionen A26 ohne Treuhänder', () => {
    for (const rolle of ['inhaber', 'treuhaender', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A25')).toBe(true);
    }
    expect(darf('mitarbeiter', 'A25')).toBe(false);
    for (const rolle of ['inhaber', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A26')).toBe(true);
    }
    for (const rolle of ['mitarbeiter', 'treuhaender'] as const) {
      expect(darf(rolle, 'A26')).toBe(false);
    }
  });

  it('erlaubt Einstellungen und Benutzerverwaltung nur dem Inhaber (A20 bis A23)', () => {
    for (const aktion of ['A20', 'A21', 'A22', 'A23'] as const) {
      expect(darf('inhaber', aktion)).toBe(true);
      for (const rolle of ['mitarbeiter', 'treuhaender', 'geschaeftsstelle'] as const) {
        expect(darf(rolle, aktion)).toBe(false);
      }
    }
  });

  it('erlaubt Quellen ansehen mit A27 und Quellen pflegen nur mit A28', () => {
    for (const rolle of ['inhaber', 'treuhaender', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A27')).toBe(true);
    }
    expect(darf('mitarbeiter', 'A27')).toBe(false);
    expect(darf('inhaber', 'A28')).toBe(true);
    for (const rolle of ['mitarbeiter', 'treuhaender', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A28')).toBe(false);
    }
  });

  it('erlaubt Steuer-Leserechte dem Treuhänder nur mit Jahresfreigabe (A32 bis A35)', () => {
    for (const aktion of ['A32', 'A33', 'A34', 'A35'] as const) {
      expect(darf('inhaber', aktion)).toBe(true);
      expect(darf('treuhaender', aktion)).toBe(true);
      expect(darf('mitarbeiter', aktion)).toBe(false);
      expect(darf('geschaeftsstelle', aktion)).toBe(false);
    }
    for (const aktion of ['A30', 'A31', 'A36', 'A37'] as const) {
      expect(darf('inhaber', aktion)).toBe(true);
      expect(darf('treuhaender', aktion)).toBe(false);
      expect(darf('mitarbeiter', aktion)).toBe(false);
      expect(darf('geschaeftsstelle', aktion)).toBe(false);
    }
  });

  it('zeigt Vollständigkeit nur mit voller Berichtssicht und erlaubt Begründungen nur dem Inhaber', () => {
    for (const rolle of ['inhaber', 'treuhaender', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'VOLLSTAENDIGKEIT')).toBe(true);
    }
    expect(darf('mitarbeiter', 'VOLLSTAENDIGKEIT')).toBe(false);
    expect(darf('inhaber', 'A29')).toBe(true);
    for (const rolle of ['mitarbeiter', 'treuhaender', 'geschaeftsstelle'] as const) {
      expect(darf(rolle, 'A29')).toBe(false);
    }
  });

  it('erlaubt Wissensentwürfe Inhaber und Geschäftsstelle, ohne A19 zu erweitern', () => {
    expect(darf('inhaber', 'A17')).toBe(true);
    expect(darf('geschaeftsstelle', 'A17')).toBe(true);
    expect(darf('mitarbeiter', 'A17')).toBe(false);
    expect(darf('treuhaender', 'A17')).toBe(false);
    expect(darf('geschaeftsstelle', 'A19')).toBe(false);
  });

  it('erlaubt Eingangskorb-Aktionen A6–A10 nur Inhaber und Geschäftsstelle (Req 2.6)', () => {
    for (const aktion of ['A6', 'A7', 'A8', 'A9', 'A10'] as const) {
      expect(darf('inhaber', aktion)).toBe(true);
      expect(darf('geschaeftsstelle', aktion)).toBe(true);
      expect(darf('mitarbeiter', aktion)).toBe(false);
      expect(darf('treuhaender', aktion)).toBe(false);
    }
  });
});
