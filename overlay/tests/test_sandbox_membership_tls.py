"""Actual local TLS HTTP round trip; fake provider and test credentials only."""
import http.client
import json
import shutil
import ssl
import subprocess
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from sandbox_membership import SandboxConfig, SandboxClient, HttpFailure
from test_sandbox_membership import catalog

@unittest.skipUnless(shutil.which("openssl"), "openssl needed for ephemeral local test CA")
class SandboxMembershipTlsTests(unittest.TestCase):
    def test_https_roundtrip_and_reject_redirect(self):
        received=[]
        state={"redirect":False}
        token="d"*64
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*args):pass
            def do_POST(self):
                body=json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                received.append((self.path,self.headers.get("Authorization"),body))
                if self.path=="/v1/login":
                    result={"token":token}
                elif self.headers.get("Authorization")!="Bearer "+token:
                    self.send_error(401);return
                elif self.path=="/v1/checkout-offers":
                    if state["redirect"]:
                        self.send_response(302);self.send_header("Location","/v1/checkout");self.end_headers();return
                    result=catalog()
                elif self.path=="/v1/checkout":
                    result={"url":"https://checkout.example/session"}
                elif self.path=="/v1/manage-billing":
                    result={"url":"https://portal.example/session"}
                else:
                    result={"status":"signed_out"}
                encoded=json.dumps(result).encode()
                self.send_response(200);self.send_header("Content-Type","application/json")
                self.send_header("Content-Length",str(len(encoded)));self.end_headers();self.wfile.write(encoded)
        with tempfile.TemporaryDirectory() as folder:
            cert,key=Path(folder)/"cert.pem",Path(folder)/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1",
                            "-subj","/CN=localhost","-addext","subjectAltName=DNS:localhost",
                            "-keyout",str(key),"-out",str(cert)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            try:server=ThreadingHTTPServer(("127.0.0.1",0),Handler)
            except OSError as exc:self.skipTest(f"Loopback unavailable: {type(exc).__name__}")
            context=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);context.load_cert_chain(cert,key)
            server.socket=context.wrap_socket(server.socket,server_side=True)
            worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
            try:
                config=SandboxConfig(f"https://localhost:{server.server_port}","https://checkout.example","https://portal.example")
                # The default trust store must reject our ephemeral CA. Test injection trusts only it.
                with self.assertRaises(ssl.SSLCertVerificationError):SandboxClient(config).login("test@example.test","test-password")
                def trusted_connection(host,port,timeout,context):
                    context.load_verify_locations(cafile=str(cert))
                    return http.client.HTTPSConnection(host,port=port,timeout=timeout,context=context)
                client=SandboxClient(config,trusted_connection)
                session=client.login("test@example.test","test-password")
                month=client.catalog(session)[0]
                self.assertEqual(client.checkout(session,month,True),"https://checkout.example/session")
                self.assertEqual(client.manage(session),"https://portal.example/session")
                state["redirect"]=True
                before=len(received)
                with self.assertRaises(HttpFailure) as error:client.catalog(session)
                self.assertEqual(error.exception.status,302)
                self.assertEqual(len(received),before+1)
                self.assertEqual(received[-1][0],"/v1/checkout-offers")
                client.logout(session)
                self.assertEqual(received[3],("/v1/checkout","Bearer "+token,month.request(True)))
                self.assertEqual(received[5],("/v1/manage-billing","Bearer "+token,{}))
            finally:
                server.shutdown();server.server_close();worker.join(timeout=5)

if __name__=="__main__":unittest.main()
