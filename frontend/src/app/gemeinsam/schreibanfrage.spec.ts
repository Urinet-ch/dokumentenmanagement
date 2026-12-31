import { Subject } from 'rxjs';
import { schreibanfrage } from './schreibanfrage';

describe('schreibanfrage', () => {
  it('sendet genau einmal und reicht Antwort oder Fehler weiter', () => {
    const quelle = new Subject<number>();
    const next = vi.fn();
    const error = vi.fn();
    schreibanfrage(quelle).subscribe({ next, error });
    quelle.next(1);
    expect(next).toHaveBeenCalledExactlyOnceWith(1);
    quelle.error('Fehler');
    expect(error).toHaveBeenCalledExactlyOnceWith('Fehler');
  });

  it('läuft nach dem Abbestellen weiter, ohne die Antwort zuzustellen', () => {
    const quelle = new Subject<number>();
    const next = vi.fn();
    schreibanfrage(quelle).subscribe({ next, error: next }).unsubscribe();
    expect(quelle.observed).toBe(true);
    quelle.error('Fehler');
    expect(next).not.toHaveBeenCalled();
  });
});
