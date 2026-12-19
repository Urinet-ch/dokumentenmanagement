# language: de
@spec-01
Funktionalität: Cache-Schutz der internen API

  @req-2.1 @api-cache
  Szenario: Jede interne GET-Operation verhindert Browser-Caching
    Dann tragen alle GET-Operationen der internen API ausser Branding «no-store»
