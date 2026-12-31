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
lib.import_playlist('Synthetic Upgrade Fixture',['#EXTINF:-1 group-title="News",Only local test','https://example.com/live/demo.ts'])
assert any(name=='Synthetic Upgrade Fixture' for _,name in lib.sources())
lib.close()
(Path(os.environ['RUNNER_TEMP'])/'elite-test-data-path.txt').write_text(str(db))
print('Synthetic library seeded; no provider requests.')
