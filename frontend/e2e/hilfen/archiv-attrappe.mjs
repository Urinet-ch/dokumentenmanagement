// Attrappe der Archiv-API für den Eingangskorb im Browser-Test (Aufgabe 3.6): Playwright beantwortet die Anfragen der
// PWA an /api/v1/eingangskorb, /dokumentarten, /kontakte und die Aktionen an /dokumente/{id}/… selbst. Das Archiv, das
// die PWA ausliefert, läuft ohne Datenbank und Keycloak; es lehnte das unsignierte Token der Keycloak-Attrappe mit 401
// ab, und die PWA beendete die Sitzung. Die Regeln selbst (Rechte, Sichtbarkeit, Pflichtfelder, Status) belegen die
// Java-Szenarien gegen das echte Backend (features/dokument/eingangskorb.feature, bestaetigen.feature).
// Alle Daten sind synthetisch.
import { basisUrl } from './keycloak-attrappe.mjs';
import { StartseitenElementId } from '../../src/app/gemeinsam/api/model/startseiten-element-id.ts';

// 1×1 Pixel, PNG
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=',
  'base64',
);

const ARTEN = [
  {
    code: 'LIEFERANTENRECHNUNG',
    name: 'Lieferantenrechnung',
    gruppen: ['finanz'],
    pflichtfelder: ['datum', 'betrag'],
    zusatzSchema: {},
    vertraulichkeit: 'NORMAL',
    gesetzlichePflicht: true,
    aktiv: true,
    kiFelder: [],
  },
  {
    code: 'QUITTUNG',
    name: 'Quittung',
    gruppen: ['finanz'],
    pflichtfelder: ['datum'],
    zusatzSchema: {},
    vertraulichkeit: 'NORMAL',
    gesetzlichePflicht: true,
    aktiv: true,
    kiFelder: [],
  },
];

export const STARTSEITE_ELEMENTE = Object.values(StartseitenElementId);

const json = (route, status, body) =>
  route.fulfill({
    status,
    contentType: 'application/json',
    body: body === undefined ? '' : JSON.stringify(body),
  });

/** Mandant aus dem (unsignierten) Token der Keycloak-Attrappe; ohne lesbares Token keiner. */
function mandantAusToken(kopf) {
  try {
    return (
      JSON.parse(
        Buffer.from(kopf.slice('Bearer '.length).split('.')[1], 'base64url').toString('utf8'),
      ).mandant ?? null
    );
  } catch {
    return null;
  }
}

/** Bei aktivem Service Worker den Browser-Kontext als Ziel übergeben. */
export async function archivAttrappe(welt, ziel = welt.seite) {
  const archiv = welt.archiv ?? {
    eintraege: [],
    eintraegeJeMandant: null,
    arten: ARTEN,
    klassifikationen: [],
    klassifikationenJeArt: {},
    kontakte: [],
    aktionen: [],
    ablehnung: null,
    abfragen: [],
    vorschauAufrufe: [],
    dateiAufrufe: [],
    // Funktionen des Mandanten (Spec 05, Req 8.8; Spec 04, Req 22.4): Testdaten schalten Wissen für jeden Mandanten
    // ausdrücklich ein; ein Szenario trägt Mandanten ohne Freischaltung in `wissenAus` ein oder setzt
    // `funktionenStatus` auf einen Fehlerstatus
    wissenAus: new Set(),
    funktionenStatus: 200,
    funktionenAbfragen: 0,
    steuerAktiv: false,
  };
  welt.archiv = archiv;
  welt.archivZiele ??= new WeakSet();
  if (welt.archivZiele.has(ziel)) return archiv;
  const origin = new URL(basisUrl).origin;
  const zustaendig = (url) =>
    url.origin === origin &&
    (url.pathname === '/api/v1/eingangskorb' ||
      url.pathname === '/api/v1/ich/startseite' ||
      url.pathname === '/api/v1/steuer/uebersicht/verfuegbar' ||
      url.pathname === '/api/v1/stapel' ||
      url.pathname === '/api/v1/dubletten' ||
      url.pathname === '/api/v1/steuer/uebersicht/verfuegbar' ||
      url.pathname === '/api/v1/mandant/funktionen' ||
      url.pathname === '/api/v1/wissensentwuerfe' ||
      url.pathname === '/api/v1/wissensseiten' ||
      url.pathname === '/api/v1/wissen/quellen' ||
      url.pathname === '/api/v1/dokumentarten' ||
      url.pathname === '/api/v1/klassifikationen' ||
      url.pathname === '/api/v1/kontakte' ||
      /^\/api\/v1\/dokumente\/[^/]+\/steuer-markierungen$/.test(url.pathname) ||
      /^\/api\/v1\/dokumentarten\/[^/]+\/klassifikationen$/.test(url.pathname) ||
      /^\/api\/v1\/dokumente\/[^/]+\/(vorschau|datei|bestaetigen|verwerfen|wiederholen|ki-vorschlag)$/.test(
        url.pathname,
      ) ||
      // Zusatzangaben ändern (PATCH) vor dem Bestätigen, wenn die Art Zusatzfelder hat
      /^\/api\/v1\/dokumente\/[^/]+$/.test(url.pathname));

  await ziel.route(zustaendig, async (route) => {
    const anfrage = route.request();
    const url = new URL(anfrage.url());
    if (!(await anfrage.headerValue('authorization'))?.startsWith('Bearer ')) {
      return json(route, 401, { fehlercode: 'NICHT_ANGEMELDET' });
    }
    if (url.pathname === '/api/v1/steuer/uebersicht/verfuegbar') {
      return json(route, 200, { aktiv: archiv.steuerAktiv });
    }
    if (url.pathname === '/api/v1/ich/startseite') {
      return route.fulfill({
        status: 200,
        contentType: 'application/json',
        headers: { 'cache-control': 'no-store', etag: '"0"' },
        body: JSON.stringify({
          angepasst: false,
          geaendertAm: null,
          elemente: [],
          katalog: STARTSEITE_ELEMENTE.map((id) => ({
            id,
            eingefuehrt: '2026-01-01',
          })),
        }),
      });
    }
    if (url.pathname === '/api/v1/mandant/funktionen') {
      archiv.funktionenAbfragen++;
      if (archiv.funktionenStatus !== 200) {
        return json(route, archiv.funktionenStatus, { fehlercode: 'INTERNER_FEHLER' });
      }
      const mandant = mandantAusToken(await anfrage.headerValue('authorization'));
      return json(route, 200, {
        finanzVerfuegbar: true,
        wissenVerfuegbar: !archiv.wissenAus.has(mandant),
        steuerVerfuegbar: archiv.steuerAktiv,
        betreiberMandant: mandant === 'urinet',
      });
    }
    if (url.pathname === '/api/v1/eingangskorb') {
      archiv.abfragen.push(url.search);
      const groesse = Number(url.searchParams.get('groesse') ?? 50);
      const seite = Number(url.searchParams.get('seite') ?? 0);
      const mandant = mandantAusToken(await anfrage.headerValue('authorization'));
      const alleEintraege = archiv.eintraegeJeMandant?.get(mandant) ?? archiv.eintraege;
      const eintraege = alleEintraege.slice(seite * groesse, (seite + 1) * groesse);
      return json(route, 200, {
        eintraege,
        gesamt: alleEintraege.length,
        seite,
        groesse,
        kiFreigegeben: true,
      });
    }
    if (url.pathname === '/api/v1/stapel') {
      return json(route, 200, []);
    }
    if (/^\/api\/v1\/dokumente\/[^/]+\/steuer-markierungen$/.test(url.pathname)) {
      return json(route, 200, []);
    }
    if (url.pathname === '/api/v1/dubletten') {
      return json(route, 200, []);
    }
    if (url.pathname === '/api/v1/steuer/uebersicht/verfuegbar') {
      return json(route, 200, { aktiv: false });
    }
    if (url.pathname === '/api/v1/wissensentwuerfe') {
      return json(route, 200, []);
    }
    if (url.pathname === '/api/v1/wissensseiten') {
      return json(route, 200, { treffer: [], degradiert: false });
    }
    if (url.pathname === '/api/v1/wissen/quellen') {
      return json(route, 200, []);
    }
    if (url.pathname === '/api/v1/dokumentarten') {
      return json(route, 200, archiv.arten);
    }
    if (url.pathname === '/api/v1/klassifikationen') {
      return json(route, 200, archiv.klassifikationen);
    }
    if (/^\/api\/v1\/dokumentarten\/[^/]+\/klassifikationen$/.test(url.pathname)) {
      const code = decodeURIComponent(url.pathname.split('/')[4]);
      return json(route, 200, archiv.klassifikationenJeArt[code] ?? []);
    }
    if (url.pathname === '/api/v1/kontakte') {
      if (anfrage.method() === 'POST') {
        const kontakt = { ...anfrage.postDataJSON(), id: `k-${archiv.kontakte.length + 1}` };
        archiv.kontakte.push(kontakt);
        return json(route, 201, kontakt);
      }
      const q = (url.searchParams.get('q') ?? '').toLowerCase();
      return json(
        route,
        200,
        archiv.kontakte.filter((k) => k.name.toLowerCase().includes(q)).slice(0, 20),
      );
    }
    const [, , , , id, aktion] = url.pathname.split('/');
    const mandant = mandantAusToken(await anfrage.headerValue('authorization'));
    const mandantenEintraege = archiv.eintraegeJeMandant?.get(mandant) ?? archiv.eintraege;
    const dokument = mandantenEintraege.find((d) => d.id === id);
    if (!dokument) {
      return json(route, 404, { fehlercode: 'NICHT_GEFUNDEN' });
    }
    if (aktion === undefined) {
      if (anfrage.method() !== 'PATCH') {
        return json(route, 405, { fehlercode: 'ANFRAGE_UNGUELTIG' });
      }
      // Wie das Archiv: Merge der gesendeten Felder, neue Version; der Body wird für die Szenarien festgehalten.
      const body = anfrage.postDataJSON();
      archiv.aktionen.push({
        aktion: 'aendern',
        id,
        titel: dokument.titel,
        dateiname: dokument.dateiname,
        ifMatch: await anfrage.headerValue('if-match'),
        body,
        abgelehnt: false,
      });
      Object.assign(dokument, body, { version: dokument.version + 1 });
      return json(route, 200, dokument);
    }
    if (aktion === 'vorschau') {
      archiv.vorschauAufrufe.push({ id, seite: Number(url.searchParams.get('seite') ?? 1) });
      return route.fulfill({ status: 200, contentType: 'image/png', body: PNG });
    }
    if (aktion === 'datei') {
      archiv.dateiAufrufe.push({
        id,
        variante: url.searchParams.get('variante'),
        ansicht: url.searchParams.get('ansicht'),
        nr: url.searchParams.get('nr'),
      });
      if (dokument.status === 'FEHLER' && url.searchParams.get('variante') === 'pdfa') {
        return json(route, 404, { fehlercode: 'NICHT_GEFUNDEN' });
      }
      if (
        url.searchParams.get('variante') === 'original' &&
        Number(url.searchParams.get('nr')) > 2
      ) {
        return json(route, 404, { fehlercode: 'NICHT_GEFUNDEN' });
      }
      return json(route, 200, {
        url: 'https://example.invalid/test.pdf',
        gueltigBis: '2099-01-01T00:00:00Z',
      });
    }
    archiv.aktionen.push({
      aktion,
      id,
      titel: dokument.titel,
      dateiname: dokument.dateiname,
      ifMatch: await anfrage.headerValue('if-match'),
      body: anfrage.postDataJSON(),
      abgelehnt: Boolean(archiv.ablehnung),
    });
    if (archiv.ablehnung) {
      const { status, body } = archiv.ablehnung;
      archiv.ablehnung = null;
      return route.fulfill({
        status,
        contentType: 'application/problem+json',
        body: JSON.stringify(body),
      });
    }
    if (archiv.eintraegeJeMandant?.has(mandant)) {
      archiv.eintraegeJeMandant.set(
        mandant,
        mandantenEintraege.filter((d) => d.id !== id),
      );
    } else {
      archiv.eintraege = archiv.eintraege.filter((d) => d.id !== id);
    }
    return json(route, aktion === 'verwerfen' ? 204 : 202);
  });
  welt.archivZiele.add(ziel);
  return archiv;
}

/** Dokument der API (Schema `Dokument`) aus einer Zeile des Szenarios. */
export function dokumentAus(zeile, index) {
  const status = zeile.status || 'EINGANGSKORB';
  const vorschlag = {};
  if (zeile.art) vorschlag.art = zeile.art;
  if (zeile.datum) vorschlag.datum = zeile.datum;
  if (zeile.betrag) vorschlag.betrag = Number(zeile.betrag);
  if (zeile.betrag) vorschlag.waehrung = 'CHF';
  if (zeile.partner) vorschlag.partnerName = zeile.partner;
  if (zeile.belegnummer) vorschlag.belegnummer = zeile.belegnummer;
  if (zeile.qrReferenz) vorschlag.qrReferenz = zeile.qrReferenz;
  if (zeile.herkunft) vorschlag.herkunft = { vorschlag: zeile.herkunft };
  return {
    id: `d-${index + 1}`,
    titel: zeile.titel || null,
    dateiname: zeile.dateiname || null,
    eingang: zeile.eingang ? `${zeile.eingang}T08:00:00Z` : '2026-11-08T08:00:00Z',
    quelle: 'UPLOAD',
    tags: [],
    vertraulichkeit: 'PERSONAL',
    status,
    fristAbgelaufen: false,
    version: 1,
    warnungen: zeile.warnung ? [{ code: zeile.warnung, vorhandenId: 'vorhanden-1' }] : [],
    fehler: zeile.fehler || null,
    pdfaFehlt: false,
    seiten: zeile.seiten ? Number(zeile.seiten) : 1,
    vorschlag: status === 'EINGANGSKORB' && Object.keys(vorschlag).length > 0 ? vorschlag : null,
    unsicher: zeile.unsicher ? zeile.unsicher.split(', ') : [],
    lokalesModell: zeile.lokalesModell || null,
    lokalBereitgestelltAm: zeile.lokalBereitgestelltAm || null,
    lokalerKlassifizierungszustand: zeile.lokalerKlassifizierungszustand || null,
  };
}
