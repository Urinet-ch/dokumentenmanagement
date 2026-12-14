export async function mitFehlendemCanvas<T>(pruefung: () => Promise<T>): Promise<T> {
  // Wie jsdom ohne Canvas-Paket, aber ohne dessen Konsolenmeldung.
  const getContext = vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
  try {
    return await pruefung();
  } finally {
    getContext.mockRestore();
  }
}
