// Lädt TypeScript-Module der App für Szenarien in die Seite, ohne <script> oder import() von blob:-URLs: die
// CSP der App (script-src 'self') sperrt beides, und sie soll für Testcode nicht aufgeweicht werden. page.evaluate
// läuft über das DevTools-Protokoll und unterliegt der CSP nicht (wie die axe-Injektion per evaluate(axe.source)).
// Die Module werden als CommonJS übersetzt; require löst über den letzten Pfadteil auf ('../gemeinsam/navigation'
// → 'navigation'). Nur für Module mit relativen Importen untereinander und reinen Typimporten von aussen.
import ts from 'typescript';

export async function moduleLaden(seite, globalerName, quelltexte) {
  const fabriken = Object.entries(quelltexte).map(([name, code]) => {
    const js = ts.transpileModule(code, {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
    }).outputText;
    return `${JSON.stringify(name)}: (exports, require) => {\n${js}\n}`;
  });
  await seite.evaluate(`(() => {
    const fabriken = {${fabriken.join(',\n')}};
    const geladen = {};
    const require = (pfad) => {
      const name = pfad.split('/').pop();
      if (!(name in fabriken)) throw new Error('Modul fehlt: ' + pfad);
      if (!(name in geladen)) {
        geladen[name] = {};
        fabriken[name](geladen[name], require);
      }
      return geladen[name];
    };
    globalThis[${JSON.stringify(globalerName)}] = Object.fromEntries(Object.keys(fabriken).map((n) => [n, require(n)]));
  })()`);
}
