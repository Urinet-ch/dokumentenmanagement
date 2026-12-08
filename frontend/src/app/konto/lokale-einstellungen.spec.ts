import { TestBed } from '@angular/core/testing';
import { EingangskorbEntwurfSpeicher } from '../eingangskorb/entwurf-speicher';
import { BrandingService } from '../gemeinsam/branding.service';
import { FarbschemaService } from '../gemeinsam/farbschema';
import { EinfuehrungVermerk } from '../hilfe/einfuehrung-vermerk';
import { LokaleEinstellungen } from './lokale-einstellungen';

describe('LokaleEinstellungen', () => {
  const farbschema = { waehlen: vi.fn(() => true) };
  const vermerk = { entfernen: vi.fn(async () => true) };
  const entwuerfe = { benutzerLoeschen: vi.fn(() => true) };
  const branding = { zwischenspeicherEntfernen: vi.fn(() => true) };

  beforeEach(() => {
    vi.clearAllMocks();
    farbschema.waehlen.mockReturnValue(true);
    vermerk.entfernen.mockResolvedValue(true);
    entwuerfe.benutzerLoeschen.mockReturnValue(true);
    branding.zwischenspeicherEntfernen.mockReturnValue(true);
    TestBed.configureTestingModule({
      providers: [
        { provide: FarbschemaService, useValue: farbschema },
        { provide: EinfuehrungVermerk, useValue: vermerk },
        { provide: EingangskorbEntwurfSpeicher, useValue: entwuerfe },
        { provide: BrandingService, useValue: branding },
        LokaleEinstellungen,
      ],
    });
  });

  it('entfernt die vier lokalen Einstellungen des angemeldeten Benutzers', async () => {
    const dienst = TestBed.inject(LokaleEinstellungen);
    const person = { id: 'benutzer-1', mandant: 'mandant-1' };

    await expect(dienst.entfernen(person)).resolves.toBe(true);

    expect(farbschema.waehlen).toHaveBeenCalledExactlyOnceWith('system');
    expect(entwuerfe.benutzerLoeschen).toHaveBeenCalledExactlyOnceWith(person.id);
    expect(branding.zwischenspeicherEntfernen).toHaveBeenCalledOnce();
    expect(vermerk.entfernen).toHaveBeenCalledExactlyOnceWith(person);
  });

  it('versucht alle Löschungen und meldet Teilfehler statt Erfolg', async () => {
    farbschema.waehlen.mockReturnValue(false);
    entwuerfe.benutzerLoeschen.mockReturnValue(false);
    vermerk.entfernen.mockResolvedValue(false);
    const dienst = TestBed.inject(LokaleEinstellungen);

    await expect(dienst.entfernen({ id: 'benutzer-1', mandant: 'mandant-1' })).resolves.toBe(false);

    expect(farbschema.waehlen).toHaveBeenCalledOnce();
    expect(entwuerfe.benutzerLoeschen).toHaveBeenCalledOnce();
    expect(branding.zwischenspeicherEntfernen).toHaveBeenCalledOnce();
    expect(vermerk.entfernen).toHaveBeenCalledOnce();
  });

  it('löscht ohne angemeldeten Benutzer keine benutzerspezifischen Daten', async () => {
    const dienst = TestBed.inject(LokaleEinstellungen);

    await expect(dienst.entfernen(null)).resolves.toBe(true);

    expect(farbschema.waehlen).toHaveBeenCalledExactlyOnceWith('system');
    expect(entwuerfe.benutzerLoeschen).not.toHaveBeenCalled();
    expect(branding.zwischenspeicherEntfernen).toHaveBeenCalledOnce();
    expect(vermerk.entfernen).toHaveBeenCalledExactlyOnceWith(null);
  });
});
