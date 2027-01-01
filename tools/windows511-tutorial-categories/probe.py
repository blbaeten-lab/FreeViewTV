"""Native Windows 511 tutorial categories, actual Home entry point and Qt video selection."""
import sys,tempfile,shutil
from pathlib import Path
from unittest.mock import patch
from PySide6.QtWidgets import QApplication,QDialog,QListWidget,QPushButton
from PySide6.QtCore import QSettings,QTimer
from PySide6.QtMultimedia import QMediaPlayer
from main import Window,asset
from tutorial_catalog import LESSONS
app=QApplication([])
before='--baseline' in sys.argv
expected_categories=('All tutorials','Home','Live TV','Movies','TV Series','Playlists','Settings & help')
expected_files={
    'Home':('win_home.mp4','win_update.mp4'),
    'Live TV':('win_live.mp4','win_record.mp4','win_schedule.mp4'),
    'Movies':('win_watch_movies.mp4','win_movies.mp4','win_offline.mp4'),
    'TV Series':('win_watch_series.mp4','win_series.mp4','win_offline.mp4'),
    'Playlists':('win_playlists.mp4',),
    'Settings & help':('win_settings.mp4','win_update.mp4','win_offline.mp4','win_playlists.mp4'),
}
def rows(widget):return [widget.item(i).text() for i in range(widget.count())]
with tempfile.TemporaryDirectory() as d:
    QSettings.setDefaultFormat(QSettings.Format.IniFormat)
    for scope in (QSettings.Scope.UserScope,QSettings.Scope.SystemScope):QSettings.setPath(QSettings.Format.IniFormat,scope,d)
    QSettings('EliteVision','Offline').setValue('folder',str(Path(d)/'offline'))
    tutorials=Path(d)/'tutorials';tutorials.mkdir()
    # Existing approved synthetic smoke fixture only; do not generate or distribute recordings.
    fixture=Path(asset('smoke_video.mp4'));assert fixture.is_file() and fixture.stat().st_size>=1024
    for title,file in LESSONS:shutil.copyfile(fixture,tutorials/file)
    assert len(LESSONS)==12
    w=Window(str(Path(d)/'tutorial-test.db'));w.guide_deadline=float('inf');w.prefs.setValue('live_autoplay','Off');w.show();app.processEvents()
    def home_ok():
        assert list(w.home_buttons)==['live','movies','series','playlist','update','tutorials','offline']
        assert w.home_buttons['tutorials'].text()=='Tutorials' and w.home_buttons['tutorials'].isVisible()
        assert not any(button.text().strip()=='Tour' and button.isVisible() for button in w.home.findChildren(QPushButton))
    try:
        home_ok()
        w.lib.import_playlist('Synthetic tutorial fixture',['#EXTINF:-1 group-title="News",Synthetic Channel','http://127.0.0.1:1/live/sample.ts'])
        w.show_home();app.processEvents();assert w.lib.sources();home_ok()
        success=[];errors=[]
        timer=QTimer();timer.setInterval(50)
        def inspect():
            dialog=app.activeModalWidget()
            if not isinstance(dialog,QDialog):return
            try:
                rail=dialog.findChild(QListWidget,'categoryRail');assert rail is not None
                categories=dialog.findChild(QListWidget,'tutorialCategories511')
                assert rows(rail)==[title for title,_ in LESSONS]
                controls=[b.text() for b in dialog.findChildren(QPushButton)]
                assert {'Play','Pause','Restart','Back'}<=set(controls)
                player=dialog.findChild(QMediaPlayer);assert player is not None
                assert Path(player.source().toLocalFile()).name==LESSONS[0][1]
                if before:
                    assert categories is None,'Baseline unexpectedly already had categories'
                    print('BASELINE Windows511: all 12 videos available but only flat list; no category selector. Home has no Tour.',flush=True)
                else:
                    assert categories is not None and rows(categories)==list(expected_categories)
                    assert categories.currentRow()==0
                    found=set()
                    for i,category in enumerate(expected_categories):
                        categories.setCurrentRow(i);app.processEvents()
                        expected=[(title,file) for title,file in LESSONS if i==0 or file in expected_files[category]]
                        assert rows(rail)==[title for title,_ in expected],category
                        for j,(title,file) in enumerate(expected):
                            rail.setCurrentRow(j);app.processEvents()
                            assert Path(player.source().toLocalFile()).name==file,(category,title,player.source())
                            found.add(file)
                    categories.setCurrentRow(0);app.processEvents()
                    assert rows(rail)==[title for title,_ in LESSONS]
                    assert found=={file for _,file in LESSONS}
                    print('PASS Windows tutorial category parity: seven exact categories, all 12 original Windows video entries/selectable sources, controls and Home preserved before/after playlist',flush=True)
                success.append(True)
            except Exception as error:errors.append(error)
            finally:dialog.reject()
        def fixture_asset(name):
            if name=='tutorials':return str(tutorials)
            if name.startswith('tutorials/'):return str(tutorials/name.split('/',1)[1])
            return asset(name)
        timer.timeout.connect(inspect);timer.start()
        try:
            with patch('main.asset',side_effect=fixture_asset):
                w.home_buttons['tutorials'].click()
        finally:timer.stop()
        if errors:raise errors[0]
        assert success,'Actual Tutorials dialog did not open'
    finally:w.close();app.processEvents()
