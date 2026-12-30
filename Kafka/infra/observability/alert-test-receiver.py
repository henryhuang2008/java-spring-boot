"""Local-only webhook receiver for the Stage 4 alert delivery check."""

from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
import sys


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        payload = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        with Path(sys.argv[1]).open("ab") as log:
            log.write(datetime.now(timezone.utc).isoformat().encode() + b" " + payload + b"\n")
        self.send_response(200)
        self.end_headers()


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", 18093), Handler).serve_forever()
