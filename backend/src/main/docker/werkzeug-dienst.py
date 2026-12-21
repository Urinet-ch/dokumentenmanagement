#!/usr/bin/python3
import http.server
import ctypes
import errno
import json
import os
import pathlib
import re
import signal
import stat
import subprocess
import sys
import tempfile
import threading
import time

ROOT = pathlib.Path(os.environ.get("WERKZEUG_ROOT", "/work")).resolve()
PORT = int(os.environ.get("WERKZEUG_PORT", "8090"))
MAX_REQUEST = 65536
MAX_FILES = 2048
MAX_BYTES = 4 * 1024 * 1024 * 1024
MAX_FILE_BYTES = 1024 * 1024 * 1024
MAX_OUTPUT = 1024 * 1024
MAX_SECONDS = 1500
BILD_MAX_SPEICHER = 768 * 1024 * 1024
IMG2PDF_MAX_SPEICHER = 768 * 1024 * 1024
OCRMYPDF_MAX_SPEICHER = 1024 * 1024 * 1024
PROGRAMS = {
    "ocrmypdf", "img2pdf", "heif-convert", "heif-info", "pdfinfo",
    "pdfimages", "pdftotext", "pdftoppm", "pruefe-bild",
}
NUMBER = re.compile(r"[0-9]{1,12}\Z")
NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]{0,100}\Z")
IMAGE = re.compile(r"quelle-[1-9][0-9]{0,2}\.(?:heic|jpe?g|png|tiff?|bmp|gif|webp)\Z")
PDF = re.compile(r"(?:quelle-[1-9][0-9]{0,2}\.pdf|bilder\.pdf|pdfa\.pdf|modell\.pdf|seiten\.pdf)\Z")
HEIC_IMAGE = re.compile(r"heic-[1-9][0-9]{0,2}(?:-[1-9][0-9]{0,2})?\.jpg\Z")
PIXEL_LIMIT = 36
PAGE_LIMIT = 500
LOCK = threading.BoundedSemaphore(1)


def subreaper():
    if sys.platform == "linux":
        libc = ctypes.CDLL(None, use_errno=True)
        if libc.prctl(36, 1, 0, 0, 0) != 0:
            raise OSError(ctypes.get_errno(), "Werkzeugprozess-Abschluss nicht verfügbar")


def nachfahren(parent):
    kinder = {}
    for eintrag in pathlib.Path("/proc").iterdir():
        if not eintrag.name.isdecimal():
            continue
        try:
            status = (eintrag / "stat").read_text()
            felder = status[status.rfind(")") + 2:].split()
            kinder.setdefault(int(felder[1]), []).append(int(eintrag.name))
        except (OSError, ValueError, IndexError):
            continue
    ergebnis = []
    stapel = [parent]
    while stapel:
        for kind in kinder.get(stapel.pop(), []):
            ergebnis.append(kind)
            stapel.append(kind)
    return ergebnis


def beende_nachfahren():
    if sys.platform != "linux":
        return
    frist = time.monotonic() + 2
    while True:
        laufend = nachfahren(os.getpid())
        if not laufend:
            return
        for pid in laufend:
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
        while True:
            try:
                pid, _ = os.waitpid(-1, os.WNOHANG)
            except ChildProcessError:
                break
            if pid == 0:
                break
        if time.monotonic() >= frist:
            raise RuntimeError("Werkzeugprozesse konnten nicht beendet werden")
        time.sleep(0.01)


def timeout_diagnose(process, program):
    state, threads = "?", 0
    try:
        for line in pathlib.Path(f"/proc/{process.pid}/status").read_text().splitlines():
            if line.startswith("State:"):
                code = line.split()[1]
                state = code if code in ("R", "S", "D", "T", "Z", "I") else "?"
            elif line.startswith("Threads:"):
                threads = int(line.split()[1])
    except (OSError, ValueError, IndexError):
        state, threads = "?", 0
    print(f"werkzeug-timeout programm={program} zustand={state} threads={threads}", flush=True)


def abbruch_diagnose(program, code, output, truncated):
    if code == 0:
        return
    text = output.lower()
    if code in (-9, 137):
        grund = "ressourcengrenze"
    elif (program == "img2pdf" and code == 1 or program == "ocrmypdf" and code == 7) \
            and "memoryerror" in text:
        grund = "ressourcengrenze"
    elif code == 124:
        grund = "zeit"
    elif any(hinweis in text for hinweis in (
            "cannot allocate memory", "can not allocate memory", "failed to allocate",
            "memory allocation failed", "out of memory", "not enough memory",
            "std::bad_alloc", "memoryerror", "pixd not made")):
        grund = "speicher-hinweis"
    else:
        grund = "unbekannt"
    print(f"werkzeug-abbruch programm={program} exit={code} grund={grund} "
          f"ausgabe-gekuerzt={str(truncated).lower()}", flush=True)


def oom_kills():
    try:
        for zeile in pathlib.Path("/sys/fs/cgroup/memory.events").read_text().splitlines():
            felder = zeile.split()
            if len(felder) == 2 and felder[0] == "oom_kill":
                return int(felder[1])
    except FileNotFoundError:
        return None
    except (OSError, ValueError):
        print("werkzeug-ressourcenzaehler nicht verfuegbar", flush=True)
    return None


def dateifehler_diagnose(error):
    stelle, zeile = "unbekannt", 0
    details = []
    standardmodule = {
        pathlib.Path.stat.__code__.co_filename: "pathlib",
        os.path.realpath.__code__.co_filename: "pfad",
    }
    traceback = error.__traceback__
    while traceback:
        code = traceback.tb_frame.f_code
        if code.co_filename == __file__ and code.co_name in ("do_POST", "run", "workspace", "checked_args", "source"):
            stelle, zeile = code.co_name, traceback.tb_lineno
        if code.co_filename in standardmodule:
            details.append(f"{standardmodule[code.co_filename]}:{traceback.tb_lineno}")
        traceback = traceback.tb_next
    grund = errno.errorcode.get(error.errno, "UNBEKANNT")
    detail = ",".join((["gekuerzt"] if len(details) > 8 else []) + details[-8:]) or "-"
    version = sys.version_info
    print(f"werkzeug-dateifehler stelle={stelle} zeile={zeile} errno={grund} "
          f"stdlib={detail} python={version.major}.{version.minor}.{version.micro}", flush=True)


def valid_request(payload):
    if not isinstance(payload, dict) or set(payload) != {"job", "programm", "argumente", "timeout"}:
        raise ValueError("Ungültige Werkzeuganfrage")
    job = payload["job"]
    program = payload["programm"]
    args = payload["argumente"]
    timeout = payload["timeout"]
    if not isinstance(job, str) or not NAME.fullmatch(job) or not job.startswith(("lauf-", "pruefung-")):
        raise ValueError("Ungültiger Auftrag")
    if not isinstance(program, str) or program not in PROGRAMS or not isinstance(args, list) or len(args) > 64:
        raise ValueError("Unbekannter Befehl")
    if not isinstance(timeout, int) or isinstance(timeout, bool) or timeout < 1:
        raise ValueError("Ungültige Zeitgrenze")
    timeout = min(timeout, MAX_SECONDS)
    if any(not isinstance(arg, str) or len(arg) > 512 or "\x00" in arg for arg in args):
        raise ValueError("Ungültiges Argument")
    return job, program, args, timeout


# Durchgänge je Eintrag, wenn ihn ein laufendes Werkzeug während der Prüfung ersetzt; danach wird abgelehnt.
WORKSPACE_VERSUCHE = 20


def workspace_entry(entry, directory):
    for versuch in range(WORKSPACE_VERSUCHE):
        try:
            vorher = entry.lstat()
        except (FileNotFoundError, NotADirectoryError):
            return None
        except OSError:
            if versuch < WORKSPACE_VERSUCHE - 1:
                continue
            raise

        groesse = None
        fehler = None
        grund = None
        linkziel = None
        erneut = False
        try:
            if stat.S_ISLNK(vorher.st_mode):
                linkziel = os.readlink(entry)
            if entry.is_symlink():
                ziel = entry.resolve()
                if not ziel.is_relative_to(directory):
                    raise ValueError("Arbeitsverzeichnis enthält einen Link ausserhalb des Auftrags")
                try:
                    ziel.stat()
                except (FileNotFoundError, NotADirectoryError):
                    pass
                except OSError as error:
                    if error.errno == errno.ELOOP:
                        raise ValueError("Arbeitsverzeichnis enthält einen ungültigen Link") from None
                    raise
                if ziel.exists() and not ziel.is_file():
                    if ziel.exists():
                        grund = "Arbeitsverzeichnis enthält einen ungültigen Link"
                    else:
                        erneut = True
            if grund is None and entry.is_file():
                groesse = entry.stat().st_size
        except (OSError, RuntimeError) as error:
            fehler = error

        try:
            nachher = entry.lstat()
        except (FileNotFoundError, NotADirectoryError):
            return None
        except OSError:
            if versuch < WORKSPACE_VERSUCHE - 1:
                continue
            raise

        unveraendert = (vorher.st_dev, vorher.st_ino, stat.S_IFMT(vorher.st_mode)) == (
            nachher.st_dev, nachher.st_ino, stat.S_IFMT(nachher.st_mode))
        if unveraendert and stat.S_ISLNK(vorher.st_mode):
            try:
                unveraendert = (vorher.st_ctime_ns == nachher.st_ctime_ns
                                 and linkziel is not None and linkziel == os.readlink(entry))
            except (FileNotFoundError, NotADirectoryError):
                return None
            except OSError:
                unveraendert = False
        if not unveraendert:
            if versuch < WORKSPACE_VERSUCHE - 1:
                continue
            raise ValueError("Arbeitsverzeichnis enthält einen ungültigen Link") from None
        if grund is not None:
            raise ValueError(grund)
        if erneut and versuch < WORKSPACE_VERSUCHE - 1:
            continue
        if fehler is not None:
            if versuch < WORKSPACE_VERSUCHE - 1:
                continue
            if isinstance(fehler, (FileNotFoundError, RuntimeError)) and stat.S_ISLNK(vorher.st_mode):
                raise ValueError("Arbeitsverzeichnis enthält einen ungültigen Link") from None
            raise fehler
        return groesse

    raise ValueError("Arbeitsverzeichnis enthält einen ungültigen Link")


def workspace(job):
    candidate = ROOT / job
    if candidate.is_symlink():
        raise ValueError("Ungültiges Arbeitsverzeichnis")
    directory = candidate.resolve(strict=True)
    if directory.parent != ROOT or not directory.is_dir():
        raise ValueError("Ungültiges Arbeitsverzeichnis")
    count = 0
    size = 0
    for entry in directory.rglob("*"):
        count += 1
        if count > MAX_FILES:
            raise ValueError("Arbeitsverzeichnis überschreitet die Dateianzahl")
        file_size = workspace_entry(entry, directory)
        if file_size is not None:
            size += file_size
            if file_size > MAX_FILE_BYTES:
                raise ValueError("Arbeitsverzeichnis überschreitet die Dateigrösse")
            if size > MAX_BYTES:
                raise ValueError("Arbeitsverzeichnis überschreitet die Gesamtgrösse")
    return directory


def checked_args(program, args, directory):
    def named(pattern, value):
        if not pattern.fullmatch(value):
            raise ValueError("Nicht freigegebener Dateiname")
        return value

    def source(pattern, value):
        name = named(pattern, value)
        path = directory / name
        if path.is_symlink() or path.resolve(strict=True).parent != directory or not path.is_file():
            raise ValueError("Werkzeugeingabe fehlt")
        return name

    result = list(args)
    if program == "heif-info":
        result = [source(IMAGE, args[0])] if len(args) == 1 and args[0].endswith(".heic") else None
    elif program == "heif-convert":
        if len(args) == 5 and args[:3] == ["--quiet", "-q", "92"]:
            result = ["--quiet", "-q", "92", source(IMAGE, args[3]),
                      named(HEIC_IMAGE, args[4])]
        else:
            result = None
    elif program == "img2pdf":
        if (len(args) >= 3 and args[:2] == ["-o", "bilder.pdf"]
                and len(args) <= MAX_FILES):
            result = ["-v", "-o", "bilder.pdf"] + [
                source(IMAGE if IMAGE.fullmatch(arg) else HEIC_IMAGE, arg) for arg in args[2:]
            ]
        else:
            result = None
    elif program == "ocrmypdf":
        prefix = ["--output-type", "pdfa-2", "--rotate-pages", "--deskew", "--max-image-mpixels"]
        if len(args) < 12 or args[:5] != prefix:
            result = None
        else:
            try:
                pixels = float(args[5])
            except ValueError:
                pixels = 0
            fixed = ["-l", "deu+eng", "--jobs", "1"]
            options = args[6:-2]
            if (not 0 < pixels <= PIXEL_LIMIT or len(options) not in (6, 7, 8)
                    or options[:4] != fixed
                    or options[4:6] != ["--oversample", "10"]
                    or any(option not in ("--skip-text", "--invalidate-digital-signatures")
                           for option in options[6:])
                    or len(set(options[6:])) != len(options[6:])
                    or not PDF.fullmatch(args[-2]) or args[-1] != "pdfa.pdf"):
                result = None
            else:
                result = args
                source(PDF, args[-2])
    elif program == "pruefe-bild":
        if (len(args) == 3 and NUMBER.fullmatch(args[1]) and NUMBER.fullmatch(args[2])
                and 0 < int(args[1]) <= PIXEL_LIMIT * 1_000_000
                and 1 <= int(args[2]) <= PAGE_LIMIT):
            result = [source(IMAGE if IMAGE.fullmatch(args[0]) else HEIC_IMAGE, args[0]),
                      args[1], args[2]]
        else:
            result = None
    elif program == "pdfinfo":
        if len(args) == 1 and PDF.fullmatch(args[0]):
            result = [source(PDF, args[0])]
        elif (len(args) == 6 and args[:1] == ["-box"] and args[1] == "-f"
              and args[3] == "-l" and NUMBER.fullmatch(args[2]) and NUMBER.fullmatch(args[4])
              and 1 <= int(args[2]) <= int(args[4]) <= PAGE_LIMIT and PDF.fullmatch(args[5])):
            result = ["-box", "-f", args[2], "-l", args[4], source(PDF, args[5])]
        else:
            result = None
    elif program == "pdfimages":
        result = ["-list", source(PDF, args[1])] if len(args) == 2 and args[0] == "-list" \
            and PDF.fullmatch(args[1]) else None
    elif program == "pdftotext":
        if len(args) == 7 and args[:5] == ["-q", "-enc", "UTF-8", "-l", "50"]:
            result = ["-q", "-enc", "UTF-8", "-l", "50", source(PDF, args[5]),
                      named(re.compile(r"(?:textebene|volltext|layout)\.txt\Z"), args[6])]
        elif len(args) == 6 and args[:4] == ["-q", "-layout", "-enc", "UTF-8"]:
            result = ["-q", "-layout", "-enc", "UTF-8", source(PDF, args[4]),
                      named(re.compile(r"(?:textebene|volltext|layout)\.txt\Z"), args[5])]
        else:
            result = None
    elif program == "pdftoppm":
        if (len(args) == 6 and args[:4] == ["-q", "-r", "72", "-png"]
                and PDF.fullmatch(args[4]) and args[5] == "vorschau"):
            result = ["-q", "-r", "72", "-png", source(PDF, args[4]), "vorschau"]
        elif (len(args) == 10 and args[:2] == ["-q", "-r"] and args[3] == "-f"
              and args[5] == "-l" and args[7] == "-png"):
            try:
                dpi, first, last = int(args[2]), int(args[4]), int(args[6])
            except ValueError:
                dpi = first = last = 0
            if (10 <= dpi <= 300 and 1 <= first == last <= PAGE_LIMIT
                    and PDF.fullmatch(args[8]) and args[9] == "seite"):
                result = args[:8] + [source(PDF, args[8]), "seite"]
            else:
                result = None
        elif len(args) in (9, 13):
            try:
                dpi, first, last = int(args[2]), int(args[4]), int(args[6])
            except ValueError:
                dpi = first = last = 0
            gray = args[7:11] == ["-gray", "-tiff", "-tiffcompression", "lzw"]
            offset = 11 if gray else 7
            if (args[:2] == ["-q", "-r"] and args[3] == "-f" and args[5] == "-l"
                    and 10 <= dpi <= 300 and 1 <= first == last <= PAGE_LIMIT
                    and len(args) == offset + 2 and PDF.fullmatch(args[offset])
                    and args[offset + 1] == "seite"):
                result = args[:offset] + [source(PDF, args[offset]), "seite"]
            else:
                result = None
        else:
            result = None
    if result is None:
        raise ValueError("Nicht freigegebener Werkzeugaufruf")
    if program == "pruefe-bild":
        image, pixels, frames = result
        script = """import sys
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
with Image.open(sys.argv[1]) as image:
    limit, frames = int(sys.argv[2]), int(sys.argv[3])
    def check():
        if image.width < 1 or image.height < 1 or image.width * image.height > limit:
            sys.exit(42)
    if image.format == "PNG":
        # APNG-Frames teilen die Bildfläche; seek würde den vorherigen Frame dekodieren.
        if image.n_frames > frames:
            sys.exit(43)
        check()
    else:
        for index in range(frames + 1):
            try:
                image.seek(index)
            except EOFError:
                break
            if index >= frames:
                sys.exit(43)
            check()
"""
        return ["/usr/bin/python3", "-c", script, image, pixels, frames]
    return ["/usr/bin/" + program] + result


def run(payload):
    job, program, args, timeout = valid_request(payload)
    directory = workspace(job)
    command = checked_args(program, args, directory)
    marker = directory / ".werkzeug-lauf"
    marker_fd = os.open(marker, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600)
    try:
        with os.fdopen(marker_fd, "w", encoding="ascii") as marker_datei:
            marker_datei.write(program)
        with tempfile.TemporaryDirectory(prefix=".werkzeug-", dir=directory) as temporaer:
            temporaer = pathlib.Path(temporaer)
            with tempfile.TemporaryFile(dir=temporaer) as output:
                # Die PID-Grenze gilt pro Container; RLIMIT_NPROC zählt auch fremde Threads derselben Host-UID.
                speicher = {
                    "pruefe-bild": BILD_MAX_SPEICHER,
                    "img2pdf": IMG2PDF_MAX_SPEICHER,
                    "ocrmypdf": OCRMYPDF_MAX_SPEICHER,
                }.get(program, 1073741824)
                command = ["/usr/bin/prlimit", f"--as={speicher}", "--cpu=750", f"--fsize={MAX_FILE_BYTES}",
                           "--nofile=64", "--"] + command
                subreaper()
                oom_vorher = oom_kills() if program == "ocrmypdf" else None
                process = subprocess.Popen(command, cwd=directory, stdin=subprocess.DEVNULL,
                                           stdout=output, stderr=subprocess.STDOUT,
                                           env={"PATH": "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                                                "LANG": "C.UTF-8", "HOME": str(temporaer),
                                                "TMPDIR": str(temporaer), "OMP_THREAD_LIMIT": "1"},
                                           close_fds=True, start_new_session=True)
                deadline = time.monotonic() + timeout
                try:
                    while True:
                        rest = deadline - time.monotonic()
                        if rest <= 0:
                            code = process.poll()
                            if code is None:
                                timeout_diagnose(process, program)
                                try:
                                    os.killpg(process.pid, signal.SIGKILL)
                                except ProcessLookupError:
                                    pass
                                process.wait()
                                code = 124
                            break
                        try:
                            code = process.wait(timeout=min(0.1, rest))
                            break
                        except subprocess.TimeoutExpired:
                            workspace(job)
                except BaseException:
                    try:
                        os.killpg(process.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                    process.wait()
                    raise
                finally:
                    try:
                        os.killpg(process.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                    if process.poll() is None:
                        process.wait()
                    beende_nachfahren()
                output_length = output.tell()
                output.seek(max(0, output_length - MAX_OUTPUT))
                text = output.read(MAX_OUTPUT).decode("utf-8", "replace")
                if program == "ocrmypdf" and code == 7 and "SubprocessOutputError" in text:
                    oom_nachher = oom_kills()
                    if oom_vorher is not None and oom_nachher is not None and oom_nachher > oom_vorher:
                        text += "\nMemoryError: Ressourcengrenze des Werkzeugcontainers erreicht"
                result = code, text, output_length > MAX_OUTPUT
                abbruch_diagnose(program, *result)
        workspace(job)
        return result
    finally:
        marker.unlink(missing_ok=True)


class Handler(http.server.BaseHTTPRequestHandler):
    server_version = "Werkzeugdienst"

    def do_GET(self):
        if self.path != "/health":
            self.send_error(404)
            return
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"ok")

    def do_POST(self):
        if self.path != "/v1/run":
            self.send_error(404)
            return
        try:
            length = int(self.headers.get("Content-Length", "-1"))
            if length < 2 or length > MAX_REQUEST:
                raise ValueError("Ungültige Anfragegrösse")
            payload = json.loads(self.rfile.read(length))
            if not LOCK.acquire(timeout=MAX_SECONDS):
                raise TimeoutError("Werkzeugdienst ausgelastet")
            try:
                code, output, truncated = run(payload)
            finally:
                LOCK.release()
            body = json.dumps({"exitCode": code, "ausgabe": output,
                               "ausgabeAbgeschnitten": truncated}).encode("utf-8")
            self.send_response(200)
        except TimeoutError as error:
            body = str(error).encode("utf-8")
            self.send_response(503)
        except (ValueError, KeyError) as error:
            body = str(error).encode("utf-8")
            self.send_response(400)
        except OSError as error:
            dateifehler_diagnose(error)
            body = b"Werkzeugdatei oder Anfrage nicht verfuegbar"
            self.send_response(400)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format, *args):
        return


if __name__ == "__main__":
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
