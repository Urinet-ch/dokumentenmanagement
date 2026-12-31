import { once } from 'node:events';

export async function journalWarten(ereignisse, bedingung, beschreibung, timeout = 5000) {
  const signal = AbortSignal.timeout(timeout);
  while (!bedingung()) {
    try {
      await once(ereignisse, 'aenderung', { signal });
    } catch (fehler) {
      if (signal.aborted) {
        throw new Error(`Zeitüberschreitung: ${beschreibung}`, { cause: fehler });
      }
      throw fehler;
    }
  }
}
