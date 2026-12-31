"""Recording should accept valid manifest payloads despite extensionless provider URLs."""
import functools, http.server, threading, tempfile, time, unittest, zipfile
from pathlib import Path
from dvr import is_hls_manifest, record
from media_encoder import encoder_path

class ExtensionlessRecording(unittest.TestCase):
    def test_media_sniff_excludes_catalog_playlist_and_ts(self):
        self.assertTrue(is_hls_manifest(b'#EXTM3U\r\n#EXT-X-VERSION:3\r\n'))
        self.assertFalse(is_hls_manifest(b'#EXTM3U\n#EXTINF:-1,Channel\nhttps://example.com/live.ts'))
        self.assertFalse(is_hls_manifest(b'G'+b'\x00'*187))
        self.assertFalse(is_hls_manifest(b'<html>not a stream</html>'))

    def test_real_extensionless_and_redirect_manifest_capture(self):
        try: encoder_path()
        except RuntimeError: self.skipTest('FFmpeg unavailable')
        root=Path(__file__).resolve().parents[1]/'smoke_hls'
        class Fixture(http.server.SimpleHTTPRequestHandler):
            def do_GET(self):
                if self.path=='/watch':
                    body=(root/'one.m3u8').read_bytes()
                    self.send_response(200)
                    self.send_header('Content-Type','application/octet-stream')
                    self.send_header('Content-Length',str(len(body)))
                    self.end_headers();self.wfile.write(body);return
                if self.path=='/redirect':
                    self.send_response(302);self.send_header('Location','/two.m3u8');self.end_headers();return
                if self.path=='/catalog':
                    body=b'#EXTM3U\n#EXTINF:-1,Channel\nhttps://example.com/live.ts\n'
                    self.send_response(200);self.send_header('Content-Length',str(len(body)));self.end_headers();self.wfile.write(body);return
                super().do_GET()
            def log_message(self,*args):pass
        server=http.server.ThreadingHTTPServer(('127.0.0.1',0),functools.partial(Fixture,directory=str(root)))
        worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
        try:
            base=f'http://127.0.0.1:{server.server_port}'
            with tempfile.TemporaryDirectory() as d:
                for route in ('watch','redirect'):
                    dest=Path(d)/(route+'.elite')
                    status=record(base+'/'+route,dest,time.time()+20,threading.Event(),reserve_bytes=0)
                    self.assertIn(status,('Partial','Completed'))
                    with zipfile.ZipFile(dest) as z:
                        self.assertIsNone(z.testzip())
                        self.assertEqual(z.read('media.ts')[0],0x47)
                dest=Path(d)/'catalog.elite'
                with self.assertRaises(ValueError):record(base+'/catalog',dest,time.time()+20,threading.Event(),reserve_bytes=0)
                self.assertFalse(dest.exists())
        finally:
            server.shutdown();server.server_close();worker.join()
