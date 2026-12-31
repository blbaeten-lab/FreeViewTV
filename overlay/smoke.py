import tempfile
from pathlib import Path
from PySide6.QtWidgets import QApplication

def run_smoke(Window, STYLE, asset):
    import os
    print("Creating Qt application", flush=True)
    app=QApplication([])
    app.setApplicationName('Elite Vision');app.setOrganizationName('Elite Vision');app.setStyleSheet(STYLE)
    capture_folder=os.environ.get('ELITE_SMOKE_SCREENSHOTS')
    def measurement(name, elapsed):
        if capture_folder:
            folder=Path(capture_folder);folder.mkdir(parents=True,exist_ok=True)
            with (folder/'playback-timings.txt').open('a',encoding='utf-8') as log:log.write(f'{name}: {elapsed:.3f} seconds\n')
    def capture(window,name):
        if capture_folder:
            folder=Path(capture_folder);folder.mkdir(parents=True,exist_ok=True)
            app.processEvents()
            assert window.grab().save(str(folder/(name+'.png'))), 'Visual capture failed' 
    from core import Library
    with tempfile.TemporaryDirectory() as d:
        from PySide6.QtCore import QLockFile, QSettings
        # Smoke tests must never modify a real customer's offline/DVR settings.
        QSettings.setDefaultFormat(QSettings.Format.IniFormat)
        QSettings.setPath(QSettings.Format.IniFormat,QSettings.Scope.UserScope,d)
        QSettings.setPath(QSettings.Format.IniFormat,QSettings.Scope.SystemScope,d)
        QSettings('EliteVision','Offline').setValue('folder',str(Path(d)/'offline'))
        lock=QLockFile(str(Path(d)/'desktop.lock'));lock.setStaleLockTime(0)
        other=QLockFile(str(Path(d)/'desktop.lock'));other.setStaleLockTime(0)
        assert lock.tryLock(0) and not other.tryLock(0), 'Concurrent library lock failed'
        lock.unlock();assert other.tryLock(0);other.unlock()
        db=str(Path(d)/'smoke.sqlite3')
        lib=Library(db);lib.import_playlist('Synthetic',['#EXTINF:-1 group-title="News",Demo Channel','https://example.com/live/demo.ts','#EXTINF:-1 group-title="Movies",Demo Movie','https://example.com/movie/demo.mp4','#EXTINF:-1 group-title="Series",Demo Show S01E02','https://example.com/series/2','#EXTINF:-1 group-title="Series",Demo Show S01E01','https://example.com/series/1']);lib.close()
        def enter(kind):
            import time
            w.section(kind);deadline=time.monotonic()+15
            while w.catalog_loading and time.monotonic()<deadline:app.processEvents();time.sleep(.01)
            assert not w.catalog_loading,'Catalog entry timed out'
        w=Window(db)
        try:
            w.guide_deadline=float('inf');from PySide6.QtWidgets import QPushButton;assert isinstance(w.guide_back,QPushButton);w.prefs.setValue('live_autoplay','Off');w.show();app.processEvents();assert w.kind=='home';assert w.topbar.isHidden();assert all(b.objectName()=='homeNav' and not b.icon().isNull() for b in w.home_buttons.values());capture(w,'01-home');assert list(w.home_buttons)==['live','movies','series','playlist','update','tutorials','offline'];assert list(w.home_tabs)==['home','live','movies','series'];assert w.home_tabs['home'].isChecked();assert all(b.isHidden() for b in w.home_tabs.values());assert w.home_settings_button.isHidden();assert w.home_view_button.isHidden();w.section('live');from PySide6.QtCore import Qt;assert w.split.orientation()==Qt.Orientation.Vertical and w.split.indexOf(w.preview)==0;assert w.stage_layout.indexOf(w.video)==0;app.processEvents();assert w.video.width()<=round(w.preview.height()*16/9) and w.preview.height()<=176, 'Live preview exceeds height budget';assert w.guide_scroll.viewport().height()>=w.guide.header+5*w.guide.row_height, 'Live guide has fewer than five visible rows';w.resize(1050,650);app.processEvents();assert w.preview.height()<=190 and w.guide_scroll.viewport().height()>=w.guide.header+3*w.guide.row_height, 'Compact live layout failed';w.resize(1450,850);app.processEvents();assert w.category_rail.isVisible();assert w.seek.isHidden();assert w.category_rail.width()==180;w.toggle_categories();assert w.category_rail.isHidden();w.toggle_categories();assert w.category_rail.isVisible();assert w.category_rail.item(0).text()=='All Channels';assert len(w.rows)==1;assert [w.topbar.layout().itemAt(i).widget() for i in range(8)]==[w.nav['home'],w.settings_button,w.nav['live'],w.nav['movies'],w.nav['series'],w.view_button,w.search,w.clock];assert w.nav['home'].text()=='Home' and w.exit_button.text()=='Close App' and w.cancel_button.isHidden();capture(w,'02-live-guide');w.search.setText('not a movie');w.favs.setChecked(True);enter('movies');assert not w.search.text() and not w.favs.isChecked();assert len(w.rows)==1 and w.posters.count()==1 and w.table.rowCount()==0;assert w.preview.isHidden() and w.catalog_info.isVisible();assert w.catalog_title.text()=='Demo Movie';capture(w,'03-movies');assert w.category_rail.item(0).text()=='All Titles';w.posters.setCurrentRow(0);assert w.selected()[1]=='Demo Movie';w.item=w.lib.item(w.selected()[0]);w.sync_player_layout();assert w.preview.isVisible() and w.browse_panel.isHidden() and w.back_button.isVisible() and not w.catalog_info.isVisible();w.item=None;w.sync_player_layout();assert w.preview.isHidden() and w.browse_panel.isVisible();enter('series');assert len(w.rows)==2 and w.posters.count()==2;capture(w,'04-series');w.posters.setCurrentRow(0);assert [x[1] for x in w.lib.episodes(w.selected()[0])]==[1,2];w.section('home');assert w.selected() is None;w.prefs.setValue('theme','Midnight');w.prefs.setValue('poster_size','Large');w.apply_preferences();assert w.posters.iconSize().width()==146;w.prefs.setValue('live_view','Channel list');w.section('live');assert w.table.isVisible() and w.guide_scroll.isHidden();assert w.selected()[1]=='Demo Channel';assert w.multi_button.isHidden() and w.page_controls.isHidden() and w.guide_controls.isHidden() and w.live_actions.isVisible();from multiscreen import MultiScreen
            m=MultiScreen([(1,'live','One','https://example.com/1',0,''),(2,'live','Two','https://example.com/2',0,'')],50,w);m.select(1);assert m.tiles[0].audio.isMuted() and not m.tiles[1].audio.isMuted();assert not m.started;assert m.tiles[1].name.text()=='Audio on';assert m.tiles[0].play_button.text()=='Pause';assert not m.tiles[0].initialized; m.shutdown();m.deleteLater();
            # The update overlay must not reflow the page.
            for section in ('home','live','movies','series'):
                enter(section);app.processEvents();before=w.stack.geometry()
                w.update_activity('Downloading and checking update… 42.0 MiB');app.processEvents()
                assert w.update_strip.isVisible() and w.stack.geometry()==before, 'Update overlay moved page'
                assert w.centralWidget().rect().contains(w.update_strip.geometry()), 'Update overlay outside window'
                w.update_activity('Update ready. Restart after playback, dialogs or other work finish.');app.processEvents()
                assert w.stack.geometry()==before, 'Update message moved page'
                w.clear_update_activity();app.processEvents();assert w.stack.geometry()==before and w.update_strip.isHidden()
            w.section('live');app.processEvents()
            # Existing channel selection must be available during a background import.
            before=w.stack.geometry();original_panel=w.update_panel;generation=w.generation
            w.job=object()  # Simulate an active import without network or writes.
            try:
                w.import_activity('Refreshing TV guide…');app.processEvents()
                assert w.import_strip.isVisible() and w.stack.geometry()==before, 'Import indicator moved page'
                w.update_panel=lambda *args:'2'
                w.multiscreen();assert w.multi_selection is not None and w.guide.picking, 'Import blocked guide selection'
                assert w.generation==generation, 'Entering selection restarted playback'
                w.pick_multi_channel(0);assert len(w.multi_selection.ids)==1 and not w.multi_start.isEnabled();w.clear_multi_selection();assert not w.multi_selection.ids;w.pick_multi_channel(0);assert len(w.multi_selection.ids)==1
                w.cancel_multiscreen();assert w.multi_selection is None and not w.guide.picking
            finally:
                w.job=None;w.update_panel=original_panel;w.cancel_multiscreen();w.import_strip.hide();w.cancel_button.hide()
            app.processEvents();assert w.stack.geometry()==before, 'Import indicator changed page geometry'
            # Inspect real modal dialogs without requiring manual interaction on the runner.
            from PySide6.QtCore import QTimer
            from PySide6.QtWidgets import QDialog, QListWidget, QLabel, QDialogButtonBox
            def inspect_dialog(action, name, verify):
                errors=[];seen=[]
                def inspect():
                    dialog=app.activeModalWidget()
                    if not isinstance(dialog,QDialog):return
                    timer.stop()
                    try:
                        verify(dialog);capture(dialog,name);seen.append(True)
                    except Exception as exc:errors.append(exc)
                    finally:dialog.reject()
                timer=QTimer();timer.setInterval(100);timer.timeout.connect(inspect);timer.start()
                try:action()
                finally:timer.stop()
                if errors:raise errors[0]
                assert seen, 'Dialog not inspected: '+name
            def verify_settings(dialog):
                assert dialog.windowTitle()=='Live TV Settings'
                rails=dialog.findChildren(QListWidget)
                rail=next(rail for rail in rails if 'TV Guide' in [rail.item(i).text() for i in range(rail.count())])
                assert [rail.item(i).text() for i in range(rail.count())]==['TV Guide','Channels','Playback','Diagnostics','Personalization','Playlists','Personal Media','Elite Ambient','Network','Help & Maintenance','App Update'];rail.setCurrentRow(0);app.processEvents()
                assert {'Refresh Guide','EPG diagnostics','Return to Current Time'} <= {b.text() for b in dialog.findChildren(QPushButton) if b.isVisible()}, 'Missing visible TV Guide actions'
                from update_flow import UPDATE_ACTION_LABEL
                rail.setCurrentRow(rail.count()-1);app.processEvents()
                assert sum(b.isVisible() and b.text()==UPDATE_ACTION_LABEL for b in dialog.findChildren(QPushButton))==1, 'Missing or duplicate update tutorial target'
                from attribution_payload import verify_notice_folder
                from PySide6.QtWidgets import QPlainTextEdit
                manifest=verify_notice_folder(asset('attribution'))
                help_row=next(i for i in range(rail.count()) if rail.item(i).text()=='Help & Maintenance')
                rail.setCurrentRow(help_row);app.processEvents()
                buttons=[b for b in dialog.findChildren(QPushButton) if b.isVisible() and b.text()=='Third-party notices']
                assert len(buttons)==1,'Notice entry missing from Help & Maintenance'
                nested=[];errors=[]
                def read_notice():
                    child=app.activeModalWidget()
                    try:
                        assert isinstance(child,QDialog) and child.windowTitle()=='Third-party notices — validation'
                        listing=child.findChild(QListWidget,'attributionList');text=child.findChild(QPlainTextEdit,'attributionText')
                        assert listing.count()==len(manifest['entries']) and text.isReadOnly()
                        for i in range(listing.count()):
                            listing.setCurrentRow(i);app.processEvents()
                            entry=manifest['entries'][i]
                            expected=(Path(asset('attribution'))/entry['path']).read_bytes().decode('utf-8',errors='replace').replace('\r\n','\n').replace('\r','\n')
                            assert text.toPlainText()==expected,'Displayed notice differs: '+entry['path']
                        nested.append(True)
                    except Exception as exc:errors.append(exc)
                    finally:
                        if isinstance(child,QDialog):child.reject()
                QTimer.singleShot(100,read_notice)
                buttons[0].click()
                if errors:raise errors[0]
                assert nested,'Notice dialog not opened'
                print('Private notice attribution: actual Settings UI and '+str(len(manifest['entries']))+' complete verified texts displayed.',flush=True)
                rail.setCurrentRow(0);app.processEvents()
            from update_flow import UPDATE_ACTION_LABEL
            assert w.home_buttons['update'].text()==UPDATE_ACTION_LABEL
            inspect_dialog(w.settings,'06-settings',verify_settings)
            def verify_detail(dialog):
                assert any(label.text()=='Demo Movie' for label in dialog.findChildren(QLabel))
                assert any(box.button(QDialogButtonBox.StandardButton.Ok).isEnabled() for box in dialog.findChildren(QDialogButtonBox))
            enter('movies');w.posters.setCurrentRow(0)
            inspect_dialog(w.details,'07-movie-details',verify_detail)
            enter('series');w.posters.setCurrentRow(0)
            inspect_dialog(w.details,'08-series-details',lambda dialog: None)
            w.section('live')
            print('Check unchanged search preserves selection', flush=True)
            before=w.loaded_filter;w.commit_search();assert w.loaded_filter==before
            print('Reload a populated catalog', flush=True)
            # Reload a populated catalog without losing the selected category or stream.
            w.category_rail.setCurrentRow(1);app.processEvents();assert w.groups.currentData()=='News'
            selected=w.selected()[0];w.reload_catalog();app.processEvents()
            assert w.groups.currentData()=='News' and w.category_rail.currentRow()==1 and w.selected()[0]==selected
            w.nav['live'].click();assert w.nav['live'].isChecked() and w.groups.currentData()=='News' and w.selected()[0]==selected, 'Repeated section navigation reset category'
            print('Decode an original local PCM', flush=True)
            # Decode an original local PCM fixture without relying on a provider or Internet.
            import wave,time
            from PySide6.QtCore import QUrl
            from PySide6.QtMultimedia import QMediaPlayer
            fixture=Path(d)/"sample.wav"
            with wave.open(str(fixture),"wb") as f:
                f.setparams((1,2,16000,0,"NONE","not compressed"));f.writeframes(b"\0\0"*48000)
            w.audio.setMuted(True);w.player.setSource(QUrl.fromLocalFile(str(fixture)));w.player.play()
            deadline=time.monotonic()+12
            while time.monotonic()<deadline and w.player.position()<250 and w.player.error()==QMediaPlayer.Error.NoError:
                app.processEvents();time.sleep(.02)
            assert w.player.error()==QMediaPlayer.Error.NoError, w.player.errorString()
            assert w.player.position()>=250, "Embedded local media did not advance"
            print('Confirm actual video frames', flush=True)
            # Confirm actual video frames are decoded by the embedded backend.
            frames=[]
            sink=w.video.videoSink()
            def frame_received(frame):
                if frame.isValid():frames.append((frame.width(),frame.height()))
            sink.videoFrameChanged.connect(frame_received)
            w.player.stop();w.player.setSource(QUrl.fromLocalFile(asset('smoke_video.mp4')));w.player.play()
            deadline=time.monotonic()+15
            while time.monotonic()<deadline and not frames and w.player.error()==QMediaPlayer.Error.NoError:
                app.processEvents();time.sleep(.02)
            assert frames and frames[0]==(160,96), "Embedded video decoder did not deliver the expected frame"
            print('Exercise the actual application playback', flush=True)
            # Exercise the actual application playback path with a local test-only source.
            w.player.stop();w.player.setSource(QUrl());enter('movies')
            ident=w.rows[0][0]
            w.lib.db.execute('UPDATE media SET url=? WHERE id=?',(QUrl.fromLocalFile(asset('smoke_video.mp4')).toString(),ident));w.lib.db.commit()
            frames.clear();w.play_id(ident)
            deadline=time.monotonic()+12
            while time.monotonic()<deadline and (not frames or w.player.position()<300) and w.player.error()==QMediaPlayer.Error.NoError:
                app.processEvents();time.sleep(.02)
            assert frames and w.player.position()>=300 and w.requested, 'Application playback path failed'
            assert w.preview.isVisible() and w.browse_panel.isHidden()
            source=w.player.source();token=w.generation;w.fullscreen();app.processEvents();w.show_full_controls();app.processEvents();assert w.video.isFullScreen() and w.full_controls.isVisible();assert w.full_back.text()=='Back to player';w.exit_fullscreen();app.processEvents();assert not w.video.isFullScreen() and not w.full_controls.isVisible() and w.player.source()==source and w.generation==token
            w.toggle();app.processEvents();assert not w.requested and w.lib.item(ident)[4]>0, 'Pause checkpoint missing'
            w.toggle();w.pending=True;w.resume=750;token=w.generation;w.toggle();app.processEvents()
            assert not w.requested and not w.pending and w.generation>token and w.player.source().isEmpty(), 'Paused recovery was not cancelled'
            assert w.resume>=750 and w.lib.item(ident)[4]>=750, 'Recovery checkpoint lost'
            w.stop();app.processEvents();assert w.item is None and w.browse_panel.isVisible() and w.player.source().isEmpty(), 'Stop did not release playback'
            print('Exercise HTTP delivery', flush=True)
            # Exercise HTTP delivery through the actual application player, not just local files.
            import functools, http.server, threading
            handler=functools.partial(http.server.SimpleHTTPRequestHandler,directory=str(Path(asset('smoke_video.mp4')).parent))
            server=http.server.ThreadingHTTPServer(('127.0.0.1',0),handler)
            thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
            try:
                url=f'http://127.0.0.1:{server.server_port}/smoke_video.mp4'
                w.lib.db.execute('UPDATE media SET url=? WHERE id=?',(url,ident));w.lib.db.commit()
                frames.clear();w.play_id(ident)
                deadline=time.monotonic()+15
                while time.monotonic()<deadline and (not frames or w.player.position()<300) and w.player.error()==QMediaPlayer.Error.NoError:
                    app.processEvents();time.sleep(.02)
                assert frames and w.player.position()>=300, 'HTTP video playback failed'
                print('Two independent channel manifests', flush=True)
                # Two independent channel manifests served over loopback.
                w.stop();w.section('live')
                base=f'http://127.0.0.1:{server.server_port}/smoke_hls'
                w.lib.import_playlist('HLS fixture',['#EXTINF:-1 group-title="HLS",Fixture One',base+'/one.m3u8','#EXTINF:-1 group-title="HLS",Fixture Two',base+'/two.m3u8'])
                w.reload_catalog();w.category_rail.setCurrentRow(w.groups.findData('HLS'));app.processEvents()
                ids=[r[0] for r in w.rows];assert len(ids)==2, 'HLS fixture import failed'
                def verify_channel(ident,action):
                    frames.clear();started=time.monotonic();action();deadline=started+15
                    while time.monotonic()<deadline and (not frames or w.player.position()<250) and w.player.error()==QMediaPlayer.Error.NoError:
                        app.processEvents();time.sleep(.02)
                    assert w.item and w.item[0]==ident and frames and w.player.position()>=250, 'HLS channel failed to progress: '+w.player.errorString()
                    assert w.player.source()==QUrl(w.lib.item(ident)[3]), 'HLS source mismatch'
                    measurement('HLS channel '+str(ident)+' to frame and 250ms progress',time.monotonic()-started)
                verify_channel(ids[0],lambda:w.play_id(ids[0]))
                verify_channel(ids[1],lambda:w.play_id(ids[1]))
                verify_channel(ids[0],w.previous_channel)
                from PySide6.QtTest import QTest
                source=w.player.source();generation=w.generation
                QTest.mouseClick(w.video,Qt.MouseButton.LeftButton);app.processEvents();assert w.video.isFullScreen()
                QTest.mouseClick(w.video,Qt.MouseButton.LeftButton);app.processEvents()
                assert w.video.isFullScreen(), 'Click should reveal controls, not exit fullscreen'
                assert w.full_controls is not None and w.full_controls.isVisible(), 'Fullscreen controls missing'
                assert w.full_back.text()=='TV Guide' and w.full_pause.isEnabled(), 'Guide or playback control missing'
                assert w.player.source()==source and w.generation==generation, 'Revealing controls restarted playback'
                capture(w.full_controls,'09-fullscreen-controls')
                QTest.mouseClick(w.full_back,Qt.MouseButton.LeftButton);app.processEvents()
                assert not w.video.isFullScreen() and not w.full_controls.isVisible(), 'TV Guide did not exit fullscreen'
                assert w.player.source()==source and w.generation==generation, 'Returning to guide restarted playback' 
                w.stop()
                m=MultiScreen([w.lib.item(i) for i in ids],0,w);tile_frames=[False,False]
                def mark(index,frame):
                    if frame.isValid():tile_frames[index]=True
                for index,tile in enumerate(m.tiles):
                    tile.audio.setMuted(True)
                    tile.video.videoSink().videoFrameChanged.connect(lambda frame,index=index:mark(index,frame))
                try:
                    started=time.monotonic();m.show();assert m.started;deadline=started+20
                    while time.monotonic()<deadline and not all(tile_frames):
                        app.processEvents();time.sleep(.02)
                    assert all(tile_frames),'Multiscreen failed to decode both HLS feeds'
                    measurement('Two HLS tiles to first frames',time.monotonic()-started)
                    capture(m,'05-multiscreen');m.select(1);assert m.tiles[0].audio.isMuted() and not m.tiles[1].audio.isMuted();other=m.tiles[1];generation=other.generation;m.tiles[0].toggle_play();assert m.tiles[0].paused and not m.tiles[0].requested and other.generation==generation;m.tiles[0].toggle_play();assert m.tiles[0].requested and not m.tiles[0].paused;assert other.generation==generation
                finally:
                    m.shutdown();m.close();m.deleteLater();app.processEvents()
            finally:
                w.stop();server.shutdown();server.server_close();thread.join(timeout=3)
            print("Closing test window and temporary library", flush=True)
        finally:
            w.close();app.processEvents()
    print('Qt desktop smoke passed')

if __name__=="__main__":
    from main import Window, STYLE, asset
    run_smoke(Window, STYLE, asset)
