"""Ephemeral loopback TLS fixture, no external API calls or personal databases."""
import datetime
import hashlib
import http.server
import json
import pathlib
import ssl
import uuid
from copy import deepcopy
from threading import Lock

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID


class InteractionState:
    def __init__(self):
        self._records = {}
        self._revision = 0
        self._conflict_injected = False
        self._lock = Lock()

    def _snapshot(self):
        return {"revision": self._revision, "records": deepcopy(self._records)}

    def snapshot(self):
        with self._lock:
            # Return the committed baseline first. The synthetic PC edit is
            # visible on the next read, regardless of any pre-commit reads.
            response = self._snapshot()
            if not self._conflict_injected:
                entries = [v for k, v in self._records.items() if k.startswith("entry:")]
                if entries:
                    for record in entries:
                        record.update(value=0, notes="운동 시간을 저녁으로 변경")
                    self._revision += 1
                    self._conflict_injected = True
            return response

    def commit(self, body):
        with self._lock:
            if body.get("base_revision") != self._revision:
                return 409, {"error": "revision_changed"}
            self._records = deepcopy(body["records"])
            self._revision += 1
            return 200, self._snapshot()


def main():
    root = pathlib.Path(__file__).resolve().parents[1]
    out = root / "work/interaction-sync-fixture"
    out.mkdir(parents=True, exist_ok=True)
    cert, key = out / "server.crt", out / "server.key"
    if not cert.exists() or not key.exists():
        private = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Loop local interaction fixture")])
        now = datetime.datetime.now(datetime.timezone.utc)
        certificate = (
            x509.CertificateBuilder()
            .subject_name(name)
            .issuer_name(name)
            .public_key(private.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - datetime.timedelta(minutes=5))
            .not_valid_after(now + datetime.timedelta(days=30))
            .sign(private, hashes.SHA256())
        )
        key.write_bytes(private.private_bytes(
            serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()
        ))
        cert.write_bytes(certificate.public_bytes(serialization.Encoding.PEM))
    server_id = str(uuid.uuid4())
    token = "interaction_fixture_0000000000000000000000"
    pair = {
        "url": "https://127.0.0.1:18766",
        "server_id": server_id,
        "token": token,
        "fingerprint": hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest(),
    }
    (out / "connection.json").write_text(json.dumps(pair), encoding="utf-8")
    state = InteractionState()

    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def reply(self, body, status=200):
            data = json.dumps({"protocol": 1, "server_id": server_id, **body}, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            if self.headers.get("Authorization") != "Bearer " + token:
                return self.reply({}, 401)
            self.reply(state.snapshot())

        def do_POST(self):
            if self.headers.get("Authorization") != "Bearer " + token:
                return self.reply({}, 401)
            body = json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0"))))
            status, response = state.commit(body)
            self.reply(response, status)

    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    with http.server.ThreadingHTTPServer(("127.0.0.1", 18766), Handler) as server:
        server.socket = context.wrap_socket(server.socket, server_side=True)
        print("Loopback TLS fixture 18766: no external requests", flush=True)
        server.serve_forever()


if __name__ == "__main__":
    main()
