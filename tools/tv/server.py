#!/usr/bin/env python3
"""A made-up IPTV provider (Xtream API) for the virtual TV's test: two accounts ("a" and "b") with invented films,
shows and channels, and plain colored posters. No real channel, film or video. tools/tv/robot.py starts it."""
import base64, json, os, re, struct, sys, time, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

VIDEO = os.environ.get("TV_VIDEO", "video")
HOST = "http://10.0.2.2:%d"
CATS = ["Ação", "Comédia", "Drama", "Suspense", "Terror", "Animação", "Ficção", "Romance", "Aventura", "Infantil"]
LIVE = ["Abertos", "Esportes", "Filmes e Séries", "Notícias", "Infantil", "Documentários", "Variedades", "Música"]
WORDS = ["Noite", "Rio", "Vento", "Pedra", "Sombra", "Cidade", "Estrela", "Trilha", "Mar", "Fogo", "Jardim", "Ponte", "Sertão", "Lua"]


def png(seed, w=200, h=300):
    color = bytes((60 + seed * 37 % 160, 50 + seed * 61 % 150, 70 + seed * 23 % 150))
    dark = bytes(c // 2 for c in color)
    raw = b"".join(b"\0" + (color if y < h * 2 // 3 else dark) * w for y in range(h))
    def part(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    return b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + part(b"IDAT", zlib.compress(raw)) + part(b"IEND", b"")


def title(i): return "%s de %s %d" % (WORDS[i % 14], WORDS[(i // 14 + 3) % 14], i)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def send(self, body, kind="application/json"):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def video(self, path):
        """One made-up film (a moving test pattern, robot.py makes it) for every title; channels get it in pieces (HLS)."""
        name = os.path.basename(path)
        f = os.path.join(VIDEO, "tv.m3u8" if name.endswith("m3u8") else name if name.endswith(".ts") else "film.mp4")
        if not os.path.isfile(f):
            return self.send_error(404)
        size = os.path.getsize(f)
        m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", ""))
        a, b = (int(m[1]), int(m[2] or size - 1)) if m else (0, size - 1)
        self.send_response(206 if m else 200)
        self.send_header("Content-Type", "application/vnd.apple.mpegurl" if f.endswith("m3u8") else "video/mp2t" if f.endswith(".ts") else "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(b - a + 1))
        if m: self.send_header("Content-Range", "bytes %d-%d/%d" % (a, b, size))
        self.end_headers()
        with open(f, "rb") as x:
            x.seek(a)
            try: self.wfile.write(x.read(b - a + 1))
            except OSError: pass   # the player closed it

    def do_GET(self):
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        host = HOST % self.server.server_port
        if u.path.startswith("/p/"):
            time.sleep(0.06)   # a provider's pictures take a moment
            n = int(u.path[3:].split(".")[0])
            return self.send(png(n) if n < 100000 else png(n, 160, 100), "image/png")
        if re.match(r"/(movie|series|live)/", u.path):
            return self.video(u.path)
        if u.path != "/player_api.php":
            return self.send_error(404)
        big = q.get("username") == "a"
        films, shows, chans = (6000, 1200, 700) if big else (900, 300, 200)
        kind = q.get("action", "")
        if kind == "":
            return self.send(json.dumps({"user_info": {"auth": 1, "status": "Active", "max_connections": "2", "active_cons": "0",
                                                       "exp_date": str(int(time.time()) + 90 * 86400)}}).encode())
        ncat = 60 if big else 12
        name = lambda c: CATS[c % 10] + ("" if c < 10 else " %d" % (c // 10 + 1))
        if kind in ("get_vod_categories", "get_series_categories"):
            out = [{"category_id": str(c), "category_name": name(c) if c != 9 else "Adultos +18"} for c in range(ncat)]
        elif kind == "get_live_categories":
            out = [{"category_id": str(c), "category_name": LIVE[c]} for c in range(8)]
        elif kind == "get_vod_streams":
            # The first category is the long one: going down it has to go on for hundreds of titles.
            out = [{"stream_id": 1000 + i, "name": title(i) + " (%d)" % (1990 + i % 35), "category_id": str(0 if i < films // 6 else i % ncat),
                    "container_extension": "mp4", "added": str(1700000000 + i * 3600), "stream_icon": host + "/p/%d.png" % i} for i in range(films)]
        elif kind == "get_series":
            out = [{"series_id": 500 + i, "name": "Série " + title(i), "category_id": str(i % ncat), "last_modified": str(1700000000 + i * 3600), "cover": host + "/p/%d.png" % (i + 9000)} for i in range(shows)]
        elif kind == "get_live_streams":
            out = [{"stream_id": 90000 + i, "name": "Canal %s %d HD" % (WORDS[i % 14], i), "category_id": str(i % 8),
                    "stream_icon": host + "/p/%d.png" % (100000 + i)} for i in range(chans)]
        elif kind == "get_series_info":
            sid = int(q.get("series_id", "0"))
            out = {"episodes": {str(s): [{"id": str(sid * 100 + s * 30 + e), "episode_num": e, "season": s, "title": "Episódio %d" % e,
                                          "container_extension": "mp4", "info": {"duration_secs": 1800}} for e in range(1, 21)] for s in (1, 2, 3)}}
        elif kind == "get_short_epg":
            now = int(time.time())
            b = lambda s: base64.b64encode(s.encode()).decode()
            out = {"epg_listings": [{"title": b("Programa de agora"), "start_timestamp": now - 900, "stop_timestamp": now + 1800},
                                    {"title": b("Programa seguinte"), "start_timestamp": now + 1800, "stop_timestamp": now + 5400}]}
        else:
            out = []
        self.send(json.dumps(out).encode())


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 8900), Handler).serve_forever()
