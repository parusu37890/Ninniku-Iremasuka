"""topping-maker.html を開き、できた絵を images/bowl/ に保存するための小さなサーバー（丼の画像.md の5章）。

リポジトリの直下で動かす: python docs/design/topping-maker-server.py
このパソコンからしかつながらない。使い終わったら Ctrl+C で止める。
"""
import http.server
import os
import re

OUT = "src/main/resources/static/images/bowl"


class Handler(http.server.SimpleHTTPRequestHandler):
    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def do_POST(self):
        name = os.path.basename(self.path)
        body = self.rfile.read(int(self.headers["Content-Length"]))
        ok = self.path.startswith("/save/") and re.fullmatch(r"[a-z-]+-on-[a-z]+\.webp", name)
        if ok:
            with open(os.path.join(OUT, name), "wb") as f:
                f.write(body)
        self.send_response(204 if ok else 400)
        self.end_headers()


if __name__ == "__main__":
    print("http://localhost:8093/docs/design/topping-maker.html")
    http.server.ThreadingHTTPServer(("127.0.0.1", 8093), Handler).serve_forever()
