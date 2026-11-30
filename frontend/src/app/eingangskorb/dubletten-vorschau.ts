import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NEVER, catchError, concat, finalize, of, startWith, switchMap } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';

type Zustand =
  | { status: 'laedt' | 'fehler' | 'fehlt' }
  | { status: 'bereit'; url: string };

@Component({
  selector: 'app-dubletten-vorschau',
  template: `
    @let bild = zustand();
    @if (bild.status === 'bereit') {
      <img [src]="bild.url" [alt]="texte.vorschau(titel())" />
    } @else if (bild.status === 'laedt') {
      <p>{{ texte.vorschauLaedt }}</p>
    } @else if (bild.status === 'fehler') {
      <p role="status">{{ texte.vorschauFehler }}</p>
    } @else {
      <p>{{ texte.vorschauFehlt }}</p>
    }
  `,
  styles: `
    img {
      display: block;
      max-width: 100%;
      max-height: 20rem;
      margin: 0.5rem auto;
      object-fit: contain;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DublettenVorschau {
  private readonly api = inject(DokumenteService);
  readonly id = input.required<string>();
  readonly seiten = input<number | null | undefined>();
  readonly titel = input.required<string>();
  protected readonly texte = TEXTE.eingangskorb.dubletten;
  private readonly parameter = computed(() => ({ id: this.id(), seiten: this.seiten() }));
  protected readonly zustand = toSignal(
    toObservable(this.parameter).pipe(
      switchMap(({ id, seiten }) => {
        if (!seiten || seiten < 1) return of({ status: 'fehlt' } as const);
        return this.api.apiV1DokumenteIdVorschauGet(id, 1).pipe(
          switchMap((bild) => {
            const url = URL.createObjectURL(bild);
            return concat(of({ status: 'bereit', url } as const), NEVER).pipe(
              finalize(() => URL.revokeObjectURL(url)),
            );
          }),
          catchError(() => of({ status: 'fehler' } as const)),
          startWith({ status: 'laedt' } as const),
        );
      }),
    ),
    { initialValue: { status: 'laedt' } as Zustand },
  );
}
