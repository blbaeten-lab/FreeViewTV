import hashlib
import http.server
import sqlite3
import tempfile
import threading
import unittest
import urllib.request
from pathlib import Path
from core import Library

class Artwork505(unittest.TestCase):
    def test_existing_relative_logo_resolves_playlist_not_stream_origin(self):
        requests=[]
        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                requests.append(self.path)
                if self.path=='/provider/posters/film.png?sig=x%2By,c':
                    self.send_response(200);self.end_headers();self.wfile.write(b'synthetic image')
                else:self.send_response(404);self.end_headers()
            def log_message(self,*args):pass
        server=http.server.ThreadingHTTPServer(('127.0.0.1',0),Handler)
        thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
        try:
            origin=f'http://127.0.0.1:{server.server_port}'
            with tempfile.TemporaryDirectory() as tmp:
                path=Path(tmp)/'catalog.sqlite';lib=Library(path)
                lib.import_playlist('Old catalog',['#EXTINF:-1 group-title="Movies" tvg-logo="posters/film.png?sig=x%2By,c",Film','https://media.invalid/movie/test.mp4'],source_input=('url',origin+'/provider/get.php?username=secret&password=secret'))
                # Simulate the exact pre-505 stored value, keep favorites and resume untouched.
                media=lib.page('movies')[0][0]
                with lib.db:lib.db.execute('update media set logo=?,favorite=1,resume=12345 where id=?',('posters/film.png?sig=x%2By,c',media))
                lib.close()
                before=hashlib.sha256(path.read_bytes()).hexdigest()
                lib=Library(path);actual=lib.artwork([media])[media]
                self.assertEqual(actual,origin+'/provider/posters/film.png?sig=x%2By,c')
                self.assertEqual(urllib.request.urlopen(actual,timeout=2).read(),b'synthetic image')
                self.assertEqual(lib.db.execute('select id,logo,favorite,resume from media').fetchone(),(media,'posters/film.png?sig=x%2By,c',1,12345))
                lib.close()
                self.assertEqual(hashlib.sha256(path.read_bytes()).hexdigest(),before)
                self.assertEqual(requests,['/provider/posters/film.png?sig=x%2By,c'])
        finally:
            server.shutdown();server.server_close();thread.join()
    def test_redirect_base_and_unsafe_relative_values(self):
        with tempfile.TemporaryDirectory() as tmp:
            lib=Library(Path(tmp)/'catalog.sqlite')
            rows=[]
            for i,logo in enumerate(['poster.png?sig=a%2Bb,c','/root.png','//cdn.invalid/shared.png','https://cdn.invalid/exact.png?sig=1%2B2','javascript:alert(1)','https://u:p@cdn.invalid/private.png','?username=bad','https://cdn.invalid/image.png#f']):
                rows.extend([f'#EXTINF:-1 tvg-logo="{logo}" group-title="Movies",Film {i}',f'https://media.invalid/movie/{i}.mp4'])
            lib.import_playlist('Redirected',rows,source_input=('url','https://original.invalid/get.php?username=u&password=p'),artwork_base='https://redirect.invalid/nested/list.m3u?username=u&password=p')
            ids=[x[0] for x in lib.page('movies')];values=[lib.artwork(ids)[i] for i in ids]
            self.assertEqual(values,['https://redirect.invalid/nested/poster.png?sig=a%2Bb,c','https://redirect.invalid/root.png','https://cdn.invalid/shared.png','https://cdn.invalid/exact.png?sig=1%2B2','','','',''])
            self.assertEqual(lib.source_input(1),('url','https://original.invalid/get.php?username=u&password=p'))
            lib.import_playlist('Local',['#EXTINF:-1 tvg-logo="relative.png",Local','https://media.invalid/live/x'],source_input=('file',str(Path(tmp)/'file.m3u')))
            self.assertEqual(lib.artwork([lib.page('live')[0][0]])[lib.page('live')[0][0]],'')
            lib.close()

    def test_real_import_redirect_and_qt_artwork(self):
        import os
        os.environ.setdefault('QT_QPA_PLATFORM','offscreen')
        from PySide6.QtCore import QBuffer,QIODevice
        from PySide6.QtGui import QImage
        from PySide6.QtTest import QTest
        from PySide6.QtWidgets import QApplication
        from artwork import Artwork
        from main import ImportThread
        app=QApplication.instance() or QApplication([])
        image=QImage(7,9,QImage.Format.Format_RGB32);image.fill(0xff336699)
        buffer=QBuffer();buffer.open(QIODevice.OpenModeFlag.WriteOnly);self.assertTrue(image.save(buffer,'PNG'));png=bytes(buffer.data())
        paths=[]
        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                paths.append(self.path)
                if self.path=='/start?username=u&password=p':
                    self.send_response(302);self.send_header('Location','/nested/list.m3u?username=u&password=p');self.end_headers()
                elif self.path=='/nested/list.m3u?username=u&password=p':
                    data=b'#EXTM3U\n#EXTINF:-1 group-title="Movies" tvg-logo="poster.png?sig=x%2By,c",Film\nhttps://media.invalid/movie/1.mp4\n'
                    self.send_response(200);self.send_header('Content-Length',str(len(data)));self.end_headers();self.wfile.write(data)
                elif self.path=='/nested/poster.png?sig=x%2By,c':
                    self.send_response(200);self.send_header('Content-Type','image/png');self.send_header('Content-Length',str(len(png)));self.end_headers();self.wfile.write(png)
                else:self.send_response(404);self.end_headers()
            def log_message(self,*args):pass
        server=http.server.ThreadingHTTPServer(('127.0.0.1',0),Handler)
        thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
        try:
            with tempfile.TemporaryDirectory() as tmp:
                path=Path(tmp)/'catalog.sqlite';origin=f'http://127.0.0.1:{server.server_port}'
                job=ImportThread(path,'url',origin+'/start?username=u&password=p','Imported')
                done=[];failed=[];job.done.connect(done.append);job.failed.connect(failed.append);job.run()
                self.assertEqual((done,failed),([1],[]))
                lib=Library(path);ident=lib.page('movies')[0][0];logo=lib.artwork([ident])[ident];self.assertEqual(logo,origin+'/nested/poster.png?sig=x%2By,c');lib.close()
                artwork=Artwork();ready=[];artwork.ready.connect(lambda url,pix:ready.append((url,pix.width(),pix.height())))
                artwork.request([logo])
                for _ in range(120):
                    if ready:break
                    QTest.qWait(25)
                self.assertEqual(ready,[(logo,7,9)])
                self.assertEqual(paths,['/start?username=u&password=p','/nested/list.m3u?username=u&password=p','/nested/poster.png?sig=x%2By,c'])
                artwork.request([])
        finally:
            server.shutdown();server.server_close();thread.join()
