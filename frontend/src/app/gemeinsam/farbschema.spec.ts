import { TestBed } from '@angular/core/testing';
import { FarbschemaService } from './farbschema';

describe('FarbschemaService', () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.removeAttribute('data-farbschema');
    TestBed.configureTestingModule({ providers: [FarbschemaService] });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    localStorage.clear();
    document.documentElement.removeAttribute('data-farbschema');
  });

  it('übernimmt beim Start eine gespeicherte Wahl und setzt sie auf das Dokument', () => {
    localStorage.setItem('archiv.farbschema', 'dunkel');

    const service = TestBed.inject(FarbschemaService);

    expect(service.wahl()).toBe('dunkel');
    expect(service.dunkel()).toBe(true);
    expect(document.documentElement.dataset['farbschema']).toBe('dunkel');
  });

  it('schaltet die Wahl um und entfernt sie bei Rückkehr zum System', () => {
    const service = TestBed.inject(FarbschemaService);

    service.waehlen('hell');
    expect(service.dunkel()).toBe(false);
    expect(localStorage.getItem('archiv.farbschema')).toBe('hell');
    expect(document.documentElement.dataset['farbschema']).toBe('hell');

    service.umschalten();
    expect(service.wahl()).toBe('dunkel');
    expect(document.documentElement.dataset['farbschema']).toBe('dunkel');

    expect(service.waehlen('system')).toBe(true);
    expect(localStorage.getItem('archiv.farbschema')).toBeNull();
    expect(document.documentElement.hasAttribute('data-farbschema')).toBe(false);
  });

  it('folgt im Systemmodus einer Änderung der Betriebssystemwahl', () => {
    let wechseln: ((ereignis: MediaQueryListEvent) => void) | undefined;
    const abfrage = {
      matches: false,
      addEventListener: vi.fn((_typ: string, handler: (ereignis: MediaQueryListEvent) => void) => {
        wechseln = handler;
      }),
    } as unknown as MediaQueryList;
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue(abfrage));

    const service = TestBed.inject(FarbschemaService);
    expect(service.dunkel()).toBe(false);

    wechseln!({ matches: true } as MediaQueryListEvent);

    expect(service.dunkel()).toBe(true);
  });

  it('wendet die Wahl auch an, wenn der Browser sie nicht speichern kann', () => {
    vi.spyOn(window, 'localStorage', 'get').mockImplementation(() => {
      throw new DOMException('Speicher gesperrt', 'SecurityError');
    });
    const service = TestBed.inject(FarbschemaService);

    expect(service.waehlen('dunkel')).toBe(false);
    expect(service.wahl()).toBe('dunkel');
    expect(document.documentElement.dataset['farbschema']).toBe('dunkel');
  });
});
