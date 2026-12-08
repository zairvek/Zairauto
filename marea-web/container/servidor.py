"""Servidor de descargas de Marea.

Corre dentro del contenedor de Cloudflare. Solo lo llama el Worker, nunca el navegador.

  GET  /salud            -> ok
  POST /info             {url}                  -> datos del video
  POST /preparar         {url, tipo, calidad}   -> descarga al disco y devuelve un id
  GET  /archivo/<id>     -> envía el archivo y lo borra
"""

import json
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.parse
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PUERTO = int(os.environ.get("PUERTO", "8080"))
CARPETA = os.environ.get("CARPETA", "/tmp/marea")
MAX_TRABAJOS = int(os.environ.get("MAX_TRABAJOS", "3"))
TAMANO_MAXIMO = os.environ.get("TAMANO_MAXIMO", "2G")
VIDA_ARCHIVO = 30 * 60  # segundos que un archivo preparado espera a ser descargado
CALIDADES = (2160, 1440, 1080, 720, 480, 360, 240, 144)

trabajos = threading.BoundedSemaphore(MAX_TRABAJOS)

YTDLP_BASE = [
    sys.executable, "-m", "yt_dlp",
    "--no-playlist",
    "--no-progress",
    "--no-warnings",
    "--socket-timeout", "30",
]


BLOQUEO_YOUTUBE = "YouTube bloqueó la descarga desde el servidor. Prueba otra vez más tarde"


def correr_ytdlp(argumentos: list, limite: int) -> subprocess.CompletedProcess:
    """Corre yt-dlp. YouTube a veces rechaza un intento y acepta el siguiente, así que reintenta."""
    for intento in range(3):
        proceso = subprocess.run(YTDLP_BASE + argumentos, capture_output=True, text=True, timeout=limite)
        if proceso.returncode == 0 or mensaje_de_error(proceso.stderr) != BLOQUEO_YOUTUBE:
            return proceso
        time.sleep(2 + intento * 3)
    return proceso


def mensaje_de_error(stderr: str) -> str:
    """Convierte el error de yt-dlp en una frase que entienda cualquiera."""
    texto = stderr.lower()
    if "unsupported url" in texto:
        return "Ese enlace no es compatible"
    if "sign in to confirm" in texto or "not a bot" in texto:
        return BLOQUEO_YOUTUBE
    if "private video" in texto or "video is private" in texto:
        return "El video es privado"
    if "login" in texto or "log in" in texto or "cookies" in texto:
        return "Ese sitio pide iniciar sesión para ver el video"
    if "max-filesize" in texto or "larger than max-filesize" in texto or "file is larger" in texto:
        return "El archivo pasa del límite de 2 GB"
    if ("geo" in texto and "restrict" in texto) or "not available in your country" in texto:
        return "El video no está disponible en el país del servidor"
    if "removed" in texto or "unavailable" in texto or "does not exist" in texto:
        return "El video no existe o fue borrado"
    if "timed out" in texto or "timeout" in texto:
        return "El sitio tardó demasiado en responder"
    return "No se pudo descargar ese enlace"


def url_valida(url) -> bool:
    if not isinstance(url, str) or len(url) > 2000:
        return False
    partes = urllib.parse.urlsplit(url.strip())
    return partes.scheme in ("http", "https") and bool(partes.netloc)


def obtener_info(url: str) -> dict:
    proceso = correr_ytdlp(["-J", "--", url], limite=90)
    if proceso.returncode != 0:
        raise ErrorUsuario(mensaje_de_error(proceso.stderr), proceso.stderr)
    datos = json.loads(proceso.stdout)
    alturas = sorted(
        {f.get("height") for f in datos.get("formats") or [] if f.get("height") and f.get("vcodec") != "none"},
        reverse=True,
    )
    # Ofrecemos solo calidades estándar que el video tenga (o una mayor).
    ofrecidas = [c for c in CALIDADES if any(a >= c for a in alturas)]
    if alturas and not ofrecidas:
        ofrecidas = [alturas[0]]
    formatos = datos.get("formats") or [datos]
    # Solo audio cuando todos los formatos dicen que no traen video (SoundCloud, por ejemplo).
    tiene_video = not all(f.get("vcodec") == "none" for f in formatos)
    return {
        "titulo": datos.get("title") or "Sin título",
        "autor": datos.get("uploader") or datos.get("channel") or datos.get("creator"),
        "duracion": datos.get("duration"),
        "miniatura": datos.get("thumbnail"),
        "sitio": datos.get("extractor_key") or datos.get("extractor"),
        "calidades": ofrecidas[:5],
        "tieneVideo": tiene_video,
    }


def preparar(url: str, tipo: str, calidad) -> dict:
    ident = uuid.uuid4().hex
    carpeta = os.path.join(CARPETA, ident)
    os.makedirs(carpeta)
    plantilla = os.path.join(carpeta, "%(title).120B.%(ext)s")
    opciones = [
        "--windows-filenames",
        "--max-filesize", TAMANO_MAXIMO,
        "-o", plantilla,
    ]
    if tipo == "audio":
        opciones += ["-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "0"]
    else:
        altura = calidad if calidad in CALIDADES else 1080
        # Prefiere H.264 + AAC en MP4 para que se abra en cualquier PC o celular.
        opciones += [
            "-f", "bv*+ba/b",
            "-S", f"res:{altura},vcodec:h264,acodec:m4a",
            "--merge-output-format", "mp4",
        ]
    proceso = correr_ytdlp(opciones + ["--", url], limite=15 * 60)
    archivos = [n for n in os.listdir(carpeta) if not n.endswith((".part", ".ytdl", ".temp"))]
    if proceso.returncode != 0 or not archivos:
        shutil.rmtree(carpeta, ignore_errors=True)
        raise ErrorUsuario(mensaje_de_error(proceso.stderr), proceso.stderr)
    nombre = max(archivos, key=lambda n: os.path.getsize(os.path.join(carpeta, n)))
    return {"id": ident, "nombre": nombre, "tamano": os.path.getsize(os.path.join(carpeta, nombre))}


def limpiar_viejos():
    while True:
        time.sleep(60)
        ahora = time.time()
        try:
            for nombre in os.listdir(CARPETA):
                ruta = os.path.join(CARPETA, nombre)
                if ahora - os.path.getmtime(ruta) > VIDA_ARCHIVO:
                    shutil.rmtree(ruta, ignore_errors=True)
        except FileNotFoundError:
            pass


class ErrorUsuario(Exception):
    def __init__(self, mensaje, detalle=""):
        super().__init__(mensaje)
        self.mensaje = mensaje
        self.detalle = detalle


def disposicion(nombre: str) -> str:
    ascii_ = re.sub(r'[^A-Za-z0-9._ -]', "_", nombre).strip() or "marea"
    return f"attachment; filename=\"{ascii_}\"; filename*=UTF-8''{urllib.parse.quote(nombre)}"


TIPOS = {".mp4": "video/mp4", ".webm": "video/webm", ".mkv": "video/x-matroska", ".mp3": "audio/mpeg", ".m4a": "audio/mp4"}


class Manejador(BaseHTTPRequestHandler):
    server_version = "marea"
    protocol_version = "HTTP/1.1"

    def log_message(self, formato, *args):
        sys.stderr.write("%s %s\n" % (self.command, formato % args))

    def responder_json(self, estado: int, cuerpo: dict):
        datos = json.dumps(cuerpo, ensure_ascii=False).encode()
        self.send_response(estado)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)

    def leer_json(self) -> dict:
        largo = int(self.headers.get("Content-Length") or 0)
        if largo <= 0 or largo > 10_000:
            return {}
        try:
            return json.loads(self.rfile.read(largo))
        except ValueError:
            return {}

    def do_GET(self):
        if self.path == "/salud":
            return self.responder_json(200, {"ok": True})
        coincidencia = re.fullmatch(r"/archivo/([0-9a-f]{32})", self.path)
        if not coincidencia:
            return self.responder_json(404, {"error": "No existe"})
        carpeta = os.path.join(CARPETA, coincidencia.group(1))
        try:
            nombres = os.listdir(carpeta)
        except FileNotFoundError:
            return self.responder_json(410, {"error": "El archivo ya no está. Vuelve a prepararlo"})
        if not nombres:
            return self.responder_json(410, {"error": "El archivo ya no está. Vuelve a prepararlo"})
        nombre = max(nombres, key=lambda n: os.path.getsize(os.path.join(carpeta, n)))
        ruta = os.path.join(carpeta, nombre)
        tamano = os.path.getsize(ruta)
        self.send_response(200)
        self.send_header("Content-Type", TIPOS.get(os.path.splitext(nombre)[1].lower(), "application/octet-stream"))
        self.send_header("Content-Length", str(tamano))
        self.send_header("Content-Disposition", disposicion(nombre))
        self.end_headers()
        completo = False
        try:
            with open(ruta, "rb") as archivo:
                shutil.copyfileobj(archivo, self.wfile, 1024 * 1024)
            completo = True
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            if completo:
                shutil.rmtree(carpeta, ignore_errors=True)

    def do_POST(self):
        cuerpo = self.leer_json()
        url = cuerpo.get("url")
        if self.path not in ("/info", "/preparar"):
            return self.responder_json(404, {"error": "No existe"})
        if not url_valida(url):
            return self.responder_json(400, {"error": "Pega un enlace que empiece con http:// o https://"})
        if not trabajos.acquire(blocking=False):
            return self.responder_json(429, {"error": "El servidor está ocupado. Prueba en un minuto"})
        try:
            if self.path == "/info":
                return self.responder_json(200, obtener_info(url.strip()))
            tipo = "audio" if cuerpo.get("tipo") == "audio" else "video"
            calidad = cuerpo.get("calidad")
            calidad = int(calidad) if isinstance(calidad, (int, str)) and str(calidad).isdigit() else None
            return self.responder_json(200, preparar(url.strip(), tipo, calidad))
        except ErrorUsuario as error:
            sys.stderr.write(error.detalle[-2000:] + "\n")
            return self.responder_json(422, {"error": error.mensaje})
        except subprocess.TimeoutExpired:
            return self.responder_json(504, {"error": "La descarga tardó demasiado"})
        except Exception as error:  # noqa: BLE001
            sys.stderr.write(f"Error inesperado: {error!r}\n")
            return self.responder_json(500, {"error": "Algo falló en el servidor"})
        finally:
            trabajos.release()


if __name__ == "__main__":
    os.makedirs(CARPETA, exist_ok=True)
    threading.Thread(target=limpiar_viejos, daemon=True).start()
    servidor = ThreadingHTTPServer(("0.0.0.0", PUERTO), Manejador)
    servidor.daemon_threads = True
    print(f"Marea escuchando en el puerto {PUERTO}", flush=True)
    servidor.serve_forever()
