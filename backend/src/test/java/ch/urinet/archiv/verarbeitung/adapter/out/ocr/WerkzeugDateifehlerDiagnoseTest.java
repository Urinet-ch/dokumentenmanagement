package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class WerkzeugDateifehlerDiagnoseTest {

    @Test
    void dateifehlerNenntStandardbibliothekOhnePfadOderInhalt(@TempDir Path arbeit) throws Exception {
        String script = """
                import contextlib, errno, importlib.util, io, os, pathlib, sys
                from unittest.mock import patch
                spec = importlib.util.spec_from_file_location('dienst', sys.argv[1])
                dienst = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(dienst)
                dienst.ROOT = pathlib.Path(sys.argv[2]).resolve()
                job = dienst.ROOT / 'lauf-test'
                job.mkdir()
                datei = job / 'vertraulicher-dateiname'
                datei.touch()
                stat = os.stat
                is_file = pathlib.Path.is_file
                def fehler(pfad, *args, **kwargs):
                    if os.fspath(pfad) == str(datei) and kwargs.get('follow_symlinks', True):
                        raise OSError(errno.EINVAL, 'vertraulicher-inhalt', str(datei))
                    return stat(pfad, *args, **kwargs)
                def datei_pruefen(pfad):
                    return True if pfad == datei else is_file(pfad)
                with patch.object(os, 'stat', fehler), patch.object(pathlib.Path, 'is_file', datei_pruefen):
                    try:
                        dienst.workspace('lauf-test')
                        raise AssertionError('Dateifehler fehlt')
                    except OSError as werkzeugfehler:
                        traceback = werkzeugfehler.__traceback__
                        zeile = None
                        while traceback:
                            if traceback.tb_frame.f_code == pathlib.Path.stat.__code__:
                                zeile = traceback.tb_lineno
                            traceback = traceback.tb_next
                        assert zeile is not None
                        ausgabe = io.StringIO()
                        with contextlib.redirect_stdout(ausgabe):
                            dienst.dateifehler_diagnose(werkzeugfehler)
                        assert f'pathlib:{zeile}' in ausgabe.getvalue()
                        print(ausgabe.getvalue(), end='')
                """;
        ProcessBuilder builder = new ProcessBuilder("python3", "-c", script,
                Path.of("src/main/docker/werkzeug-dienst.py").toAbsolutePath().toString(), arbeit.toString())
                .redirectErrorStream(true);
        builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
        Process prozess = builder.start();
        assertThat(prozess.waitFor(10, TimeUnit.SECONDS)).isTrue();
        String ausgabe = new String(prozess.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(prozess.exitValue()).as(ausgabe).isZero();
        assertThat(ausgabe.trim()).matches("werkzeug-dateifehler stelle=workspace zeile=[0-9]+ errno=EINVAL "
                + "stdlib=(?:gekuerzt,)?(?:pathlib|pfad):[0-9]+(?:,(?:pathlib|pfad):[0-9]+)* "
                + "python=[0-9]+\\.[0-9]+\\.[0-9]+");
    }
}
