import os, sys
from pathlib import Path
from PySide6.QtCore import QCoreApplication,QStandardPaths
sys.path.insert(0,os.environ['ELITE_TEST_SOURCE'])
from core import Library
app=QCoreApplication([])
app.setApplicationName('Elite Vision')
app.setOrganizationName('Elite Vision')
folder=Path(QStandardPaths.writableLocation(QStandardPaths.StandardLocation.AppLocalDataLocation))
folder.mkdir(parents=True,exist_ok=True)
db=folder/'library.sqlite3'
lib=Library(str(db))
lib.import_playlist('Synthetic Upgrade Fixture',['#EXTINF:-1 group-title="News",Only local test','https://example.invalid/live/demo.ts','#EXTINF:-1 group-title="Movies" tvg-logo="posters/sample.png?sig=x%2By,c" description="A synthetic plot" cast="Ada Example" director="Cora Fiction",Synthetic relative artwork','https://streams.invalid/movie/demo.mp4'],source_input=('url','https://playlist.invalid/nested/get.php?username=synthetic&password=synthetic'))
ident=lib.page('movies')[0][0]
lib.favorite(ident);lib.save_resume(ident,12345)
assert lib.db.execute('select logo,favorite,resume from media where id=?',(ident,)).fetchone()==('posters/sample.png?sig=x%2By,c',1,12345)
assert lib.item(ident)[5]=='A synthetic plot', 'Old build should preserve synopsis without credits'
assert any(name=='Synthetic Upgrade Fixture' for _,name in lib.sources())
lib.close()
(Path(os.environ['RUNNER_TEMP'])/'elite-test-data-path.txt').write_text(str(db))
print('Synthetic library seeded; no provider requests.')
