"""Exercise actual 510 Update & Restart UI with isolated verified 511 fixture transport.
The 510 source is exact; frozen-process flag/executable are supplied in the test
harness only, and actual Windows handoff/installer/new packaged exe are untouched.
"""
import hashlib,io,json,os,sys,time
from pathlib import Path
archive=Path(sys.argv[1]).resolve()
old_exe=Path(sys.argv[2]).resolve()
evidence=Path(sys.argv[3]).resolve();evidence.mkdir(parents=True,exist_ok=True)
assert archive.name=='EliteVision-511-Windows-x64.zip' and old_exe.name=='EliteVision510.exe'
expected=sys.argv[4];assert hashlib.sha256(archive.read_bytes()).hexdigest()==expected
import main
from core import Library
from update_manifest import make_manifest,MANIFEST_URL
from update_policy import check_published_update
from update_transaction import download_and_prepare
from PySide6.QtWidgets import QApplication,QDialog,QLabel
from PySide6.QtCore import QTimer,QStandardPaths,QSettings
from PySide6.QtMultimedia import QMediaPlayer
app=QApplication([]);app.setApplicationName('Elite Vision');app.setOrganizationName('Elite Vision');app.setStyleSheet(main.STYLE)
folder=Path(QStandardPaths.writableLocation(QStandardPaths.StandardLocation.AppLocalDataLocation));folder.mkdir(parents=True,exist_ok=True)
db=folder/'library.sqlite3'
assert not db.exists(),'Disposable runner already has a live library; refuse to touch it'
lib=Library(db)
lib.import_playlist('Synthetic',io.StringIO('#EXTM3U\n#EXTINF:-1 group-title="Movies" description="Original synopsis",Fixture Movie\nhttps://example.invalid/movie/fixture.mp4\n#EXTINF:-1 group-title="Series",Fixture Series S01E01\nhttps://example.invalid/series/fixture.mp4\n'))
ident=lib.page('movies')[0][0];lib.favorite(ident);lib.save_resume(ident,12345)
source=lib.sources()[0][0];lib.close()
offline_dir=folder/'offline-fixture';offline_dir.mkdir();QSettings('EliteVision','Offline').setValue('folder',str(offline_dir))
offline=offline_dir/'offline-test.marker';offline.write_bytes(b'Elite Vision synthetic preserved offline marker')
(evidence/'fixture.json').write_text(json.dumps({'db':str(db),'source':source,'movieId':ident,'offline':str(offline)}))
manifest=make_manifest(511)
requests=[]
def log(msg):
 with (evidence/'driver.log').open('a',encoding='utf-8') as f:f.write(str(msg)+'\n')
class Response:
 def __init__(self,payload,header_size=None):
  self.data=payload if hasattr(payload,'read') else io.BytesIO(payload)
  self.headers={'Content-Length':str(header_size if header_size is not None else len(payload))}
  self.status=200
 def read(self,n=-1):return self.data.read(n)
 def read1(self,n=-1):return self.data.read(n)
 def __enter__(self):return self
 def __exit__(self,*_):self.data.close()
def fixture(request,timeout=15):
 url=request.full_url;requests.append(url);log('Fixture request: '+url)
 if url==MANIFEST_URL:return Response(json.dumps(manifest).encode())
 if url==manifest['checksum']:return Response((expected+'  '+archive.name+'\n').encode())
 if url==manifest['archive']:return Response(archive.open('rb'),archive.stat().st_size)
 raise AssertionError('Unexpected transport URL')
main.check_published_update=lambda *,cancel:check_published_update(manifest_opener=fixture,cancel=cancel)
main.download_and_prepare=lambda version,destination,cancel,progress,stage:download_and_prepare(version,destination,cancel,progress,opener=fixture,stage=stage)
w=main.Window(str(db),startup_section='home')
w.prefs.setValue('live_autoplay','Off');w.guide_deadline=float('inf');w.show();app.processEvents()
# Simulate only the old frozen process location in the source driver so real
# production launch_installer takes its native executable branch.
sys.frozen=True;sys.executable=str(old_exe)
log('Clicked exact 510 home Update & Restart')
w.home_buttons['update'].click()
deadline=time.monotonic()+180
def observe():
 for dialog in QApplication.topLevelWidgets():
  if isinstance(dialog,QDialog) and dialog.isVisible() and dialog.objectName()=='eliteUpdatePanel435':
   log('Unexpected update dialog: '+repr([x.text() for x in dialog.findChildren(QLabel)]));app.exit(3);return
 if time.monotonic()>deadline:
  log('Driver deadline exceeded');app.exit(4)
timer=QTimer();timer.setInterval(200);timer.timeout.connect(observe);timer.start()
status=app.exec()
log('Source update UI closed status '+str(status))
assert status==0
assert requests==[MANIFEST_URL,manifest['checksum'],manifest['archive']],requests
(evidence/'driver-done.txt').write_text('Actual 510 Update & Restart UI completed manifest, checksum, archive download and handed off after visible installer panel.')
