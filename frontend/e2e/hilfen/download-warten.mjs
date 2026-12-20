export async function downloadWarten(ereignisse, klicken, passt, signal) {
  const abbruch = new AbortController();
  const warten = new Promise((resolve, reject) => {
    const ende = () => {
      ereignisse.off('download', empfangen);
      signal.removeEventListener('abort', abbrechen);
      abbruch.signal.removeEventListener('abort', abbrechen);
    };
    const abbrechen = () => {
      ende();
      reject(signal.reason ?? abbruch.signal.reason);
    };
    const empfangen = (download) => {
      if (passt(download)) {
        ende();
        resolve(download);
      }
    };
    if (signal.aborted) {
      abbrechen();
    } else {
      ereignisse.on('download', empfangen);
      signal.addEventListener('abort', abbrechen, { once: true });
      abbruch.signal.addEventListener('abort', abbrechen, { once: true });
    }
  });
  try {
    const [download] = await Promise.all([
      warten,
      Promise.resolve().then(() => {
        signal.throwIfAborted();
        return klicken();
      }),
    ]);
    return download;
  } finally {
    abbruch.abort();
  }
}
