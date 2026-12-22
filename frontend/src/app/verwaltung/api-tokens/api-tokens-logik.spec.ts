import { ApiToken } from '../../gemeinsam/api';
import {
  ablaufdatumGueltig,
  ablaufdatumText,
  ausstellungMoeglich,
  heuteInZurich,
  langeUngenutzt,
  scopeText,
  sortiereApiTokens,
  spaetestesAblaufdatum,
  tokenStatus,
} from './api-tokens-logik';

describe('API-Token-Logik', () => {
  it('sortiert aktive vor widerrufenen, ungenutzte zuerst und Gleichstände nach Erstellung', () => {
    const tokens: ApiToken[] = [
      { id: 'widerrufen', aktiv: false, zuletzt: null, erstellt: '2026-01-01T00:00:00Z' },
      { id: 'neu', aktiv: true, zuletzt: null, erstellt: '2026-02-01T00:00:00Z' },
      {
        id: 'frueh',
        aktiv: true,
        zuletzt: '2026-03-01T00:00:00Z',
        erstellt: '2026-01-01T00:00:00Z',
      },
      {
        id: 'spaet',
        aktiv: true,
        zuletzt: '2026-03-01T00:00:00Z',
        erstellt: '2026-02-01T00:00:00Z',
      },
    ];

    expect(sortiereApiTokens(tokens).map((token) => token.id)).toEqual([
      'neu',
      'frueh',
      'spaet',
      'widerrufen',
    ]);
    expect(tokens[0].id).toBe('widerrufen');
  });

  it('sortiert nach zuletzt aufsteigend, auch bei Offsets und Sekundenbruchteilen', () => {
    const tokens: ApiToken[] = [
      { id: 'c', aktiv: true, zuletzt: '2026-11-15T10:00:00+01:00', erstellt: '2026-01-01T00:00:00Z' },
      { id: 'b', aktiv: true, zuletzt: '2026-03-01T10:00:00.123Z', erstellt: '2026-01-01T00:00:00Z' },
      { id: 'a', aktiv: true, zuletzt: '2026-03-01T10:00:00Z', erstellt: '2026-01-01T00:00:00Z' },
      { id: 'd', aktiv: true, zuletzt: '2026-11-15T09:30:00Z', erstellt: '2026-01-01T00:00:00Z' },
    ];
    expect(sortiereApiTokens(tokens).map((t) => t.id)).toEqual(['a', 'b', 'c', 'd']);
    expect(sortiereApiTokens([...tokens].reverse()).map((t) => t.id)).toEqual(['a', 'b', 'c', 'd']);
  });

  it('sortiert ungenutzte nach erstellt und widerrufene untereinander wie aktive', () => {
    const tokens: ApiToken[] = [
      { id: 'w2', aktiv: false, zuletzt: '2026-05-01T00:00:00Z', erstellt: '2026-01-01T00:00:00Z' },
      { id: 'u2', aktiv: true, zuletzt: null, erstellt: '2026-02-01T00:00:00Z' },
      { id: 'w1', aktiv: false, zuletzt: '2026-04-01T00:00:00Z', erstellt: '2026-01-01T00:00:00Z' },
      { id: 'u1', aktiv: true, zuletzt: null, erstellt: '2026-01-01T00:00:00Z' },
      { id: 'w0', aktiv: false, zuletzt: null, erstellt: '2026-03-01T00:00:00Z' },
    ];
    expect(sortiereApiTokens(tokens).map((t) => t.id)).toEqual(['u1', 'u2', 'w0', 'w1', 'w2']);
  });

  it('liefert Status und unbekannte Scopes ohne Abbruch als Text', () => {
    expect(tokenStatus({ aktiv: true })).toBe('aktiv');
    expect(tokenStatus({ aktiv: true, gueltigBis: '2026-01-01T00:00:00Z' }, Date.parse('2026-01-01T00:00:00Z')))
      .toBe('abgelaufen');
    expect(tokenStatus({ aktiv: false })).toBe('widerrufen');
    expect(scopeText('webseite-lesen')).toBe('webseite-lesen');
    expect(scopeText(undefined)).toBe('–');
  });

  it('zeigt API-Token-Daten als einschliessliches Datum in der Schweizer Zeitzone', () => {
    expect(ablaufdatumText({ scope: 'generator', gueltigBis: '2026-03-01T23:00:00Z' })).toBe('2026-03-01');
    expect(ablaufdatumText({ scope: 'webseite-lesen', gueltigBis: '2026-03-01T23:00:00Z' })).toBe('2026-03-02');
    expect(ablaufdatumText({ scope: 'generator', gueltigBis: null })).toBeNull();
  });

  it('validiert Datumsgrenzen und begrenzt das Datum auf fünf Jahre', () => {
    expect(ablaufdatumGueltig('2026-02-29', '2026-01-01')).toBe(false);
    expect(ablaufdatumGueltig('2026-01-01', '2026-01-01')).toBe(true);
    expect(ablaufdatumGueltig('2031-01-01', '2026-01-01')).toBe(true);
    expect(ablaufdatumGueltig('2031-01-02', '2026-01-01')).toBe(false);
    expect(spaetestesAblaufdatum('2024-02-29')).toBe('2029-02-28');
  });

  it('begrenzt Lese-Tokens auf ein Kalenderjahr und zeigt den letzten gültigen Tag', () => {
    expect(ablaufdatumGueltig('2029-02-28', '2028-02-29', 1)).toBe(true);
    expect(ablaufdatumGueltig('2029-03-01', '2028-02-29', 1)).toBe(false);
    expect(ablaufdatumText({ scope: 'lesen', gueltigBis: '2026-03-01T23:00:00Z' })).toBe('2026-03-01');
  });

  it('warnt nur bei aktiven, unbefristeten Tokens mit mindestens einem Jahr ohne Nutzung', () => {
    const jetzt = Date.parse('2026-01-01T00:00:00Z');
    expect(langeUngenutzt({ aktiv: true, erstellt: '2024-12-31T23:59:59Z' }, jetzt)).toBe(true);
    expect(langeUngenutzt({ aktiv: true, erstellt: '2025-01-01T00:00:01Z' }, jetzt)).toBe(false);
    expect(langeUngenutzt({ aktiv: true, erstellt: '2024-01-01T00:00:00Z', gueltigBis: '2027-01-01' }, jetzt))
      .toBe(false);
    expect(heuteInZurich()).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });

  it('verlangt für die Ausstellung Name und Bestätigung, beim Lese-Token zusätzlich ein Datum', () => {
    const heute = '2026-12-22';
    expect(ausstellungMoeglich('generator', 'Probe', '', true, heute)).toBe(true);
    expect(ausstellungMoeglich('generator', 'Probe', '2031-12-22', true, heute)).toBe(true);
    expect(ausstellungMoeglich('generator', 'Probe', '2031-12-23', true, heute)).toBe(false);
    expect(ausstellungMoeglich('generator', 'Probe', '', false, heute)).toBe(false);
    expect(ausstellungMoeglich('generator', ' ', '', true, heute)).toBe(false);
    expect(ausstellungMoeglich('lesen', 'Probe', '', true, heute)).toBe(false);
    expect(ausstellungMoeglich('lesen', 'Probe', '2027-12-22', true, heute)).toBe(true);
    expect(ausstellungMoeglich('lesen', 'Probe', '2027-12-23', true, heute)).toBe(false);
  });
});
