import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { axeBefunde } from './gemeinsam.mjs';
import { journalWarten } from '../hilfen/journal-warten.mjs';

Given('der Chat-Auswertungs-Export verlangt Step-up', function () {
  this.chat.exportStepUpNoetig = true;
});

When('ich den Chat-Auswertungs-Export vorbereite', async function () {
  await this.seite.getByRole('button', { name: 'Export vorbereiten' }).click();
});

Then('ist die Schwärzung im Export standardmässig aktiviert', async function () {
  const schwaerzen = this.seite.getByRole('checkbox', {
    name: 'Bekannte Personendaten im Export schwärzen',
  });
  await schwaerzen.waitFor();
  assert.equal(await schwaerzen.isChecked(), true);
});

Then('der Exportdialog weist auf die Grenzen der Schwärzung und die Prüfung vor Weitergabe hin', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog.getByText('Freie Namen und Zusammenhänge werden nicht zuverlässig erkannt. Prüfen Sie die Datei vor jeder Weitergabe.').waitFor();
});

Then('die Chat-Auswertung weist auf die Grenzen der Schwärzung und die Prüfung vor Weitergabe hin', async function () {
  await this.seite.getByText('Freie Namen und Zusammenhänge werden nicht zuverlässig erkannt. Prüfen Sie die Datei vor jeder Weitergabe.').waitFor();
});

When('ich den Chat-Auswertungs-Export bestätige', async function () {
  if (this.chat.exportStepUpNoetig) {
    await this.seite.getByRole('button', { name: 'ZIP herunterladen' }).click();
    return;
  }
  const download = this.seite.waitForEvent('download');
  await this.seite.getByRole('button', { name: 'ZIP herunterladen' }).click();
  this.chatDownload = await download;
});

Then('sehe ich die Chat-Auswertung mit 3 Bewertungen', async function () {
  await this.seite.getByRole('heading', { name: 'Chat-Auswertung', level: 1 }).waitFor();
  await this.seite.locator('[data-test=anzahl-bewertungen]').filter({ hasText: '3' }).waitFor();
  await this.seite.getByText('Niedrige Bewertungen', { exact: true }).waitFor();
  await this.seite.locator('[data-test=schlechte-antwort]').getByText('Synthetische Frage für die Auswertung').waitFor();
});

Then(
  'ist die Chat-Auswertung ohne horizontalen Überlauf und Sichtbefund bei 375 und 1280 Pixeln in hell und dunkel',
  async function () {
    for (const farbschema of ['light', 'dark']) {
      for (const breite of [375, 1280]) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
        assert.deepEqual(await axeBefunde(this.seite), [], `axe ${farbschema}, ${breite}px`);
        const breiteDokument = await this.seite.evaluate(() => ({
          inhalt: document.documentElement.scrollWidth,
          fenster: document.documentElement.clientWidth,
        }));
        assert.ok(breiteDokument.inhalt <= breiteDokument.fenster,
          `Horizontaler Überlauf bei ${farbschema}, ${breite}px: ${JSON.stringify(breiteDokument)}`);
      }
    }
    await this.seite.emulateMedia({ colorScheme: 'light' });
    await this.seite.setViewportSize({ width: 375, height: 812 });
  },
);

Then('der Exportdialog hat keinen Sichtbefund', async function () {
  await this.seite.locator('mat-dialog-container').evaluate(async (dialog) => {
    await Promise.all(dialog.getAnimations({ subtree: true }).map((animation) => animation.finished));
  });
  assert.deepEqual(await axeBefunde(this.seite), []);
});

Then('bleibt die Tastatur im Exportdialog und Escape gibt den Fokus zurück', async function () {
  const ausloeser = this.seite.getByRole('button', { name: 'Export vorbereiten', exact: true });
  const dialog = this.seite.getByRole('dialog', {
    name: 'Chat-Bewertungen exportieren',
    exact: true,
  });
  await dialog.waitFor();
  await this.seite.waitForFunction(
    (element) => element.contains(document.activeElement),
    await dialog.elementHandle(),
  );
  assert.deepEqual(await axeBefunde(this.seite), []);
  const ueberlauf = await this.seite.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
  );
  assert.equal(ueberlauf, false, 'horizontaler Überlauf bei 375 px');
  for (let i = 0; i < 8; i++) {
    await this.seite.keyboard.press('Tab');
    assert.equal(
      await dialog.evaluate((element) => element.contains(document.activeElement)),
      true,
    );
  }
  await this.seite.keyboard.press('Escape');
  await dialog.waitFor({ state: 'hidden' });
  await this.seite.waitForFunction(
    (element) => document.activeElement === element,
    await ausloeser.elementHandle(),
  );
});

Then('wird ein geschwärztes ZIP mit den gewählten Filtern heruntergeladen', async function () {
  assert.equal(this.chatDownload.suggestedFilename(), 'chat-bewertungen.zip');
  assert.deepEqual(this.chat.exporte.at(-1), {
    von: this.chat.auswertungsAnfragen.at(-1).von,
    bis: this.chat.auswertungsAnfragen.at(-1).bis,
    minSterne: 1,
    maxSterne: 5,
    schwaerzen: true,
    klartextBestaetigt: false,
  });
});

Then('wird eine frische Anmeldung für den Export verlangt', async function () {
  const status = this.seite.getByRole('status').filter({
    hasText: 'Für den Export ist eine frische Anmeldung erforderlich.',
  });
  try {
    await status.waitFor({ timeout: 5000 });
  } catch {
    throw new Error('Step-up-Hinweis fehlt.');
  }
  await this.seite.getByRole('button', { name: 'Erneut anmelden' }).waitFor();
});

When('ich mich für den Chat-Auswertungs-Export erneut anmelde', async function () {
  await this.seite.getByRole('button', { name: 'Erneut anmelden' }).click();
  await journalWarten(this.keycloak.ereignisse, () => this.keycloak.authAnfragen.length >= 2, 'erneute Anmeldung bei Keycloak', 1000);
  assert.ok(this.keycloak.authAnfragen.length >= 2, 'keine erneute Anmeldung bei Keycloak');
  await this.seite.getByRole('heading', { name: 'Chat-Auswertung', level: 1 }).waitFor();
});

Then('hat Keycloak eine frische Anmeldung verlangt und wurden keine Filter im Browser gespeichert', async function () {
  const anfrage = this.keycloak.authAnfragen.at(-1);
  assert.equal(anfrage.max_age, '0');
  assert.equal(anfrage.prompt, 'login');
  const gespeichert = await this.seite.evaluate(() =>
    [localStorage, sessionStorage].flatMap((speicher) =>
      Array.from({ length: speicher.length }, (_, i) => `${speicher.key(i)}=${speicher.getItem(speicher.key(i))}`),
    ),
  );
  assert.deepEqual(gespeichert.filter((wert) => !wert.startsWith('archiv.branding.')), []);
});
