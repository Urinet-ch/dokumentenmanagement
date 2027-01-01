import assert from 'node:assert/strict';

const BREITEN = [320, 375, 768];
const BEDIENFLAECHEN =
  'button.knopf, header.kopf input[type="search"], header.kopf a.benutzer, button.verzeichnis-knopf, .hilfe-inhalt a.pille';

async function textgroesseSetzen(seite, faktor) {
  await seite.evaluate((vergroesserung) => {
    const elemente = [...document.querySelectorAll('body *')].filter(
      (element) =>
        !element.closest('svg') &&
        [...element.childNodes].some(
          (knoten) => knoten.nodeType === Node.TEXT_NODE && knoten.textContent.trim(),
        ),
    );
    const groessen = elemente.map((element) => parseFloat(getComputedStyle(element).fontSize));
    elemente.forEach((element, index) => {
      element.dataset.layoutAuditSchrift = element.style.getPropertyValue('font-size');
      element.dataset.layoutAuditPrioritaet = element.style.getPropertyPriority('font-size');
      element.style.setProperty('font-size', `${groessen[index] * vergroesserung}px`, 'important');
    });
  }, faktor);
}

async function textgroesseZuruecksetzen(seite) {
  await seite.evaluate(() => {
    for (const element of document.querySelectorAll('[data-layout-audit-schrift]')) {
      const groesse = element.dataset.layoutAuditSchrift;
      const prioritaet = element.dataset.layoutAuditPrioritaet;
      if (groesse) element.style.setProperty('font-size', groesse, prioritaet);
      else element.style.removeProperty('font-size');
      delete element.dataset.layoutAuditSchrift;
      delete element.dataset.layoutAuditPrioritaet;
    }
  });
}

async function zweiBilderAbwarten(seite) {
  await seite.evaluate(
    () => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))),
  );
}

async function rahmenUebergangAbwarten(seite) {
  await seite.waitForFunction(
    () => {
      const rahmen = document.querySelector('mat-sidenav-container');
      const inhalt = document.querySelector('mat-sidenav-content');
      if (!rahmen || !inhalt) return true;
      const rahmenRechteck = rahmen.getBoundingClientRect();
      const inhaltRechteck = inhalt.getBoundingClientRect();
      return (
        Math.abs(inhaltRechteck.left - rahmenRechteck.left) <= 1 &&
        inhaltRechteck.width >= rahmenRechteck.width - 1
      );
    },
    null,
    { timeout: 5_000 },
  );
}

async function ansichtMessen(seite) {
  return seite.evaluate((selektor) => {
    const kennung = (element) =>
      `${element.tagName.toLowerCase()}${[...element.classList].map((name) => `.${name}`).join('')}`;
    const sichtbar = (element) => {
      const rect = element.getBoundingClientRect();
      return rect.width > 0 && rect.height > 0 && getComputedStyle(element).visibility !== 'hidden';
    };
    const klickeffektOhneText = (element) =>
      element.matches('.mat-ripple, .mat-mdc-button-ripple') && !element.textContent?.trim();
    const sichtbareRechteKante = (element) => {
      let rechts = element.getBoundingClientRect().right;
      for (let eltern = element.parentElement; eltern; eltern = eltern.parentElement) {
        if (['auto', 'scroll', 'hidden', 'clip'].includes(getComputedStyle(eltern).overflowX)) {
          rechts = Math.min(rechts, eltern.getBoundingClientRect().right);
        }
      }
      return rechts;
    };
    const bedienflaechen = [...document.querySelectorAll(selektor)].filter(sichtbar);
    const footerLinks = [...document.querySelectorAll('.stand a')].filter(sichtbar);
    const kopf = bedienflaechen.filter((element) => element.closest('header.kopf'));
    const ueberschneidungen = [];
    for (let i = 0; i < kopf.length; i++) {
      const a = kopf[i].getBoundingClientRect();
      for (let j = i + 1; j < kopf.length; j++) {
        const b = kopf[j].getBoundingClientRect();
        if (
          Math.min(a.right, b.right) > Math.max(a.left, b.left) + 1 &&
          Math.min(a.bottom, b.bottom) > Math.max(a.top, b.top) + 1
        ) {
          ueberschneidungen.push([kennung(kopf[i]), kennung(kopf[j])]);
        }
      }
    }
    const elemente = [
      document.documentElement,
      document.querySelector('mat-sidenav-content'),
    ].filter(Boolean);
    const seitwaerts = elemente
      .map((element) => ({
        name: kennung(element),
        scrollBreite: element.scrollWidth,
        ansichtsBreite: element.clientWidth,
      }))
      .filter(({ scrollBreite, ansichtsBreite }) => scrollBreite > ansichtsBreite);
    const ausserhalb = [...document.body.querySelectorAll('*')]
      .filter((element) => {
        if (element.closest('mat-sidenav, .nur-screenreader, [aria-hidden="true"]')) return false;
        if (klickeffektOhneText(element)) return false;
        const rect = element.getBoundingClientRect();
        return rect.width > 0 && rect.height > 0 && sichtbareRechteKante(element) > innerWidth + 1;
      })
      .map((element) => {
        const rect = element.getBoundingClientRect();
        return {
          name: kennung(element),
          links: Math.round(rect.left),
          rechts: Math.round(rect.right),
          breite: Math.round(rect.width),
        };
      })
      .slice(0, 8);
    const abgeschnitten = [...document.body.querySelectorAll('*')]
      .filter((element) => {
        if (
          element.matches('mat-sidenav-container') ||
          element.closest('.nur-screenreader, [aria-hidden="true"]')
        ) {
          return false;
        }
        if (klickeffektOhneText(element)) return false;
        const rect = element.getBoundingClientRect();
        if (rect.width <= 1 || rect.height <= 1) return false;
        const stil = getComputedStyle(element);
        return (
          ((stil.overflowX === 'hidden' ||
            stil.overflowX === 'clip' ||
            stil.textOverflow === 'ellipsis') &&
            element.scrollWidth > element.clientWidth + 1) ||
          ((stil.overflowY === 'hidden' || stil.overflowY === 'clip') &&
            element.scrollHeight > element.clientHeight + 1)
        );
      })
      .map(kennung);
    return {
      breite: innerWidth,
      seitwaerts,
      ausserhalb,
      abgeschnitten,
      zuKlein: bedienflaechen
        .map((element) => {
          const rect = element.getBoundingClientRect();
          const umgebung = [];
          for (let eltern = element; eltern && umgebung.length < 5; eltern = eltern.parentElement) {
            umgebung.push(kennung(eltern));
          }
          return {
            name: kennung(element),
            breite: rect.width,
            hoehe: rect.height,
            minBreite: getComputedStyle(element).minWidth,
            umgebung: umgebung.join(' > '),
          };
        })
        .filter(({ breite, hoehe }) => breite < 44 || hoehe < 44),
      footerLinksZuKlein: footerLinks
        .map((element) => {
          const rect = element.getBoundingClientRect();
          return { breite: rect.width, hoehe: rect.height };
        })
        .filter(({ breite, hoehe }) => breite < 24 || hoehe < 24),
      ueberschneidungen,
    };
  }, BEDIENFLAECHEN);
}

export async function handyDarstellungPruefen(seite) {
  const alteAnsicht = seite.viewportSize();
  try {
    for (const breite of BREITEN) {
      await seite.setViewportSize({ width: breite, height: 900 });
      await rahmenUebergangAbwarten(seite);
      for (const faktor of [1, 2]) {
        if (faktor === 2) await textgroesseSetzen(seite, faktor);
        await zweiBilderAbwarten(seite);
        const messung = await ansichtMessen(seite);
        assert.deepEqual(
          messung.seitwaerts,
          [],
          `${breite}px, Schrift ${faktor * 100}%: Seitenscrollen ${JSON.stringify({
            elemente: messung.seitwaerts,
            ausserhalb: messung.ausserhalb,
          })}`,
        );
        assert.deepEqual(
          messung.abgeschnitten,
          [],
          `${breite}px, Schrift ${faktor * 100}%: abgeschnittener Text`,
        );
        assert.deepEqual(
          messung.zuKlein,
          [],
          `${breite}px, Schrift ${faktor * 100}%: Bedienfläche unter 44 px`,
        );
        assert.deepEqual(
          messung.footerLinksZuKlein,
          [],
          `${breite}px, Schrift ${faktor * 100}%: Fusszeilen-Link unter 24 px`,
        );
        assert.deepEqual(
          messung.ueberschneidungen,
          [],
          `${breite}px, Schrift ${faktor * 100}%: überdeckte Kopfzeilen-Bedienflächen`,
        );
        if (faktor === 2) await textgroesseZuruecksetzen(seite);
      }
    }
  } finally {
    await textgroesseZuruecksetzen(seite);
    if (alteAnsicht) await seite.setViewportSize(alteAnsicht);
  }
}
