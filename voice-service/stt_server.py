"""StreamFlix AI · servicio local de voz a texto (PCI fase 2).

Solo escucha en 127.0.0.1: el backend Java le reenvia el audio grabado en el navegador y recibe el texto.
El audio no sale del equipo. Usa faster-whisper (modelo "base", int8, CPU).

  python voice-service/stt_server.py            # arranca en 127.0.0.1:8765
  python voice-service/stt_server.py --selftest  # transcribe un WAV de prueba y termina

El modelo se carga en el primer uso y se descarga tras 10 minutos sin peticiones, para no ocupar ~230 MB
de RAM mientras nadie usa el microfono.
"""
import io
import json
import os
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

import av
import numpy as np

HOST = "127.0.0.1"
PORT = int(os.environ.get("STREAMFLIX_VOICE_PORT", "8765"))
MODEL = os.environ.get("STREAMFLIX_VOICE_MODEL", "base")
MAX_BYTES = 10 * 1024 * 1024  # ~10 min de opus; el backend ya limita antes
IDLE_UNLOAD_S = 600

_model = None
_last_use = 0.0
_lock = threading.Lock()


def decode(data: bytes) -> np.ndarray:
    """Audio (webm/ogg/wav...) -> float32 mono 16 kHz.

    shortcut: decodifica con PyAV directamente porque faster-whisper 1.2.1 pasa a av.open() un argumento
    (metadata_errors) que PyAV 19 ya no acepta; volver a decode_audio de faster-whisper cuando lo corrijan.
    """
    out = []
    with av.open(io.BytesIO(data)) as c:
        rs = av.audio.resampler.AudioResampler(format="s16", layout="mono", rate=16000)
        for frame in c.decode(audio=0):
            out.extend(r.to_ndarray().reshape(-1) for r in rs.resample(frame))
        out.extend(r.to_ndarray().reshape(-1) for r in rs.resample(None))
    if not out:
        return np.zeros(0, dtype=np.float32)
    return np.concatenate(out).astype(np.float32) / 32768.0


def transcribe(data: bytes) -> dict:
    global _model, _last_use
    with _lock:
        if _model is None:
            from faster_whisper import WhisperModel  # import diferido: no ocupa memoria hasta el primer uso
            _model = WhisperModel(MODEL, device="cpu", compute_type="int8", cpu_threads=2)
        t0 = time.time()
        audio = decode(data)
        text = ""
        if len(audio) >= 1600:  # menos de 0,1 s: nada que transcribir
            segments, _ = _model.transcribe(audio, language="es", beam_size=1, vad_filter=True)
            text = " ".join(s.text.strip() for s in segments).strip()
        _last_use = time.time()
        return {"text": text, "seconds": round(len(audio) / 16000, 2), "ms": int((time.time() - t0) * 1000)}


def _unloader():
    global _model
    while True:
        time.sleep(30)
        with _lock:
            if _model is not None and time.time() - _last_use > IDLE_UNLOAD_S:
                _model = None


class Handler(BaseHTTPRequestHandler):
    def _json(self, code: int, body: dict):
        raw = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path == "/health":
            self._json(200, {"ok": True, "model": MODEL, "loaded": _model is not None})
        else:
            self._json(404, {"error": "no encontrado"})

    def do_POST(self):
        if self.path != "/transcribe":
            return self._json(404, {"error": "no encontrado"})
        n = int(self.headers.get("Content-Length") or 0)
        if n <= 0 or n > MAX_BYTES:
            return self._json(413 if n > MAX_BYTES else 400, {"error": "audio vacío o demasiado grande"})
        data = self.rfile.read(n)
        try:
            self._json(200, transcribe(data))
        except av.error.FFmpegError:
            self._json(400, {"error": "no pude leer el audio"})
        except Exception as e:  # el backend solo ve un mensaje generico; el detalle queda en la consola
            print("transcribe:", repr(e), file=sys.stderr)
            self._json(500, {"error": "fallo al transcribir"})

    def log_message(self, fmt, *args):  # sin registrar cada peticion
        pass


def selftest(path: str):
    with open(path, "rb") as f:
        r = transcribe(f.read())
    print(json.dumps(r, ensure_ascii=False))
    assert r["text"], "la transcripción salió vacía"


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--selftest":
        selftest(sys.argv[2])
        sys.exit(0)
    threading.Thread(target=_unloader, daemon=True).start()
    print(f"StreamFlix voz: http://{HOST}:{PORT} (modelo {MODEL}, se carga al primer uso)", flush=True)
    HTTPServer((HOST, PORT), Handler).serve_forever()
