"""Generate narrated tutorials from real Windows application screenshots.
Run after the desktop smoke test, before packaging. No user data or streams.
"""
import json, os, subprocess, sys, tempfile, time
from pathlib import Path
from PySide6.QtCore import QSettings, QTimer, Qt
from PySide6.QtGui import QPainter, QPen, QColor
from PySide6.QtWidgets import QApplication, QDialog, QPushButton, QMessageBox
from main import Window, STYLE
from core import Library
from archive_ui import offline_menu, optimize_dialog
from media_encoder import encoder_path

def main():
    root=Path.cwd()
    output=root/'tutorials'
    output.mkdir(exist_ok=True)
    shots=root/'visual-checks'
    app=QApplication([])
    app.setApplicationName('Elite Vision')
    app.setOrganizationName('Elite Vision')
    app.setStyleSheet(STYLE)
    with tempfile.TemporaryDirectory() as tmp:
        tmp=Path(tmp)
        QSettings.setDefaultFormat(QSettings.Format.IniFormat)
        QSettings.setPath(QSettings.Format.IniFormat,QSettings.Scope.UserScope,str(tmp))
        db=str(tmp/'demo.sqlite3')
        lib=Library(db)
        lib.import_playlist('Tutorial demo',['#EXTINF:-1 group-title="News",Demo Channel','https://example.invalid/live/demo.ts','#EXTINF:-1 group-title="Movies",Demo Movie','https://example.invalid/movie/demo.mp4','#EXTINF:-1 group-title="Series",Demo Show S01E01','https://example.invalid/series/1.mp4'])
        lib.close()
        w=Window(db)
        w.guide_deadline=float('inf')
        w.prefs.setValue('live_autoplay','Off')
        w.resize(1280,800)
        w.show()
        app.processEvents()
        original_question=QMessageBox.question
        def enter(kind):
            w.section(kind)
            deadline=time.monotonic()+15
            while w.catalog_loading and time.monotonic()<deadline:
                app.processEvents();time.sleep(.02)
            if w.catalog_loading:raise RuntimeError('Tutorial catalog timeout')
            app.processEvents()
        def record_navigation(kind):
            # Record actual Qt window frames while the application changes sections.
            folder=tmp/('motion-'+kind)
            folder.mkdir()
            count=0
            def frame():
                nonlocal count
                pix=w.grab()
                if not pix.save(str(folder/('%05d.png'%count))):
                    raise RuntimeError('Navigation frame capture failed')
                count+=1
            def hold(seconds):
                end=time.monotonic()+seconds
                while time.monotonic()<end:
                    app.processEvents();frame();time.sleep(.1)
            hold(.6)
            timer=QTimer()
            timer.timeout.connect(frame);timer.start(100)
            try:enter(kind)
            finally:timer.stop()
            hold(2)
            if count<10:raise RuntimeError('Insufficient navigation frames')
            return folder
        def capture(widget,name,button=None):
            app.processEvents()
            pix=widget.grab()
            if button:
                matches=[b for b in widget.findChildren(QPushButton) if b.isVisible() and b.text().strip()==button]
                if not matches:raise RuntimeError('Missing tutorial control: '+button)
                b=matches[0]
                from PySide6.QtCore import QPoint, QRect
                pos=b.mapTo(widget,QPoint(0,0))
                painter=QPainter(pix)
                painter.setPen(QPen(QColor('#f8c94e'),4))
                painter.drawRoundedRect(QRect(pos,b.size()).adjusted(-3,-3,3,3),5,5)
                painter.end()
            path=tmp/(name+'.png')
            if not pix.save(str(path)):raise RuntimeError('Capture failed: '+name)
            return path
        def dialog(action,name,button=None):
            seen=[]; errors=[]
            frames=tmp/('dialog-motion-'+name);frames.mkdir()
            timer=QTimer()
            count=0
            def inspect():
                d=app.activeModalWidget()
                if not isinstance(d,QDialog):return
                nonlocal count
                try:
                    if count==0:seen.append(capture(d,name,button))
                    pix=d.grab()
                    if button:
                        from PySide6.QtCore import QPoint,QRect
                        matches=[b for b in d.findChildren(QPushButton) if b.isVisible() and b.text().strip()==button]
                        if matches:
                            b=matches[0];pos=b.mapTo(d,QPoint(0,0))
                            painter=QPainter(pix);painter.setPen(QPen(QColor('#f8c94e'),4))
                            painter.drawRoundedRect(QRect(pos,b.size()).adjusted(-3,-3,3,3),5,5);painter.end()
                    if not pix.save(str(frames/('%05d.png'%count))):raise RuntimeError('Dialog frame capture failed')
                    count+=1
                    if count>=15:
                        timer.stop();d.reject()
                except Exception as e:
                    errors.append(e);timer.stop();d.reject()
            timer.timeout.connect(inspect);timer.start(100)
            try:action()
            finally:timer.stop()
            if errors:raise errors[0]
            if not seen:raise RuntimeError('Tutorial dialog not found: '+name)
            if count<15:raise RuntimeError('Incomplete dialog capture: '+name)
            return frames
        try:
            home=capture(w,'home')
            offline_home=capture(w,'offline-home','Elite Offline')
            playlist_buttons=[b for b in w.findChildren(QPushButton) if b.isVisible() and 'playlist' in b.text().casefold()]
            if not playlist_buttons:raise RuntimeError('Playlist tutorial requires a visible playlist control')
            playlist_button=next((b for b in playlist_buttons if 'manage' in b.text().casefold()),playlist_buttons[0])
            playlist_home=capture(w,'playlist-home',playlist_button.text().strip())
            movies_motion=record_navigation('movies');w.posters.setCurrentRow(0)
            movie=dialog(w.details,'movie-download','Save offline')
            series_motion=record_navigation('series');w.posters.setCurrentRow(0)
            series=dialog(w.details,'series-download','Save offline')
            live_motion=record_navigation('live')
            live=capture(w,'live')
            QMessageBox.question=lambda *a,**k:QMessageBox.StandardButton.Yes
            try:record=dialog(w.schedule_recording,'record','Schedule')
            finally:QMessageBox.question=original_question
            schedules=dialog(w.dvr.show,'schedules','Stop selected recording')
            QSettings('EliteVision','Offline').setValue('folder',str(tmp))
            offline=dialog(lambda:offline_menu(w),'offline','Play')
            live_settings=dialog(w.settings,'live-settings')
            enter('movies');movie_settings=dialog(w.settings,'movie-settings')
            enter('series');series_settings=dialog(w.settings,'series-settings')
            settings=live_settings
        finally:
            QMessageBox.question=original_question
            w.close();app.processEvents()
        lessons=[
          ('win_home.mp4',[(home,'Welcome to Elite Vision for Windows. Use Live TV, Movies, or TV Series to browse your own authorized playlist. Elite Offline opens your saved videos and recordings.'),(settings,'Open Settings in each section to change its available options.')]),
          ('win_movies.mp4',[(movie,'Choose a movie and open its details. Select the highlighted Save offline button. Confirm that your provider permits downloading, choose a destination, and allow the archive to finish saving. Only supported direct video files can be downloaded.')]),
          ('win_series.mp4',[(series,'Open a TV series, select the season and episode, then choose Save offline. Download each episode that you have permission to save. The saved Elite archive can be opened without internet after the download completes.')]),
          ('win_record.mp4',[(live,'Open Live TV, select a channel, and open the guide actions menu. Choose Schedule recording and confirm that your provider permits recording.'),(record,'To start recording now, leave the start at the current time, choose an end time and maximum size, and select Schedule. Choose a destination. Keep Elite Vision running and connected.'),(schedules,'Open Scheduled recordings to monitor your recordings or stop a selected active recording.')]),
          ('win_schedule.mp4',[(record,'To record later, set the future start and end date and time. Choose Once, Daily, or Weekly. The maximum media size is optional. Select Schedule and choose where to save the archive. Keep the application running and connected at the scheduled time.'),(schedules,'Review your scheduled recordings here. You can cancel a selected future recording or stop an active recording.')]),
          ('win_offline.mp4',[(offline_home,'Select Elite Offline from Home.'),(offline,'Choose your storage folder and select a completed archive. Select Play to watch it offline. Select Verify to check its integrity. Optimize can re-encode video to reduce storage, but picture quality may change. The original is retained when optimization cannot save space.')])]
        lessons.extend([
          ('win_live.mp4',[(home,'Select Live TV on the home screen. Use a playlist that you are authorized to watch.'),(live,'The guide shows the available channels and programs. Select a channel to tune it. Use the guide to browse current and upcoming programs. Program information depends on your provider.'),(settings,'Use section Settings to customize available viewing options.')]),
          ('win_settings.mp4',[(settings,'This is the Live TV Settings screen. Select a category to view its controls. Review available preferences before making changes.'),(movie_settings,'Movies has its own Settings screen. Open it while browsing movies to review the available options.'),(series_settings,'TV Series also has section-specific Settings. Return Home to switch between sections.')]),
          ('win_playlists.mp4',[(playlist_home,'Use your own authorized playlist. Select the highlighted playlist control to add the M three U address or Xtream credentials provided by your service. Never share passwords or playlist addresses.'),(live,'After importing, check your Live TV channels. Your provider determines which channels and guide information are available.'),(home,'Use the home screen to check Movies and TV Series separately.')]),
          ('win_update.mp4',[(home,'Open App Update to check for a newer published Windows release. Download only verified releases. Do not shut down your computer during installation.'),(home,'When the update is ready, the independent installation window should appear before the main application closes. Elite Vision will reopen automatically. Review any error shown before retrying.')])
        ])
        navigation={'win_movies.mp4':(movies_motion,'Open Movies from the application navigation.'),'win_series.mp4':(series_motion,'Open TV Series and browse the available shows.'),'win_live.mp4':(live_motion,'Watch the actual Windows application switch to the Live TV guide.')}
        lessons=[(name,([navigation[name]] if name in navigation else [])+segments) for name,segments in lessons]
        ffmpeg=encoder_path()
        voice=tmp/'voice.ps1'
        voice.write_text("param([string]$TextFile,[string]$WaveFile)\n$ErrorActionPreference='Stop'\nAdd-Type -AssemblyName System.Speech\n$s=New-Object System.Speech.Synthesis.SpeechSynthesizer\ntry {$s.Rate=0;$s.SetOutputToWaveFile($WaveFile);$s.Speak([IO.File]::ReadAllText($TextFile))} finally {$s.Dispose()}\n",encoding='utf-8')
        for filename,segments in lessons:
            parts=[]
            for i,(image,narration) in enumerate(segments):
                stem=filename.replace('.mp4','')+str(i)
                txt=tmp/(stem+'.txt');wav=tmp/(stem+'.wav');clip=tmp/(stem+'.mp4')
                txt.write_text(narration,encoding='utf-8')
                subprocess.run(['powershell.exe','-NoProfile','-NonInteractive','-File',str(voice),str(txt),str(wav)],check=True,timeout=60)
                video_input=['-framerate','10','-i',str(image/'%05d.png')] if image.is_dir() else ['-loop','1','-framerate','15','-i',str(image)]
                filters='scale=1280:720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=15'
                if image.is_dir():filters+=',tpad=stop_mode=clone:stop_duration=60'
                subprocess.run([ffmpeg,'-hide_banner','-loglevel','error','-y',*video_input,'-i',str(wav),'-vf',filters,'-c:v','libx264','-preset','fast','-crf','23','-pix_fmt','yuv420p','-c:a','aac','-ar','48000','-ac','1','-shortest',str(clip)],check=True,timeout=120)
                parts.append(clip)
            listing=tmp/(filename+'.txt')
            listing.write_text(''.join("file '"+p.as_posix()+"'\n" for p in parts),encoding='utf-8')
            dest=output/filename
            subprocess.run([ffmpeg,'-hide_banner','-loglevel','error','-y','-f','concat','-safe','0','-i',str(listing),'-c','copy','-movflags','+faststart',str(dest)],check=True,timeout=60)
            subprocess.run([ffmpeg,'-v','error','-i',str(dest),'-map','0:v:0','-map','0:a:0','-f','null','-'],check=True,timeout=120)
            print('Verified tutorial:',filename,flush=True)
if __name__=='__main__':main()
