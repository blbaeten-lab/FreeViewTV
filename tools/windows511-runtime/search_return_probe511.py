"""Exact Windows511 real Qt search -> title details -> local playback -> Back regression."""
import tempfile,time
from pathlib import Path
from PySide6.QtWidgets import QApplication,QDialog,QDialogButtonBox
from PySide6.QtCore import QSettings,QTimer,QUrl,Qt
from PySide6.QtMultimedia import QMediaPlayer
from PySide6.QtTest import QTest
from main import Window,asset
from core import Library
app=QApplication([])
def wait_for(predicate,description,seconds=15):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        app.processEvents()
        if predicate():return
        QTest.qWait(20)
    raise AssertionError(description)
with tempfile.TemporaryDirectory() as d:
    QSettings.setDefaultFormat(QSettings.Format.IniFormat)
    for scope in (QSettings.Scope.UserScope,QSettings.Scope.SystemScope):
        QSettings.setPath(QSettings.Format.IniFormat,scope,d)
    QSettings('EliteVision','Offline').setValue('folder',str(Path(d)/'offline'))
    db=str(Path(d)/'search-return.db')
    source=QUrl.fromLocalFile(asset('smoke_video.mp4')).toString()
    fixture=[
        ('Movies','Needle Movie One','http://127.0.0.1:1/movie/one.mp4'),
        ('Movies','Needle Movie Two','http://127.0.0.1:1/movie/two.mp4'),
        ('Movies','Unrelated Movie','http://127.0.0.1:1/movie/other.mp4'),
        ('Series','Needle Show S01E01','http://127.0.0.1:1/series/one'),
        ('Series','Needle Show S01E02','http://127.0.0.1:1/series/two'),
        ('Series','Unrelated Show S01E01','http://127.0.0.1:1/series/other')]
    lines=[]
    for group,name,url in fixture:lines.extend([f'#EXTINF:-1 group-title="{group}",{name}',url])
    lib=Library(db);lib.import_playlist('Synthetic search',lines);lib.close()
    w=Window(db);w.guide_deadline=float('inf');w.prefs.setValue('live_autoplay','Off')
    w.audio.setMuted(True);w.show();app.processEvents()
    frames=[]
    w.video.videoSink().videoFrameChanged.connect(lambda frame:frames.append((frame.width(),frame.height())) if frame.isValid() else None)
    try:
        for kind,query in [('movies','Needle Movie'),('series','Needle Show')]:
            w.section(kind);wait_for(lambda:not w.catalog_loading,'catalog load timeout')
            assert len(w.rows)==3,(kind,'all titles',w.rows)
            w.activateWindow();w.search.setFocus();QTest.keyClicks(w.search,query)
            wait_for(lambda:not w.search_timer.isActive() and len(w.rows)==2 and w.loaded_filter==w.filter_key(),kind+' search did not filter')
            results=tuple((r[0],r[1]) for r in w.rows)
            assert all(query in name for _,name in results)
            w.posters.setCurrentRow(1);selected=w.selected()[0];app.processEvents()
            assert selected==results[1][0]
            def open_detail(accept):
                seen=[];errors=[]
                timer=QTimer();timer.setInterval(50)
                def inspect():
                    dialog=app.activeModalWidget()
                    if not isinstance(dialog,QDialog):return
                    try:
                        assert query in dialog.windowTitle()
                        buttons=dialog.findChildren(QDialogButtonBox);assert len(buttons)==1
                        b=buttons[0].button(QDialogButtonBox.StandardButton.Ok if accept else QDialogButtonBox.StandardButton.Cancel)
                        assert b.isVisible() and b.isEnabled()
                        assert (b.text()!='Back to titles') if accept else b.text()=='Back to titles'
                        seen.append(True);QTest.mouseClick(b,Qt.MouseButton.LeftButton)
                    except Exception as error:
                        errors.append(error);dialog.reject()
                timer.timeout.connect(inspect);timer.start()
                try:w.details()
                finally:timer.stop()
                if errors:raise errors[0]
                assert seen,kind+' actual detail modal missing'
            def assert_return():
                app.processEvents()
                assert w.kind==kind and w.item is None
                assert w.search.isVisible() and w.search.isEnabled() and w.browse_panel.isVisible() and w.posters.isVisible(),kind+' missing search or browse'
                assert w.search.text()==query and tuple((r[0],r[1]) for r in w.rows)==results,kind+' search/results lost'
                assert w.selected()[0]==selected,kind+' selection lost'
            open_detail(False);assert_return()
            original_url=w.lib.item(selected)[3]
            w.lib.db.execute('UPDATE media SET url=? WHERE id=?',(source,selected));w.lib.db.commit()
            frames.clear();open_detail(True)
            wait_for(lambda:w.player.error()!=QMediaPlayer.Error.NoError or (frames and w.player.position()>=250),kind+' actual video decode timed out')
            assert w.player.error()==QMediaPlayer.Error.NoError,w.player.errorString()
            assert frames and w.player.position()>=250 and w.requested and w.item[0]==selected
            assert w.back_button.isVisible() and w.preview.isVisible() and w.search.isHidden()
            QTest.mouseClick(w.back_button,Qt.MouseButton.LeftButton)
            wait_for(lambda:w.item is None and w.search.isVisible(),kind+' Back did not return to search')
            assert_return()
            w.lib.db.execute('UPDATE media SET url=? WHERE id=?',(original_url,selected));w.lib.db.commit()
            w.activateWindow();app.processEvents();QTest.mouseClick(w.search,Qt.MouseButton.LeftButton);app.processEvents()
            assert w.search.hasFocus(),kind+' search not reachable by mouse/focus'
            QTest.keyClick(w.search,Qt.Key.Key_End);QTest.keyClicks(w.search,' impossible')
            wait_for(lambda:not w.search_timer.isActive() and len(w.rows)==0,kind+' restored search not operable')
            print('PASS '+kind+': real modal cancel, filtered selection, actual video frame and position, Back restored query/results/selection and editable search',flush=True)
    finally:w.close();app.processEvents()
print('PASS Windows511 movie and series search/detail/playback/Back parity',flush=True)
