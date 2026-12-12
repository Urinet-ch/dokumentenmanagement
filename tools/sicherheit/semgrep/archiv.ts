// Regeltest für archiv.yml (semgrep --test). Synthetisch.
export class Probe {
  roh(s: any, x: string) {
    // ruleid: archiv-angular-sanitizer-umgangen
    return s.bypassSecurityTrustHtml(x);
  }
  ok(s: any, x: string) {
    // ok: archiv-angular-sanitizer-umgangen
    return s.sanitize(1, x);
  }
}
