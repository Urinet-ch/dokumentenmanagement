import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { createHash, createHmac, randomBytes } from 'node:crypto';
import { backend } from '../hilfen/echtes-backend.mjs';

const PASSWORT = 'Test-Passwort-1';
const OTP_SECRET = 'urinet-archiv-test-otp-nur-lokal';
const basisUrl = process.env.ARCHIV_URL ?? 'http://localhost:8080';

function totp(schritt) {
  const zaehler = Buffer.alloc(8);
  zaehler.writeBigUInt64BE(BigInt(schritt));
  const hash = createHmac('sha1', OTP_SECRET).update(zaehler).digest();
  const versatz = hash[hash.length - 1] & 15;
  return String((hash.readUInt32BE(versatz) & 0x7fffffff) % 1_000_000).padStart(6, '0');
}

async function pruefeAntwort(antwort, status, aktion) {
  assert.equal(antwort.status, status, `${aktion}: HTTP ${antwort.status}`);
}

// Admin-Tokens sind kurzlebig; vor Admin-Aufrufen nach längeren Passkey-Schritten neu anmelden.
async function adminHeader(url, aktion) {
  const antwort = await fetch(`${url.origin}/realms/master/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      client_id: 'admin-cli',
      grant_type: 'password',
      username: 'admin',
      password: 'admin',
    }),
  });
  await pruefeAntwort(antwort, 200, aktion);
  const admin = (await antwort.json()).access_token;
  return { authorization: `Bearer ${admin}`, 'content-type': 'application/json' };
}

async function testbenutzer(welt) {
  const url = new URL(backend().keycloak);
  assert.ok(['localhost', '127.0.0.1'].includes(url.hostname), 'Keycloak muss lokal laufen');
  url.hostname = 'localhost';
  const realm = url.toString().replace(/\/$/, '');
  const name = `passkey-${randomBytes(8).toString('hex')}`;
  const header = await adminHeader(url, 'Test-Admin anmelden');
  const adminUrl = `${url.origin}/admin/realms/urinet-archiv`;
  const anlegen = await fetch(`${adminUrl}/partialImport`, {
    method: 'POST',
    headers: header,
    body: JSON.stringify({
      ifResourceExists: 'FAIL',
      users: [
        {
          username: name,
          enabled: true,
          email: `${name}@example.invalid`,
          emailVerified: true,
          firstName: 'Test',
          lastName: 'Benutzer',
          attributes: { mandant: ['urinet'] },
          realmRoles: ['default-roles-urinet-archiv'],
          requiredActions: [],
          credentials: [
            { type: 'password', value: PASSWORT, temporary: false },
            {
              type: 'otp',
              userLabel: 'Test',
              secretData: JSON.stringify({ value: OTP_SECRET }),
              credentialData: JSON.stringify({
                subType: 'totp',
                digits: 6,
                counter: 0,
                period: 30,
                algorithm: 'HmacSHA1',
              }),
            },
          ],
        },
      ],
    }),
  });
  await pruefeAntwort(anlegen, 200, 'Testbenutzer anlegen');
  const abfrage = await fetch(`${adminUrl}/users?exact=true&username=${encodeURIComponent(name)}`, {
    headers: header,
  });
  await pruefeAntwort(abfrage, 200, 'Testbenutzer suchen');
  const benutzer = await abfrage.json();
  assert.equal(benutzer.length, 1);
  welt.passkey = {
    realm,
    adminUrl,
    name,
    id: benutzer[0].id,
    letzterOtpSchritt: -1,
    callbackCode: null,
    callbackFehler: null,
    callbackFelder: [],
  };
  welt.passkey.callback = new URL('/anmeldung', basisUrl).toString();
  const cdp = await welt.kontext.newCDPSession(welt.seite);
  await cdp.send('WebAuthn.enable');
  const { authenticatorId } = await cdp.send('WebAuthn.addVirtualAuthenticator', {
    options: {
      protocol: 'ctap2',
      transport: 'internal',
      hasResidentKey: true,
      hasUserVerification: true,
      isUserVerified: true,
    },
  });
  Object.assign(welt.passkey, { cdp, authenticatorId });
}

function anmeldeUrl(welt, seite, optionen = {}) {
  const passkey = welt.passkey;
  if (passkey.callbackListenerPage) {
    passkey.callbackListenerPage.off('request', passkey.callbackListener);
  }
  const verifier = randomBytes(32).toString('base64url');
  passkey.callbackCode = null;
  passkey.callbackFehler = null;
  passkey.callbackAktionStatus = null;
  passkey.callbackFelder = [];
  passkey.callbackAntwort = new Promise((aufloesen) => {
    passkey.callbackAufloesen = aufloesen;
  });
  passkey.callbackListener = (anfrage) => {
    const rueckruf = new URL(anfrage.url());
    if (rueckruf.origin !== new URL(passkey.callback).origin || rueckruf.pathname !== '/anmeldung') return;
    const abfrage = rueckruf.searchParams;
    const formular = new URLSearchParams(anfrage.postData() ?? '');
    const code = abfrage.get('code') ?? formular.get('code');
    const fehler = abfrage.get('error') ?? formular.get('error');
    const aktionStatus = abfrage.get('kc_action_status') ?? formular.get('kc_action_status');
    if (code || fehler || aktionStatus) {
      passkey.callbackCode = code;
      passkey.callbackFehler = fehler;
      passkey.callbackAktionStatus = aktionStatus;
      passkey.callbackFelder = [...new Set([...abfrage.keys(), ...formular.keys()])];
      passkey.callbackAufloesen();
    }
  };
  passkey.callbackListenerPage = seite;
  seite.on('request', passkey.callbackListener);
  const parameter = new URLSearchParams({
    client_id: 'archiv-pwa',
    response_type: 'code',
    scope: 'openid',
    redirect_uri: passkey.callback,
    state: randomBytes(16).toString('hex'),
    code_challenge_method: 'S256',
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    ...optionen,
  });
  passkey.verifier = verifier;
  return `${passkey.realm}/protocol/openid-connect/auth?${parameter}`;
}

const amCallback = (passkey) => (url) =>
  url.origin === new URL(passkey.callback).origin && url.pathname === '/anmeldung';

async function callbackWarten(welt, seite = welt.seite) {
  await Promise.all([
    welt.passkey.callbackAntwort,
    seite.waitForURL(amCallback(welt.passkey), { waitUntil: 'commit' }),
  ]);
}

async function otpEingeben(welt, seite, callback = true) {
  let schritt = Math.floor(Date.now() / 30_000);
  if (schritt <= welt.passkey.letzterOtpSchritt) {
    await new Promise((weiter) =>
      setTimeout(weiter, (welt.passkey.letzterOtpSchritt + 1) * 30_000 - Date.now() + 200),
    );
    schritt = Math.floor(Date.now() / 30_000);
  }
  await seite.locator('#otp').fill(totp(schritt));
  welt.passkey.letzterOtpSchritt = schritt;
  await seite.locator('#kc-login').click();
  if (callback) await callbackWarten(welt, seite);
}

async function passwortAnmelden(welt, seite, negativprobe = false) {
  await seite.goto(anmeldeUrl(welt, seite));
  await seite.locator('#username').fill(welt.passkey.name);
  await seite.locator('#password').fill(PASSWORT);
  await seite.locator('#kc-login').click();
  await seite.locator('#otp').waitFor();
  if (negativprobe) {
    await Promise.all([
      seite.waitForEvent('framenavigated', { predicate: (frame) => frame === seite.mainFrame() }),
      seite.locator('#kc-login').click(),
    ]);
    await seite.waitForLoadState('networkidle');
    assert.equal(amCallback(welt.passkey)(new URL(seite.url())), false);
    await seite.locator('#otp').waitFor();
  }
  await otpEingeben(welt, seite);
}

async function einrichten(welt) {
  const { realm, cdp, authenticatorId } = welt.passkey;
  await welt.seite.goto(`${realm}/account/account-security/signing-in`);
  welt.passkey.label = `Virtueller Passkey ${randomBytes(8).toString('hex')}`;
  await welt.seite.getByTestId('webauthn-passwordless/create').click();
  await welt.seite.locator('#password:visible, #registerWebAuthn:visible').first().waitFor();
  if (await welt.seite.locator('#password').isVisible()) {
    if (await welt.seite.locator('#username').isVisible()) {
      await welt.seite.locator('#username').fill(welt.passkey.name);
    }
    await welt.seite.locator('#password').fill(PASSWORT);
    await welt.seite.locator('#kc-login').click();
    await welt.seite.locator('#otp').waitFor();
    await otpEingeben(welt, welt.seite, false);
  }
  const dialogBehandlung = welt.seite
    .waitForEvent('dialog')
    .then((dialog) => dialog.accept(welt.passkey.label));
  await Promise.all([welt.seite.locator('#registerWebAuthn').click(), dialogBehandlung]);
  await welt.seite.getByText(welt.passkey.label, { exact: true }).waitFor({ timeout: 60_000 });
  const { credentials } = await cdp.send('WebAuthn.getCredentials', { authenticatorId });
  assert.equal(credentials.length, 1);
  assert.equal(credentials[0].isResidentCredential, true);
}

async function accessToken(welt) {
  const callback = new URL(welt.seite.url());
  const parameter = new URLSearchParams(callback.hash.slice(1));
  const code = welt.passkey.callbackCode ?? callback.searchParams.get('code') ?? parameter.get('code');
  const callbackFelder = [
    ...new Set([
      ...welt.passkey.callbackFelder,
      ...callback.searchParams.keys(),
      ...parameter.keys(),
    ]),
  ].join(', ') || 'keine';
  assert.ok(
    code,
    `Keycloak lieferte keinen Autorisierungscode (OIDC-Fehler: ${welt.passkey.callbackFehler ?? 'keiner'}; Callback-Felder: ${callbackFelder})`,
  );
  const tokenAnfrageBeginn = performance.now();
  const antwort = await fetch(`${welt.passkey.realm}/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: 'archiv-pwa',
      code,
      redirect_uri: welt.passkey.callback,
      code_verifier: welt.passkey.verifier,
    }),
  });
  await pruefeAntwort(antwort, 200, 'Access-Token beziehen');
  const token = (await antwort.json()).access_token;
  welt.passkey.tokenAnfrageBeginn = tokenAnfrageBeginn;
  return JSON.parse(Buffer.from(token.split('.')[1], 'base64url'));
}

async function naechsteAnmeldesekunde() {
  // Zwei Zeitpunkte im selben Sekundenraster trennen, ohne Browser- und Keycloak-Uhr zu vergleichen.
  await new Promise((weiter) => setTimeout(weiter, 1100));
}

async function passkeyAnmelden(welt) {
  await welt.kontext.clearCookies();
  await welt.seite.goto(anmeldeUrl(welt, welt.seite));
  await callbackWarten(welt);
  welt.passkey.claims = await accessToken(welt);
}

async function entfernen(welt) {
  await welt.seite.goto(`${welt.passkey.realm}/account/account-security/signing-in`);
  await welt.seite
    .locator('li')
    .filter({ hasText: welt.passkey.label })
    .locator('[data-testrole=remove]')
    .click();
  const passkey = welt.seite.locator('#authenticateWebAuthnButton:visible');
  const bestaetigen = welt.seite.getByRole('button', { name: 'Löschung bestätigen' });
  await passkey.or(bestaetigen).first().waitFor();
  if (await passkey.isVisible()) await passkey.click();
  await bestaetigen.click();
  await welt.seite.getByText(welt.passkey.label, { exact: true }).waitFor({ state: 'hidden' });
}

After({ tags: '@infra-passkey-testaufraeumen' }, async function () {
  try {
    if (this.passkey?.id) {
      const header = await adminHeader(
        new URL(this.passkey.adminUrl),
        'Test-Admin für Bereinigung anmelden',
      );
      const antwort = await fetch(`${this.passkey.adminUrl}/users/${this.passkey.id}`, {
        method: 'DELETE',
        headers: header,
      });
      await pruefeAntwort(antwort, 204, 'Testbenutzer entfernen');
    }
  } finally {
    if (this.passkey?.callbackListenerPage) {
      this.passkey.callbackListenerPage.off('request', this.passkey.callbackListener);
    }
  }
});

Given('ein Testbenutzer ohne Passkey existiert', { timeout: 90_000 }, async function () {
  await testbenutzer(this);
});

Given(
  'ein Testbenutzer ist mit Passwort und TOTP angemeldet',
  { timeout: 90_000 },
  async function () {
    await testbenutzer(this);
    await passwortAnmelden(this, this.seite);
  },
);

When('er ein Passwort aus der Passwortliste zur Änderung eingibt', { timeout: 90_000 }, async function () {
  await this.seite.goto(anmeldeUrl(this, this.seite, { kc_action: 'UPDATE_PASSWORD' }));
  await this.seite.locator('#password-new').fill('123456789012');
  await this.seite.locator('#password-confirm').fill('123456789012');
  await this.seite.locator('#kc-submit').click();
});

Then('weist Keycloak das Passwort ab und nimmt ein anderes Passwort an', { timeout: 90_000 }, async function () {
  const meldung = (await this.seite.locator('body').innerText()).replace(/\s+/g, ' ');
  assert.match(meldung, /nicht erlaubt|blacklisted/i);
  await this.seite.locator('#password-new').fill('Synthetisch-Neu-2847!');
  await this.seite.locator('#password-confirm').fill('Synthetisch-Neu-2847!');
  await this.seite.locator('#kc-submit').click();
  await callbackWarten(this);
  assert.equal(this.passkey.callbackAktionStatus, 'success');
});

Given('ein Testbenutzer hat einen Passkey eingerichtet', { timeout: 90_000 }, async function () {
  await testbenutzer(this);
  await passwortAnmelden(this, this.seite);
  await einrichten(this);
});

When('er in der Kontoverwaltung einen Passkey einrichtet', { timeout: 90_000 }, async function () {
  await einrichten(this);
});

When('er sich mit dem Passkey anmeldet', { timeout: 90_000 }, async function () {
  await passkeyAnmelden(this);
});

Given('er ist mit dem Passkey angemeldet', { timeout: 90_000 }, async function () {
  await passkeyAnmelden(this);
});

When(
  'er sich für den Step-up mit dem Passkey erneut anmeldet',
  { timeout: 90_000 },
  async function () {
    this.passkey.vorher = this.passkey.claims.auth_time;
    await naechsteAnmeldesekunde();
    await this.seite.goto(anmeldeUrl(this, this.seite, { prompt: 'login', max_age: '0' }));
    await this.seite.locator('#authenticateWebAuthnButton').click();
    await callbackWarten(this);
    this.passkey.claims = await accessToken(this);
  },
);

When(
  'er die Passkey-Stufe für die Token-Ausstellung anfordert',
  { timeout: 90_000 },
  async function () {
    // Wie die PWA: bestehende Sitzung (Passwort und TOTP), nur acr_values; Keycloak verlangt allein den Passkey.
    await naechsteAnmeldesekunde();
    await this.seite.goto(anmeldeUrl(this, this.seite, { acr_values: '2' }));
    await this.seite.locator('#authenticateWebAuthnButton').click();
    await callbackWarten(this);
    this.passkey.claims = await accessToken(this);
  },
);

When(
  'er die Passkey-Stufe mit Passwort und TOTP anfordert',
  { timeout: 90_000 },
  async function () {
    await this.kontext.clearCookies();
    await this.seite.goto(anmeldeUrl(this, this.seite, { acr_values: '2' }));
    await this.seite.locator('#username').fill(this.passkey.name);
    await this.seite.locator('#password').fill(PASSWORT);
    await this.seite.locator('#kc-login').click();
    await this.seite.locator('#otp').waitFor();
    await otpEingeben(this, this.seite, false);
  },
);

Then('ist die Passkey-Anmeldung noch nicht abgeschlossen', { timeout: 90_000 }, async function () {
  await this.seite
    .getByText('Anmeldung nicht möglich, Einrichtung der Zugangsdaten erforderlich.')
    .waitFor();
  assert.equal(amCallback(this.passkey)(new URL(this.seite.url())), false);
});

Then('meldet das Access-Token der gewöhnlichen Anmeldung nicht die Passkey-Stufe', async function () {
  const claims = await accessToken(this);
  assert.equal(claims.acr, '1');
  // Bestehende Sitzung ohne angeforderte Stufe: Anmeldung ohne Formular wie bisher.
  await this.seite.goto(anmeldeUrl(this, this.seite));
  await callbackWarten(this);
  assert.notEqual((await accessToken(this)).acr, '2');
});

Then('enthält das Access-Token die Passkey-Stufe und eine frische Anmeldezeit', function () {
  assert.equal(this.passkey.claims.acr, '2');
  assert.ok(Number.isInteger(this.passkey.claims.auth_time));
  assert.ok(Number.isInteger(this.passkey.claims.iat));
  const alter = this.passkey.claims.iat - this.passkey.claims.auth_time
    + (performance.now() - this.passkey.tokenAnfrageBeginn) / 1000;
  assert.ok(alter >= 0 && alter < 30);
});

Then('erhält er ein Access-Token mit auth_time', function () {
  assert.equal(typeof this.passkey.claims.auth_time, 'number');
  assert.ok(this.passkey.claims.acr || this.passkey.claims.amr);
});

Then('enthält das neue Access-Token eine neuere auth_time', function () {
  assert.ok(this.passkey.claims.auth_time > this.passkey.vorher);
  assert.ok(this.passkey.claims.acr || this.passkey.claims.amr);
});

Then('enthält das Access-Token keine WebAuthn- oder biometrischen Daten', function () {
  const erlaubteClaims = new Set([
    'exp',
    'iat',
    'nbf',
    'auth_time',
    'jti',
    'iss',
    'aud',
    'sub',
    'typ',
    'azp',
    'sid',
    'session_state',
    'acr',
    'amr',
    'nonce',
    'allowed-origins',
    'realm_access',
    'resource_access',
    'scope',
    'email_verified',
    'name',
    'preferred_username',
    'given_name',
    'family_name',
    'email',
    'mandant',
  ]);
  assert.deepEqual(
    Object.keys(this.passkey.claims).filter((claim) => !erlaubteClaims.has(claim)),
    [],
  );
  const rollen = (wert) =>
    wert &&
    Object.keys(wert).length === 1 &&
    Array.isArray(wert.roles) &&
    wert.roles.every((rolle) => typeof rolle === 'string');
  if (this.passkey.claims.realm_access) {
    assert.ok(rollen(this.passkey.claims.realm_access));
  }
  if (this.passkey.claims.resource_access) {
    assert.ok(Object.values(this.passkey.claims.resource_access).every(rollen));
  }
});

Then(
  'liefert das Archiv die konfigurierte Keycloak-Origin unter dem WebAuthn-Pfad',
  async function () {
    const antwort = await fetch(new URL('/.well-known/webauthn', backend().api), {
      redirect: 'manual',
    });
    await pruefeAntwort(antwort, 200, 'Related Origins');
    assert.match(antwort.headers.get('content-type'), /^application\/json\b/);
    assert.deepEqual(await antwort.json(), { origins: [new URL(backend().keycloak).origin] });
  },
);

Then('kann er diesen Passkey in der Kontoverwaltung entfernen', async function () {
  await entfernen(this);
});

When('ein Keycloak-Admin diesen Passkey zurücksetzt', async function () {
  const { adminUrl, id } = this.passkey;
  const header = await adminHeader(new URL(adminUrl), 'Test-Admin für Passkey-Reset anmelden');
  const url = `${adminUrl}/users/${id}/credentials`;
  const antwort = await fetch(url, { headers: header });
  await pruefeAntwort(antwort, 200, 'Zugangsdaten lesen');
  const credentials = await antwort.json();
  const passkeys = credentials.filter((credential) => credential.type === 'webauthn-passwordless');
  assert.equal(passkeys.length, 1);
  const geloescht = await fetch(`${url}/${encodeURIComponent(passkeys[0].id)}`, {
    method: 'DELETE',
    headers: header,
  });
  await pruefeAntwort(geloescht, 204, 'Passkey zurücksetzen');
  const erneut = await fetch(url, { headers: header });
  await pruefeAntwort(erneut, 200, 'Zugangsdaten erneut lesen');
  const verbleibend = await erneut.json();
  assert.equal(
    verbleibend.some((credential) => credential.type === 'webauthn-passwordless'),
    false,
  );
  assert.ok(verbleibend.some((credential) => credential.type === 'otp'));
});

Then(
  'verlangt die Passwortanmeldung dieses Benutzers weiterhin TOTP',
  { timeout: 90_000 },
  async function () {
    const kontext = await this.browser.newContext({ locale: 'de-CH' });
    try {
      const seite = await kontext.newPage();
      await passwortAnmelden(this, seite, true);
    } finally {
      await kontext.close();
    }
  },
);

// Spec 06, Req 11.5: Kontoverwaltung gegen das Keycloak des Test-Realms (gleiche Einschränkungen wie der Export,
// RealmExportTest). Das Token holt ein Code-Flow des Clients account-console über die bestehende Sitzung; die Seite der
// Kontoverwaltung wird dabei abgefangen, damit sie den Code nicht selbst einlöst.
When('er ein Token der Kontoverwaltung erhält', { timeout: 60_000 }, async function () {
  const { realm } = this.passkey;
  const verifier = randomBytes(32).toString('base64url');
  const rueckruf = `${realm}/account/`;
  const mitCode = (url) => url.toString().startsWith(rueckruf) && url.searchParams.has('code');
  await this.kontext.route(mitCode, (route) => route.fulfill({ status: 200, contentType: 'text/plain', body: 'ok' }));
  try {
    await this.seite.goto(`${realm}/protocol/openid-connect/auth?${new URLSearchParams({
      client_id: 'account-console',
      response_type: 'code',
      scope: 'openid',
      redirect_uri: rueckruf,
      state: randomBytes(16).toString('hex'),
      code_challenge_method: 'S256',
      code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    })}`);
    await this.seite.waitForURL(mitCode);
  } finally {
    await this.kontext.unroute(mitCode);
  }
  const antwort = await fetch(`${realm}/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: 'account-console',
      code: new URL(this.seite.url()).searchParams.get('code'),
      redirect_uri: rueckruf,
      code_verifier: verifier,
    }),
  });
  await pruefeAntwort(antwort, 200, 'Token der Kontoverwaltung beziehen');
  this.passkey.kontoToken = (await antwort.json()).access_token;
});

function konto(welt, pfad = '', optionen = {}) {
  return fetch(`${welt.passkey.realm}/account/${pfad}`, {
    ...optionen,
    headers: {
      authorization: `Bearer ${welt.passkey.kontoToken}`,
      accept: 'application/json',
      'content-type': 'application/json',
    },
  });
}

Then(
  'lehnt die Kontoverwaltung Änderungen an Benutzername, Vor- und Nachname, E-Mail und Mandant ab',
  async function () {
    const profil = await konto(this, '?userProfileMetadata=true');
    await pruefeAntwort(profil, 200, 'Persönliche Angaben lesen');
    const angaben = await profil.json();
    const nurLesen = Object.fromEntries(
      angaben.userProfileMetadata.attributes.map((attribut) => [attribut.name, attribut.readOnly]),
    );
    for (const name of ['username', 'email', 'firstName', 'lastName']) assert.equal(nurLesen[name], true, name);
    assert.equal('mandant' in nurLesen, false, 'Mandant sichtbar');
    const vorher = { username: angaben.username, email: angaben.email, firstName: angaben.firstName, lastName: angaben.lastName };
    this.passkey.angabenVorher = vorher;
    for (const aenderung of [
      { username: 'konto-neu' },
      { email: 'neu@example.invalid' },
      { firstName: 'Neu' },
      { lastName: 'Neu' },
      { attributes: { mandant: ['fremd'] } },
    ]) {
      const antwort = await konto(this, '', { method: 'POST', body: JSON.stringify({ ...vorher, ...aenderung }) });
      assert.equal(antwort.status, 400, JSON.stringify(aenderung));
      assert.match(await antwort.text(), /error-user-attribute-read-only/);
    }
  },
);

Then('bleiben seine Angaben in Keycloak unverändert', async function () {
  const header = await adminHeader(new URL(this.passkey.adminUrl), 'Angaben prüfen');
  const antwort = await fetch(`${this.passkey.adminUrl}/users/${this.passkey.id}`, { headers: header });
  await pruefeAntwort(antwort, 200, 'Benutzer lesen');
  const benutzer = await antwort.json();
  const { username, email, firstName, lastName } = benutzer;
  assert.deepEqual({ username, email, firstName, lastName }, this.passkey.angabenVorher);
  assert.deepEqual(benutzer.attributes.mandant, ['urinet']);
});

Then('bietet die Kontoverwaltung keine Verknüpfung mit Google an', async function () {
  const alt = await konto(
    this,
    `linked-accounts/google?providerId=google&redirectUri=${encodeURIComponent(`${this.passkey.realm}/account/`)}`,
  );
  assert.notEqual(alt.status, 200, 'alter Weg zum Verknüpfen');
  const header = await adminHeader(new URL(this.passkey.adminUrl), 'Pflichtaktionen lesen');
  const aktionen = await fetch(`${this.passkey.adminUrl}/authentication/required-actions`, { headers: header });
  await pruefeAntwort(aktionen, 200, 'Pflichtaktionen lesen');
  assert.equal(
    (await aktionen.json()).some((aktion) => aktion.alias === 'idp_link' && aktion.enabled),
    false,
    'idp_link aktiv',
  );
});

When('er seinen Einmalcode in der Kontoverwaltung entfernt', async function () {
  const header = await adminHeader(new URL(this.passkey.adminUrl), 'Zugangsdaten lesen');
  const antwort = await fetch(`${this.passkey.adminUrl}/users/${this.passkey.id}/credentials`, { headers: header });
  await pruefeAntwort(antwort, 200, 'Zugangsdaten lesen');
  const otp = (await antwort.json()).find((credential) => credential.type === 'otp');
  assert.ok(otp, 'kein Einmalcode eingerichtet');
  await pruefeAntwort(await konto(this, `credentials/${otp.id}`, { method: 'DELETE' }), 204, 'Einmalcode entfernen');
});

Then(
  'verlangt die nächste Anmeldung mit Passwort die Einrichtung des Einmalcodes',
  { timeout: 60_000 },
  async function () {
    const kontext = await this.browser.newContext({ locale: 'de-CH' });
    try {
      const seite = await kontext.newPage();
      await seite.goto(anmeldeUrl(this, seite));
      await seite.locator('#username').fill(this.passkey.name);
      await seite.locator('#password').fill(PASSWORT);
      await seite.locator('#kc-login').click();
      await seite.waitForURL((url) => url.pathname.endsWith('/login-actions/required-action'));
      assert.equal(new URL(seite.url()).searchParams.get('execution'), 'CONFIGURE_TOTP');
      await seite.locator('#totp').waitFor();
      assert.equal(amCallback(this.passkey)(new URL(seite.url())), false);
    } finally {
      await kontext.close();
    }
  },
);

Given('ein Admin hat sein Konto mit Google verknüpft', async function () {
  const header = await adminHeader(new URL(this.passkey.adminUrl), 'Google verknüpfen');
  const antwort = await fetch(`${this.passkey.adminUrl}/users/${this.passkey.id}/federated-identity/google`, {
    method: 'POST',
    headers: header,
    body: JSON.stringify({ identityProvider: 'google', userId: `google-${this.passkey.name}`, userName: this.passkey.name }),
  });
  await pruefeAntwort(antwort, 204, 'Google verknüpfen');
});

async function googleVerknuepfungen(welt) {
  const header = await adminHeader(new URL(welt.passkey.adminUrl), 'Verknüpfungen lesen');
  const antwort = await fetch(`${welt.passkey.adminUrl}/users/${welt.passkey.id}/federated-identity`, { headers: header });
  await pruefeAntwort(antwort, 200, 'Verknüpfungen lesen');
  return (await antwort.json()).filter((v) => v.identityProvider === 'google');
}

Then('kann er die Google-Verknüpfung in der Kontoverwaltung selbst lösen', async function () {
  assert.equal((await googleVerknuepfungen(this)).length, 1);
  await pruefeAntwort(await konto(this, 'linked-accounts/google', { method: 'DELETE' }), 204, 'Verknüpfung lösen');
  assert.equal((await googleVerknuepfungen(this)).length, 0);
});

Then('steht das Lösen im Ereignisprotokoll von Keycloak', async function () {
  const header = await adminHeader(new URL(this.passkey.adminUrl), 'Ereignisse lesen');
  const parameter = new URLSearchParams({ user: this.passkey.id, type: 'REMOVE_FEDERATED_IDENTITY' });
  const antwort = await fetch(`${this.passkey.adminUrl}/events?${parameter}`, { headers: header });
  await pruefeAntwort(antwort, 200, 'Ereignisse lesen');
  assert.equal((await antwort.json()).length, 1);
});

Then(
  /^zeigt die Kontoverwaltung unter «(.+)» die Bereiche «(.+)»$/,
  { timeout: 60_000 },
  async function (pfad, bereiche) {
    await this.seite.goto(`${this.passkey.realm}/account/${pfad}`);
    await this.seite.waitForURL((url) => url.pathname.endsWith(`/account/${pfad}`), { timeout: 30_000 });
    for (const name of bereiche.split(', ')) {
      await this.seite.getByRole('heading', { name, exact: true }).first().waitFor({ timeout: 30_000 });
    }
  },
);
