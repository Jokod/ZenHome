"""Local HTTPS server for the installer tests (test certificate, 127.0.0.1, free port).

    python3 dev/test/test-https-server.py DIRECTORY CERT KEY PORT_FILE

Serves the flat files of DIRECTORY (may be recreated between requests) and writes the chosen port to PORT_FILE.
Tests only: never used by the kit.
"""
import http.server
import os
import ssl
import sys

srv, cert, key, port_file = sys.argv[1:5]
os.makedirs(srv, exist_ok=True)


class Handler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def translate_path(self, path):   # no current directory: the folder is recreated between scenarios
        return os.path.join(srv, os.path.basename(path.split("?")[0]))


server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
ctx.load_cert_chain(cert, key)
server.socket = ctx.wrap_socket(server.socket, server_side=True)
with open(port_file, "w", encoding="ascii") as f:
    f.write(str(server.server_address[1]))
server.serve_forever()
