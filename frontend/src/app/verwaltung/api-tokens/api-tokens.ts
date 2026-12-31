import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButton, MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { ApiToken, APITokensService } from '../../gemeinsam/api';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { kontoverwaltungEinstiege } from '../../gemeinsam/anmeldung/kontoverwaltung';
import { zeitpunkt } from '../../gemeinsam/format';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import {
  AusstellbarerScope,
  ablaufdatumGueltig,
  ausstellungMoeglich,
  ablaufdatumText as zeigeAblaufdatum,
  heuteInZurich,
  langeUngenutzt,
  scopeText,
  sortiereApiTokens,
  spaetestesAblaufdatum,
  tokenStatus,
} from './api-tokens-logik';

@Component({
  selector: 'app-api-tokens',
  imports: [MatButtonModule, MatMenuModule],
  templateUrl: './api-tokens.html',
  styleUrl: './api-tokens.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApiTokens implements OnInit {
  private readonly apiTokens = inject(APITokensService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly ablaufdatum = viewChild<ElementRef<HTMLInputElement>>('ablaufdatum');
  private readonly ausstellungName = viewChild<ElementRef<HTMLInputElement>>('ausstellungName');
  private readonly ausstellungAusloeser = viewChild<MatButton>('ausstellungAusloeser');
  private readonly geheimnisHinweis = viewChild<ElementRef<HTMLParagraphElement>>('geheimnisHinweis');

  protected readonly texte = TEXTE.apiTokens;
  protected readonly passkeysUrl = kontoverwaltungEinstiege()?.passkeys ?? null;
  protected readonly gruppe = TEXTE.menueGruppen.verwaltung;
  protected readonly neuLaden = TEXTE.eingangskorb.neuLaden;
  protected readonly zeitpunkt = zeitpunkt;
  protected readonly scopeText = scopeText;
  protected readonly tokenStatus = tokenStatus;
  protected readonly ablaufdatumText = zeigeAblaufdatum;
  protected readonly ablaufdatumGueltig = ablaufdatumGueltig;
  protected readonly langeUngenutzt = langeUngenutzt;
  protected readonly heute = heuteInZurich();
  protected readonly spaetestesAblaufdatum = spaetestesAblaufdatum(this.heute);
  protected readonly spaetesterLeseAblauf = spaetestesAblaufdatum(this.heute, 1);
  protected readonly ausstellungMoeglich = ausstellungMoeglich;
  protected readonly tokens = signal<readonly ApiToken[] | null>(null);
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly bestaetigung = signal<string | null>(null);
  protected readonly widerrufLaeuft = signal<string | null>(null);
  protected readonly ablaufLaeuft = signal<string | null>(null);
  protected readonly ablaufWerte = signal<Record<string, string>>({});
  protected readonly ablaufOffen = signal<string | null>(null);
  protected readonly ausstellungOffen = signal(false);
  protected readonly ausstellungLaeuft = signal(false);
  protected readonly neuerName = signal('');
  protected readonly neuerAblauf = signal('');
  protected readonly neuerScope = signal<AusstellbarerScope>('lesen');
  protected readonly umfangBestaetigt = signal(false);
  protected readonly geheimnis = signal<string | null>(null);

  /** Nach dem Passkey-Step-up wieder zu öffnende Ablaufänderung (Token-ID und gewählter Wert, null = entfernen). */
  private ausstehenderAblauf: { id: string; datum: string | null } | null = null;
  private ladeSequenz = 0;

  ngOnInit(): void {
    const fortsetzung = this.anmeldung.fortsetzungEntnehmen();
    const gueltig = !fortsetzung || this.fortsetzen(fortsetzung);
    this.laden();
    if (!gueltig) this.fehler.set(this.texte.fehlerPasskey);
  }

  protected laden(): void {
    const sequenz = ++this.ladeSequenz;
    this.fehler.set(null);
    this.tokens.set(null);
    this.apiTokens.apiV1ApiTokensGet().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (tokens) => {
        if (sequenz !== this.ladeSequenz) return;
        this.ablaufWerte.set({});
        this.ablaufOffen.set(null);
        this.tokens.set(sortiereApiTokens(tokens));
        const ausstehend = this.ausstehenderAblauf;
        this.ausstehenderAblauf = null;
        const token = ausstehend && tokens.find((eintrag) => eintrag.id === ausstehend.id);
        if (ausstehend && token && this.ablaufBearbeitbar(token)) {
          if (ausstehend.datum !== null) {
            this.ablaufWerte.set({ [ausstehend.id]: ausstehend.datum });
          }
          this.ablaufAnzeigen(token);
        } else if (ausstehend) {
          this.meldung.set(token ? this.texte.nichtMehrBearbeitbar : this.texte.nichtMehrVorhanden);
        }
      },
      error: (fehler: unknown) => {
        if (sequenz === this.ladeSequenz) this.fehler.set(this.ladeFehlermeldung(fehler));
      },
    });
  }

  protected bestaetigungAnzeigen(token: ApiToken): void {
    if (token.aktiv === true && token.id && !this.widerrufLaeuft()) {
      this.fehler.set(null);
      this.meldung.set(null);
      this.ablaufOffen.set(null);
      this.bestaetigung.set(token.id);
    }
  }

  protected ablaufAnzeigen(token: ApiToken): void {
    if (this.ablaufBearbeitbar(token) && token.id) {
      this.bestaetigung.set(null);
      this.ablaufOffen.set(token.id);
      afterNextRender(() => this.ablaufdatum()?.nativeElement.focus(), { injector: this.injector });
    }
  }

  protected abbrechen(): void {
    if (!this.widerrufLaeuft()) {
      this.bestaetigung.set(null);
    }
  }

  protected ausstellungOeffnen(): void {
    this.ausstellungOffen.set(true);
    afterNextRender(() => this.ausstellungName()?.nativeElement.focus(), { injector: this.injector });
  }

  protected geheimnisSchliessen(): void {
    this.geheimnis.set(null);
    afterNextRender(() => this.ausstellungAusloeser()?.focus(), { injector: this.injector });
  }

  protected widerrufen(token: ApiToken): void {
    const id = token.id;
    if (token.aktiv !== true || !id || this.widerrufLaeuft() || this.bestaetigung() !== id) {
      return;
    }
    this.widerrufLaeuft.set(id);
    this.fehler.set(null);
    this.meldung.set(null);
    schreibanfrage(this.apiTokens.apiV1ApiTokensTokenIdDelete(id)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.bestaetigung.set(null);
        this.meldung.set(this.texte.widerrufErfolgreich);
        this.laden();
        this.widerrufLaeuft.set(null);
      },
      error: (fehler: unknown) => {
        this.bestaetigung.set(null);
        this.widerrufLaeuft.set(null);
        if (
          fehler instanceof HttpErrorResponse &&
          fehler.status === 404 &&
          this.problemcode(fehler) === 'NICHT_GEFUNDEN'
        ) {
          this.meldung.set(this.texte.nichtMehrVorhanden);
          this.laden();
        } else {
          this.fehler.set(this.widerrufFehlermeldung(fehler));
        }
      },
    });
  }

  protected statusText(token: ApiToken): string {
    switch (tokenStatus(token)) {
      case 'aktiv':
        return this.texte.aktiv;
      case 'abgelaufen':
        return this.texte.abgelaufen;
      default:
        return this.texte.widerrufenStatus;
    }
  }

  protected ablaufBearbeitbar(token: ApiToken): boolean {
    return (
      token.aktiv === true &&
      tokenStatus(token) !== 'abgelaufen' &&
      !!token.id &&
      (token.scope === 'generator' || token.scope === 'import' || token.scope === 'lesen')
    );
  }

  protected ablaufWert(token: ApiToken): string {
    if (!token.id) {
      return '';
    }
    return this.ablaufWerte()[token.id] ?? this.ablaufdatumText(token) ?? '';
  }

  protected ablaufdatumAendern(token: ApiToken, ereignis: Event): void {
    const eingabe = ereignis.target;
    if (!token.id || !(eingabe instanceof HTMLInputElement)) {
      return;
    }
    const wert = eingabe.value;
    this.ablaufWerte.update((werte) => ({ ...werte, [token.id!]: wert }));
    this.fehler.set(null);
  }

  protected ablaufSpeichern(token: ApiToken): void {
    const datum = this.ablaufWert(token);
    if (!this.ablaufBearbeitbar(token) || !ablaufdatumGueltig(datum, this.heute, token.scope === 'lesen' ? 1 : 5)) {
      this.fehler.set(token.scope === 'lesen' ? this.texte.leseAblaufUngueltig : this.texte.ablaufdatumUngueltig);
      return;
    }
    this.ablaufAendern(token, datum);
  }

  protected ablaufEntfernen(token: ApiToken): void {
    if (this.ablaufBearbeitbar(token) && token.scope !== 'lesen') {
      this.ablaufAendern(token, null);
    }
  }

  protected scopeWaehlen(scope: AusstellbarerScope): void {
    this.neuerScope.set(scope);
    this.neuerAblauf.set('');
    this.umfangBestaetigt.set(false);
  }

  protected ausstellungSchliessen(): void {
    this.ausstellungOffen.set(false);
    this.neuerScope.set('lesen');
    this.neuerName.set('');
    this.neuerAblauf.set('');
    this.umfangBestaetigt.set(false);
    afterNextRender(() => {
      const ziel = this.geheimnis()
        ? this.geheimnisHinweis()?.nativeElement
        : this.ausstellungAusloeser();
      ziel?.focus();
    }, { injector: this.injector });
  }

  protected ausstellen(): void {
    const name = this.neuerName().trim();
    const datum = this.neuerAblauf();
    const scope = this.neuerScope();
    if (this.ausstellungLaeuft() || !ausstellungMoeglich(scope, name, datum, this.umfangBestaetigt(), this.heute)) {
      return;
    }
    this.ausstellungLaeuft.set(true);
    this.fehler.set(null);
    schreibanfrage(this.apiTokens.apiV1ApiTokensPost({
      name, scope, gueltigBis: datum || null, umfangBestaetigt: true,
    })).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (erstellt) => {
        this.ausstellungLaeuft.set(false);
        this.ausstellungSchliessen();
        if (!erstellt.token) {
          this.fehler.set(this.texte.fehlerAusstellung);
          return;
        }
        this.geheimnis.set(erstellt.token);
        this.laden();
      },
      error: (fehler: unknown) => {
        this.ausstellungLaeuft.set(false);
        if (fehler instanceof HttpErrorResponse && fehler.status === 403
            && this.problemcode(fehler) === 'ZWEITER_FAKTOR_NOETIG') {
          this.passkeyAnfordern({ typ: 'api-token', name, datum, scope, bestaetigt: this.umfangBestaetigt() },
            this.texte.fehlerAusstellung);
        } else {
          this.fehler.set(this.texte.fehlerAusstellung);
        }
      },
    });
  }

  /** Merkt die Eingaben (an Benutzer und Mandant gebunden) und fordert die Passkey-Stufe an (Req 2.5). */
  private passkeyAnfordern(daten: Record<string, unknown>, fehlertext: string): void {
    const benutzer = this.anmeldung.benutzer();
    if (!benutzer?.id || !benutzer.mandant) {
      this.fehler.set(fehlertext);
      return;
    }
    const fortsetzung = JSON.stringify({ ...daten, benutzer: benutzer.id, mandant: benutzer.mandant });
    void this.anmeldung.anmelden('/verwaltung/api-tokens', true, fortsetzung, '2')
      .catch(() => this.fehler.set(this.texte.fehlerPasskey));
  }

  private fortsetzen(fortsetzung: string): boolean {
    try {
      const daten: unknown = JSON.parse(fortsetzung);
      if (typeof daten !== 'object' || daten === null) throw new Error('Fortsetzung ungültig');
      const wert = daten as Record<string, unknown>;
      const benutzer = this.anmeldung.benutzer();
      if (wert['benutzer'] !== benutzer?.id || wert['mandant'] !== benutzer?.mandant) {
        throw new Error('Fortsetzung ungültig');
      }
      if (wert['typ'] === 'api-token-ablauf' && typeof wert['id'] === 'string'
          && (typeof wert['datum'] === 'string' || wert['datum'] === null)) {
        this.ausstehenderAblauf = { id: wert['id'], datum: wert['datum'] };
        return true;
      }
      if (wert['typ'] !== 'api-token' || typeof wert['name'] !== 'string'
          || typeof wert['datum'] !== 'string' || (wert['scope'] !== 'lesen' && wert['scope'] !== 'generator')
          || typeof wert['bestaetigt'] !== 'boolean') throw new Error('Fortsetzung ungültig');
      this.neuerName.set(wert['name']);
      this.neuerAblauf.set(wert['datum']);
      this.neuerScope.set(wert['scope']);
      this.umfangBestaetigt.set(wert['bestaetigt']);
      this.ausstellungOffen.set(true);
      return true;
    } catch {
      return false;
    }
  }

  protected eingabe(ereignis: Event): string {
    return (ereignis.target as HTMLInputElement).value;
  }

  private ablaufAendern(token: ApiToken, datum: string | null): void {
    const id = token.id;
    if (!id || this.ablaufLaeuft()) {
      return;
    }
    this.ablaufLaeuft.set(id);
    this.fehler.set(null);
    this.meldung.set(null);
    const anfrage =
      datum === null
        ? this.apiTokens.apiV1ApiTokensTokenIdGueltigBisDelete(id)
        : this.apiTokens.apiV1ApiTokensTokenIdGueltigBisPut(id, { gueltigBis: datum });
    schreibanfrage(anfrage).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.meldung.set(
          datum === null ? this.texte.ablaufEntfernt : this.texte.ablaufGespeichert,
        );
        this.ablaufLaeuft.set(null);
        this.laden();
      },
      error: (fehler: unknown) => {
        this.ablaufLaeuft.set(null);
        if (
          fehler instanceof HttpErrorResponse &&
          fehler.status === 404 &&
          this.problemcode(fehler) === 'NICHT_GEFUNDEN'
        ) {
          this.meldung.set(this.texte.nichtMehrVorhanden);
          this.laden();
        } else if (
          fehler instanceof HttpErrorResponse &&
          fehler.status === 400 &&
          this.problemcode(fehler) === 'ANFRAGE_UNGUELTIG'
        ) {
          this.fehler.set(token.scope === 'lesen' ? this.texte.leseAblaufUngueltig : this.texte.ablaufdatumUngueltig);
        } else if (
          fehler instanceof HttpErrorResponse &&
          fehler.status === 409 &&
          this.problemcode(fehler) === 'API_TOKEN_ABGELAUFEN'
        ) {
          this.laden();
          this.fehler.set(this.texte.fehlerAblaufAbgelaufen);
        } else if (fehler instanceof HttpErrorResponse && fehler.status === 403
            && this.problemcode(fehler) === 'ZWEITER_FAKTOR_NOETIG') {
          this.passkeyAnfordern({ typ: 'api-token-ablauf', id, datum }, this.texte.fehlerAblauf);
        } else if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
          this.fehler.set(this.texte.fehlerRecht);
        } else {
          this.fehler.set(this.texte.fehlerAblauf);
        }
      },
    });
  }

  private ladeFehlermeldung(fehler: unknown): string {
    if (!(fehler instanceof HttpErrorResponse)) {
      return this.texte.fehlerLaden;
    }
    if (fehler.status === 401) {
      return this.texte.fehlerSitzung;
    }
    if (fehler.status === 403) {
      return this.texte.fehlerRecht;
    }
    return fehler.status === 0 ? this.texte.fehlerVerbindung : this.texte.fehlerLaden;
  }

  private widerrufFehlermeldung(fehler: unknown): string {
    if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
      return this.texte.fehlerRecht;
    }
    return this.texte.fehlerAllgemein;
  }

  private problemcode(fehler: unknown): string | null {
    if (
      !(fehler instanceof HttpErrorResponse) ||
      typeof fehler.error !== 'object' ||
      fehler.error === null
    ) {
      return null;
    }
    const code = (fehler.error as Record<string, unknown>)['fehlercode'];
    return typeof code === 'string' ? code : null;
  }
}
