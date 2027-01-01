import tempfile,time,io,os
from pathlib import Path
os.environ['QT_QPA_PLATFORM']='offscreen'
from PySide6.QtWidgets import QApplication,QDialog,QLabel,QComboBox
from PySide6.QtCore import QSettings,QTimer
from main import Window
from core import Library
from test_series_credits511 import playlist
app=QApplication([])
with tempfile.TemporaryDirectory() as d:
    QSettings.setDefaultFormat(QSettings.Format.IniFormat)
    for scope in (QSettings.Scope.UserScope,QSettings.Scope.SystemScope):QSettings.setPath(QSettings.Format.IniFormat,scope,d)
    QSettings('EliteVision','Offline').setValue('folder',str(Path(d)/'offline'))
    db=str(Path(d)/'synthetic.db')
    lib=Library(db)
    lib.import_playlist('Synthetic',playlist('series-cast="Show Actor" cast="Episode One"','cast="Episode Two"'))
    lib.close()
    w=Window(db);w.guide_deadline=float('inf');w.prefs.setValue('live_autoplay','Off');w.show();app.processEvents()
    try:
        w.section('series');deadline=time.monotonic()+10
        while w.catalog_loading and time.monotonic()<deadline:app.processEvents();time.sleep(.01)
        assert not w.catalog_loading
        first=next(r for r in w.rows if 'S01E01' in r[1])
        second=next(r for r in w.rows if 'S01E02' in r[1])
        w.posters.setCurrentRow(w.rows.index(first));app.processEvents()
        expect_one='First plot\n\nCast: Show Actor\nEpisode cast: Episode One'
        expect_two='Second plot\n\nEpisode cast: Episode Two'
        assert w.catalog_description.text()==expect_one,'Missing credits in actual catalog'
        result=[];errors=[]
        def inspect():
            dialog=app.activeModalWidget()
            if not isinstance(dialog,QDialog):return
            try:
                labels=lambda:[x.text() for x in dialog.findChildren(QLabel)]
                assert expect_one in labels(),'Missing initial episode credits in modal'
                episode=next(x for x in dialog.findChildren(QComboBox) if any('Fixture Series S01E02' in x.itemText(i) for i in range(x.count())))
                episode.setCurrentIndex(episode.findData(second[0]));app.processEvents()
                assert expect_two in labels(),'Selected episode lacks correct credits'
                assert expect_one not in labels(),'Prior episode credits stale'
                result.append(True)
            except Exception as e:errors.append(e)
            finally:dialog.reject()
        timer=QTimer();timer.setInterval(50);timer.timeout.connect(inspect);timer.start()
        try:w.details()
        finally:timer.stop()
        if errors:raise errors[0]
        assert result,'Actual modal did not open'
        w.posters.setCurrentRow(w.rows.index(second));app.processEvents()
        assert w.catalog_description.text()==expect_two
        print('PASS actual Windows catalog and series modal selection, show vs episode credits and no stale metadata',flush=True)
    finally:w.close();app.processEvents()
