import { Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';

Then('erhalten Startseite und PWA-Dateien passende Cache-Header', async function () {
  const startseite = await this.seite.request.get(basisUrl + '/');
  assert.equal(startseite.status(), 200);
  const html = await startseite.text();
  assert.match(html, /<app-root/);

  for (const pfad of [
    '/',
    '/index.html',
    '/dokumente',
    '/einstellungen',
    '/robots.txt',
    '/fehlt-ABCDEFGH.js',
  ]) {
    const antwort = await this.seite.request.get(basisUrl + pfad);
    assert.equal(antwort.status(), 200, pfad);
    assert.match(antwort.headers()['content-type'] ?? '', /^text\/html\b/i, pfad);
    assert.equal(await antwort.text(), html, pfad);
    assert.equal(antwort.headers()['cache-control'], 'no-cache', pfad);
    const kopf = await this.seite.request.head(basisUrl + pfad);
    assert.equal(kopf.status(), 200, pfad);
    assert.equal(kopf.headers()['cache-control'], 'no-cache', pfad);
    const stand = antwort.headers()['last-modified'];
    assert.ok(stand, pfad);
    const bedingt = await this.seite.request.get(basisUrl + pfad, {
      headers: { 'If-Modified-Since': stand },
    });
    assert.equal(bedingt.status(), 304, pfad);
    assert.equal(bedingt.headers()['cache-control'], 'no-cache', pfad);
  }

  for (const pfad of ['/ngsw.json', '/ngsw-worker.js', '/manifest.webmanifest']) {
    const antwort = await this.seite.request.get(basisUrl + pfad);
    assert.equal(antwort.status(), 200, pfad);
    assert.equal(antwort.headers()['cache-control'], 'no-cache', pfad);
  }
  const manifest = await this.seite.request.get(basisUrl + '/manifest.webmanifest');
  assert.match(manifest.headers()['content-type'] ?? '', /^application\/manifest\+json\b/i);

  const bundle = html.match(/(?:src|href)="([^"]*main-[A-Z0-9]+\.js)"/);
  assert.ok(bundle, 'Main-Bundle im Prod-Build');
  const antwort = await this.seite.request.get(new URL(bundle[1], basisUrl).toString());
  assert.equal(antwort.status(), 200);
  assert.match(antwort.headers()['content-type'] ?? '', /javascript/i);
  assert.equal(antwort.headers()['cache-control'], 'public, immutable, max-age=86400');
});
