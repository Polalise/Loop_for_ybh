"""Ephemeral loopback TLS fixture, no external API calls or personal databases."""
import http.server, ssl, pathlib, hashlib, json, uuid, datetime
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
root=pathlib.Path(__file__).resolve().parents[1]
out=root/'work/interaction-sync-fixture';out.mkdir(parents=True,exist_ok=True)
cert=out/'server.crt';key=out/'server.key'
if not cert.exists() or not key.exists():
    private=rsa.generate_private_key(public_exponent=65537,key_size=2048)
    name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,'Loop local interaction fixture')])
    now=datetime.datetime.now(datetime.timezone.utc)
    certificate=x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(private.public_key()).serial_number(x509.random_serial_number()).not_valid_before(now-datetime.timedelta(minutes=5)).not_valid_after(now+datetime.timedelta(days=30)).sign(private,hashes.SHA256())
    key.write_bytes(private.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption()))
    cert.write_bytes(certificate.public_bytes(serialization.Encoding.PEM))
sid=str(uuid.uuid4());token='interaction_fixture_0000000000000000000000'
pair={'url':'https://127.0.0.1:18766','server_id':sid,'token':token,'fingerprint':hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest()}
(out/'connection.json').write_text(json.dumps(pair),encoding='utf-8')
records={};revision=0;reads=0
class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def reply(self,body,status=200):
        data=json.dumps({'protocol':1,'server_id':sid,**body},ensure_ascii=False).encode()
        self.send_response(status);self.send_header('Content-Length',str(len(data)));self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(data)
    def do_GET(self):
        global reads,revision
        if self.headers.get('Authorization')!='Bearer '+token:return self.reply({},401)
        reads+=1
        if reads==2:
            for k,v in records.items():
                if k.startswith('entry:'):v.update(value=0,notes='운동 시간을 저녁으로 변경')
            revision+=1
        self.reply(dict(revision=revision,records=records))
    def do_POST(self):
        global records,revision
        if self.headers.get('Authorization')!='Bearer '+token:return self.reply({},401)
        body=json.loads(self.rfile.read(int(self.headers.get('Content-Length','0'))))
        records=body['records'];revision+=1
        self.reply(dict(revision=revision,records=records))
server=http.server.ThreadingHTTPServer(('127.0.0.1',18766),Handler)
ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key);server.socket=ctx.wrap_socket(server.socket,server_side=True)
print('Loopback TLS fixture 18766: no external requests',flush=True)
server.serve_forever()
