import tempfile,time,io,sys,os
from pathlib import Path
os.environ['QT_QPA_PLATFORM']='offscreen'
from PySide6.QtWidgets import QApplication,QDialog,QLabel
from PySide6.QtCore import QSettings,QTimer
from main import Window
from core import Library
app=QApplication([])
with tempfile.TemporaryDirectory() as d:
    QSettings.setDefaultFormat(QSettings.Format.IniFormat)
    for scope in (QSettings.Scope.UserScope,QSettings.Scope.SystemScope):QSettings.setPath(QSettings.Format.IniFormat,scope,d)
    QSettings('EliteVision','Offline').setValue('folder',str(Path(d)/'offline'))
    db=str(Path(d)/'synthetic.db')
    lib=Library(db)
    lib.import_playlist('Synthetic',io.StringIO('#EXTM3U\n#EXTINF:-1 group-title="Movies" description="A synthetic plot" cast="Ada Example, Ben Sample" director="Cora Fiction",Fixture Movie\nhttps://example.test/movie/fixture.mp4\n#EXTINF:-1 group-title="Movies",Other Movie\nhttps://example.test/movie/other.mp4\n'))
    lib.close()
    w=Window(db);w.guide_deadline=float('inf');w.prefs.setValue('live_autoplay','Off');w.show();app.processEvents()
    try:
        w.section('movies');deadline=time.monotonic()+10
        while w.catalog_loading and time.monotonic()<deadline:app.processEvents();time.sleep(.01)
        assert not w.catalog_loading
        w.posters.setCurrentRow(next(i for i,r in enumerate(w.rows) if r[1]=='Fixture Movie'));app.processEvents()
        expected='A synthetic plot\n\nCast: Ada Example, Ben Sample\nDirector: Cora Fiction'
        summary=w.catalog_description.text()
        dialogs=[]
        def inspect():
            dialog=app.activeModalWidget()
            if isinstance(dialog,QDialog):
                dialogs.extend(x.text() for x in dialog.findChildren(QLabel));dialog.reject()
        timer=QTimer();timer.setInterval(50);timer.timeout.connect(inspect);timer.start()
        try:w.details()
        finally:timer.stop()
        print('Actual catalog label:',repr(summary),'Modal matches:',expected in dialogs,flush=True)
        assert summary==expected and expected in dialogs, 'Credits not shown in actual catalog/detail UI'
        w.posters.setCurrentRow(next(i for i,r in enumerate(w.rows) if r[1]=='Other Movie'));app.processEvents()
        assert 'Cast:' not in w.catalog_description.text() and 'Director:' not in w.catalog_description.text()
        print('PASS actual catalog and modal display, no cross-title credits',flush=True)
    finally:w.close();app.processEvents()
