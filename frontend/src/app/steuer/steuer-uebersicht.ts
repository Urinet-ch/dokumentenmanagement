import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { datum } from '../gemeinsam/format';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { map, Subscription } from 'rxjs';
import { TEXTE } from '../gemeinsam/texte.de-CH';

interface Zeile {
  markierungId: string;
  dokumentId: string;
  version: number;
  datum: string | null;
  partner: string | null;
  kategorieCode: string;
  kategorieName: string;
  betrag: string;
  waehrung: string;
  kategorieSumme: string;
  jahresSumme: string;
}

interface Summe {
  kategorieCode: string;
  kategorieName: string;
  waehrung: string;
  kategorieSumme: string;
  jahresSumme: string;
}

interface Seite {
  zeilen: Zeile[];
  summen: Summe[];
  seite: number;
  weitere: boolean;
}

interface Mappe {
  id: string;
  steuerjahr: number;
  status: 'OFFEN' | 'FERTIG' | 'ABGELAUFEN' | 'FEHLER';
  fortschrittDokumente: number;
  anzahlDokumente: number;
  fehlermeldung: string | null;
}

const POLLING_INTERVALL_MS = 5_000;
const POLLING_MAX_ABFRAGEN = 60;

@Component({
  selector: 'app-steuer-uebersicht',
  imports: [RouterLink, MatButtonModule, MatProgressBarModule],
  templateUrl: './steuer-uebersicht.html',
  styleUrl: './steuer-uebersicht.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SteuerUebersicht implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly zerstoert = inject(DestroyRef);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dokument = inject(DOCUMENT);
  protected readonly texte = TEXTE.steuer;
  protected readonly gruppe = TEXTE.menueGruppen.bestand;
  protected readonly datum = datum;
  protected readonly darfGemeinsamAendern = computed(() =>
    (['A30', 'A6', 'A32', 'A2', 'A3', 'A4'] as const).every((aktion) =>
      this.anmeldung.darf(aktion),
    ),
  );
  protected readonly darfMappe = computed(
    () => this.anmeldung.darf('A32') && this.anmeldung.darf('A34'),
  );
  protected readonly mappe = signal<Mappe | null>(null);
  protected readonly mappeLaedt = signal(false);
  protected readonly mappeFehler = signal<string | null>(null);
  private readonly mappeSchluessel = signal<{ jahr: number; wert: string } | null>(null);
  protected readonly mappePollingBeendet = signal(false);
  protected mappeId: string | null = null;
  private statusSequenz = 0;
  private statusAbfrage?: Subscription;
  private pollingTimer?: ReturnType<typeof setTimeout>;
  private pollingAbfragen = 0;
  protected readonly jahr = signal(
    Number(
      new Intl.DateTimeFormat('en', {
        timeZone: 'Europe/Zurich',
        year: 'numeric',
      }).format(new Date()),
    ),
  );
  protected readonly zeilen = signal<readonly Zeile[] | null>(null);
  protected readonly summen = signal<readonly Summe[]>([]);
  protected readonly seite = signal(0);
  protected readonly weitere = signal(false);
  protected readonly laedt = signal(false);
  protected readonly speichert = signal(false);
  private ladeAbfrage?: Subscription;
  protected readonly fehler = signal<string | null>(null);
  protected readonly ausgewaehlt = signal<ReadonlySet<string>>(new Set());
  protected readonly neuesJahr = signal('');
  protected readonly neueKategorie = signal('');
  protected readonly begruendung = signal('');
  protected readonly meldung = signal<string | null>(null);
  protected readonly kategorien = computed(() => {
    const gruppen = new Map<string, Zeile[]>();
    for (const zeile of this.zeilen() ?? []) {
      const schluessel = `${zeile.kategorieCode}\u0000${zeile.waehrung}`;
      const gruppe = gruppen.get(schluessel) ?? [];
      gruppe.push(zeile);
      gruppen.set(schluessel, gruppe);
    }
    return this.summen().map((summe) => ({
      summe,
      zeilen: gruppen.get(`${summe.kategorieCode}\u0000${summe.waehrung}`) ?? [],
    }));
  });
  protected readonly jahressummen = computed(() => {
    const summen = new Map<string, string>();
    for (const summe of this.summen()) summen.set(summe.waehrung, summe.jahresSumme);
    return [...summen.entries()];
  });

  ngOnInit(): void {
    this.zerstoert.onDestroy(() => this.pollingStoppen());
    this.laden();
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.zerstoert)).subscribe((parameter) => {
      this.pollingStoppen();
      this.pollingAbfragen = 0;
      this.mappePollingBeendet.set(false);
      this.statusAbfrage?.unsubscribe();
      this.mappeLaedt.set(false);
      this.mappeId = parameter.get('mappe');
      this.mappe.set(null);
      this.mappeFehler.set(null);
      this.statusSequenz++;
      if (this.mappeId && this.darfMappe()) this.mappeAktualisieren();
    });
  }

  protected mappeAnfordern(): void {
    if (!this.darfMappe() || this.mappeLaedt()) return;
    const jahr = this.jahr();
    if (!Number.isInteger(jahr) || jahr < 1 || jahr > 9999) {
      this.mappeFehler.set(this.texte.jahrFehler);
      return;
    }
    this.mappeLaedt.set(true);
    this.mappeFehler.set(null);
    const bisher = this.mappeSchluessel();
    const schluessel = bisher?.jahr === jahr ? bisher.wert : crypto.randomUUID();
    this.mappeSchluessel.set({ jahr, wert: schluessel });
    schreibanfrage(this.http.post<Mappe>(`/api/v1/steuerjahre/${jahr}/mappen`, null, {
      headers: { 'Idempotency-Key': schluessel },
    }))
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (mappe) => {
          this.mappeLaedt.set(false);
          this.mappeSchluessel.set(null);
          void this.router.navigate([], {
            relativeTo: this.route,
            queryParams: { mappe: mappe.id },
          });
        },
        error: (fehler: unknown) => {
          this.mappeLaedt.set(false);
          this.mappeFehler.set(this.fehlertext(fehler, this.texte.mappeAnfordernFehler));
        },
      });
  }

  protected mappeAktualisieren(automatisch = false): void {
    const id = this.mappeId;
    if (!id || !this.darfMappe()) return;
    if (this.mappeLaedt()) {
      if (automatisch) this.pollingPlanen();
      return;
    }
    this.pollingStoppen();
    if (!automatisch) {
      this.pollingAbfragen = 0;
      this.mappePollingBeendet.set(false);
    }
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)) {
      this.mappeFehler.set(this.texte.mappeStatusFehler);
      return;
    }
    const sequenz = ++this.statusSequenz;
    this.mappeLaedt.set(true);
    this.mappeFehler.set(null);
    this.statusAbfrage = this.http
      .get<Mappe>(`/api/v1/steuer-mappen/${id}`)
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (mappe) => {
          this.mappeLaedt.set(false);
          if (sequenz !== this.statusSequenz) return;
          if (
            !mappe ||
            typeof mappe.id !== 'string' ||
            mappe.id.toLowerCase() !== id.toLowerCase() ||
            !Number.isInteger(mappe.steuerjahr) ||
            mappe.steuerjahr < 1 ||
            mappe.steuerjahr > 9999 ||
            !['OFFEN', 'FERTIG', 'ABGELAUFEN', 'FEHLER'].includes(mappe.status)
          ) {
            this.mappeFehler.set(this.texte.mappeStatusFehler);
            return;
          }
          this.mappe.set(mappe);
          if (mappe.status === 'OFFEN') this.pollingPlanen();
        },
        error: () => {
          this.mappeLaedt.set(false);
          if (sequenz === this.statusSequenz) {
            this.mappe.set(null);
            this.mappeFehler.set(this.texte.mappeStatusFehler);
          }
        },
      });
  }

  private pollingPlanen(): void {
    if (this.pollingAbfragen >= POLLING_MAX_ABFRAGEN) {
      this.mappePollingBeendet.set(true);
      return;
    }
    this.pollingTimer = setTimeout(() => {
      this.pollingTimer = undefined;
      this.pollingAbfragen++;
      this.mappeAktualisieren(true);
    }, POLLING_INTERVALL_MS);
  }

  private pollingStoppen(): void {
    clearTimeout(this.pollingTimer);
    this.pollingTimer = undefined;
  }

  protected mappeHerunterladen(): void {
    const mappe = this.mappe();
    if (!this.darfMappe() || !mappe || mappe.status !== 'FERTIG' || this.mappeLaedt()) return;
    this.mappeLaedt.set(true);
    this.mappeFehler.set(null);
    this.http
      .get(`/api/v1/steuerjahre/${mappe.steuerjahr}/mappen/${mappe.id}/download`, {
        responseType: 'blob',
      })
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (pdf) => {
          this.mappeLaedt.set(false);
          const url = URL.createObjectURL(pdf);
          const link = this.dokument.createElement('a');
          link.href = url;
          link.download = `steuer-mappe-${mappe.steuerjahr}-${mappe.id}.pdf`;
          link.hidden = true;
          this.dokument.body.append(link);
          link.click();
          link.remove();
          setTimeout(() => URL.revokeObjectURL(url));
        },
        error: () => {
          this.mappeLaedt.set(false);
          this.mappeFehler.set(this.texte.mappeDownloadFehler);
        },
      });
  }

  protected jahrAendern(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      if (this.speichert()) return;
      // Eine späte Antwort darf keine Beträge des alten Jahres unter dem neuen zeigen.
      this.ladeAbfrage?.unsubscribe();
      this.laedt.set(false);
      this.fehler.set(null);
      const jahr = event.target.valueAsNumber;
      this.jahr.set(jahr);
      if (this.mappeSchluessel()?.jahr !== jahr) this.mappeSchluessel.set(null);
      this.zeilen.set(null);
      this.summen.set([]);
      this.seite.set(0);
      this.ausgewaehlt.set(new Set());
      this.meldung.set(null);
    }
  }

  protected laden(seite = 0): void {
    if (this.laedt()) return;
    const jahr = this.jahr();
    this.zeilen.set(null);
    if (!Number.isInteger(jahr) || jahr < 1 || jahr > 9999) {
      this.fehler.set(this.texte.jahrFehler);
      return;
    }
    this.fehler.set(null);
    this.ausgewaehlt.set(new Set());
    this.laedt.set(true);
    this.ladeAbfrage = this.http
      .get<Seite>(`/api/v1/steuer/uebersicht/${jahr}`, { params: { seite } })
      .pipe(
        map((stand) => {
          const summeGueltig = (s: Summe) =>
            !!s &&
            !!s.kategorieCode &&
            !!s.kategorieName &&
            /^[A-Z]{3}$/.test(s.waehrung) &&
            [s.kategorieSumme, s.jahresSumme].every((w) => /^-?\d+\.\d{2}$/.test(w));
          if (
            !stand ||
            !Array.isArray(stand.zeilen) ||
            !Array.isArray(stand.summen) ||
            stand.seite !== seite ||
            typeof stand.weitere !== 'boolean' ||
            stand.summen.some((s) => !summeGueltig(s)) ||
            stand.zeilen.some(
              (z) =>
                !z ||
                !z.markierungId ||
                !z.dokumentId ||
                !Number.isInteger(z.version) ||
                z.version < 1 ||
                !z.kategorieCode ||
                !z.kategorieName ||
                !/^[A-Z]{3}$/.test(z.waehrung) ||
                ![z.betrag, z.kategorieSumme, z.jahresSumme].every((w) => /^-?\d+\.\d{2}$/.test(w)),
            )
          ) {
            throw new Error('Ungültiger Vertrag der Steuerübersicht');
          }
          return stand;
        }),
        takeUntilDestroyed(this.zerstoert),
      )
      .subscribe({
        next: (stand) => {
          this.zeilen.set(stand.zeilen);
          this.summen.set(stand.summen);
          this.seite.set(stand.seite);
          this.weitere.set(stand.weitere);
          this.laedt.set(false);
        },
        error: (fehler) => {
          this.laedt.set(false);
          this.fehler.set(
            fehler instanceof HttpErrorResponse &&
              fehler.status === 413 &&
              fehler.error?.fehlercode === 'STEUER_UEBERSICHT_ZU_GROSS'
              ? this.texte.uebersichtZuGross
              : this.fehlertext(fehler, this.texte.ladeFehler),
          );
        },
      });
  }

  /** 403 ist für Treuhänder ohne Jahresfreigabe der Normalfall (Spec 11, Req 8.3), kein vorübergehender Fehler. */
  private fehlertext(fehler: unknown, standard: string): string {
    return fehler instanceof HttpErrorResponse && fehler.status === 403
      ? this.texte.jahrNichtErlaubt
      : standard;
  }

  protected auswahlAendern(zeile: Zeile, event: Event): void {
    if (!(event.target instanceof HTMLInputElement)) return;
    const auswahl = new Set(this.ausgewaehlt());
    if (event.target.checked) auswahl.add(zeile.markierungId);
    else auswahl.delete(zeile.markierungId);
    this.ausgewaehlt.set(auswahl);
  }

  protected feldAendern(feld: 'jahr' | 'kategorie' | 'begruendung', event: Event): void {
    if (!(event.target instanceof HTMLInputElement)) return;
    if (feld === 'jahr') this.neuesJahr.set(event.target.value);
    else if (feld === 'kategorie') this.neueKategorie.set(event.target.value);
    else this.begruendung.set(event.target.value);
  }

  protected gemeinsamAendern(): void {
    if (this.laedt()) return;
    const ausgewaehlt = (this.zeilen() ?? []).filter((z) => this.ausgewaehlt().has(z.markierungId));
    const jahrText = this.neuesJahr().trim();
    const kategorie = this.neueKategorie().trim();
    const begruendung = this.begruendung().trim();
    const jahr = jahrText ? Number(jahrText) : null;
    if (
      !ausgewaehlt.length ||
      ausgewaehlt.length > 100 ||
      (!jahrText && !kategorie) ||
      (jahr !== null && (!Number.isInteger(jahr) || jahr < 1 || jahr > 9999))
    ) {
      this.fehler.set(this.texte.auswahlFehler);
      return;
    }
    if (!begruendung || Array.from(begruendung).length > 1000) {
      this.fehler.set(this.texte.begruendungFehlt);
      return;
    }
    this.fehler.set(null);
    this.meldung.set(null);
    this.laedt.set(true);
    this.speichert.set(true);
    schreibanfrage(this.http.patch(`/api/v1/steuer/uebersicht/${this.jahr()}/mehrfach`, {
        markierungen: ausgewaehlt.map((z) => ({
          dokumentId: z.dokumentId,
          markierungId: z.markierungId,
          etag: `"${z.version}"`,
        })),
        steuerjahr: jahr,
        kategorieCode: kategorie || null,
        begruendung,
      }))
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: () => {
          this.laedt.set(false);
          this.speichert.set(false);
          this.neuesJahr.set('');
          this.neueKategorie.set('');
          this.begruendung.set('');
          this.meldung.set(this.texte.geaendert);
          this.laden();
        },
        error: () => {
          this.laedt.set(false);
          this.speichert.set(false);
          this.fehler.set(this.texte.aendernFehler);
        },
      });
  }

  protected betrag(wert: string, waehrung: string): string {
    const teile = /^(-?)(\d+)\.(\d{2})$/.exec(wert);
    if (!teile) throw new Error('Ungültiger Betrag');
    return `${waehrung} ${teile[1]}${teile[2].replace(/\B(?=(\d{3})+(?!\d))/g, "'")}.${teile[3]}`;
  }
}
