import { Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';

When('die Uhr der Anmeldung ist steuerbar', async function () {
  await this.seite.clock.install();
});

When('ich auf den Ablauf der Sitzung warte', async function () {
  await this.seite.clock.fastForward(270_000);
  await this.seite.clock.resume();
  await this.seite
    .getByRole('button', { name: 'Anmelden', exact: true })
    .waitFor({ timeout: 20_000 });
});

Then('ist die Chatfrage wiederhergestellt und wurde nicht gesendet', async function () {
  const frage = this.seite.getByRole('textbox', { name: 'Frage', exact: true });
  await frage.waitFor();
  assert.equal(await frage.inputValue(), 'Welche Fristen gelten?');
  assert.equal(this.chat?.fragen.length, 0, 'die Frage wurde automatisch gesendet');
  assert.equal(
    await this.seite.getByText('Ihre Eingaben wurden wiederhergestellt.', { exact: false }).count(),
    1,
  );
});
