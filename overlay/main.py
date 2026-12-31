from playback_clock495 import PlaybackClock
import os, sys, time, io, urllib.request, html, sqlite3
from bounded_db import interactive_read
from pathlib import Path
os.environ.setdefault('QT_MEDIA_BACKEND','ffmpeg')
from PySide6.QtCore import Qt,QSize,QTimer,QUrl,QThread,Signal,QStandardPaths,QSettings,QLockFile,QSignalBlocker,QPoint
from PySide6.QtGui import QIcon,QKeySequence,QShortcut,QPixmap,QDesktopServices,QPainter,QColor,QLinearGradient,QRadialGradient,QPainterPath,QPen,QFont
from PySide6.QtWidgets import (QApplication,QMainWindow,QWidget,QHBoxLayout,QVBoxLayout,QPushButton,QLabel,QLineEdit,QComboBox,QTableWidget,QTableWidgetItem,QHeaderView,QSplitter,QFileDialog,QInputDialog,QMessageBox,QDialog,QFormLayout,QDialogButtonBox,QCheckBox,QSlider,QAbstractItemView,QScrollArea,QListWidget,QListWidgetItem,QListView,QGridLayout,QStackedWidget,QProgressDialog,QProgressBar,QBoxLayout,QSizePolicy)
from PySide6.QtMultimedia import QMediaPlayer,QAudioOutput,QMediaMetaData
from PySide6.QtMultimediaWidgets import QVideoWidget
from guide_widget import GuideCanvas
from archive_ui import offline_menu, save_dialog
from dvr_ui import DVR
from settings_structure410 import sections as settings_sections
from fullscreen407 import can_seek, seek_target
from guide_schedule406 import due, next_deadline
from view_preview406 import view_preview
from signature_home import SignatureScene, BrandScene, home_icon
from multiscreen import MultiScreen
from multiscreen_selection import FlexibleGuideSelection
from playback_policy import StartupTiming,unique_channels,format_health,resume_checkpoint,track_options,same_active_stream,manual_seek_target,may_start,watchdog_due,playback_progress,watchdog_timeout,restart_checkpoint,accept_position,seek_display_value,watchdog_progress,live_startup_timeout,live_ready_nudge,live_retry_delay
from artwork import Artwork
from artwork_policy import artwork_index
from detail_policy import season_options,selected_season,resume_label,program_description
from core import Library,Recovery,xtream_url,valid_url
from imports import ImportCancelled, playlist_stream
from resume_queue import ResumeQueue
from ui_policy import guide_scroll_target, split_page,page_offset,retained_category, refreshed_playback, selection_index,resume_target,player_only,auto_live_target,next_page_offset,import_live_target,multiscreen_return_target, selection_time, search_target, page_selection, previous_results_offset, library_operation_busy, guide_description_time, browse_filter_key
from update_policy import check_published_update, check_updates,CURRENT,REPO,update_error_message,preparation_error_message
from update_transaction import download_and_prepare, ProgressThrottle
from update_flow import UPDATE_ACTION_LABEL
from update_install import automatic_install_available, launch_installer, panel_status
import tempfile
from library_backup import backup_library, restore_from_path
from preferences import DEFAULTS,OPTIONS,POSTER_SIZES,normalize,style_for,THEMES,dialog_style

def asset(name):return str(Path(getattr(sys,'_MEIPASS',Path(__file__).parent))/name)
class CatalogEntry(QThread):
    result=Signal(int,object)
    def __init__(self,path,kind,token,parent):
        super().__init__(parent);self.path=path;self.kind=kind;self.token=token
    def run(self):
        from catalog_entry402 import read_entry
        try:
            data=read_entry(self.path,self.kind,self.isInterruptionRequested)
            if not self.isInterruptionRequested():self.result.emit(self.token,data)
        except Exception:
            if not self.isInterruptionRequested():self.result.emit(self.token,None)
class ImportThread(QThread):
    done=Signal(int);failed=Signal(str);cancelled=Signal()
    def __init__(self,db,mode,value,name,refresh=None):super().__init__();self.db=db;self.mode=mode;self.value=value;self.name=name;self.refresh=refresh
    def run(self):
        lib=None
        try:
            lib=Library(self.db)
            if self.mode=='guide':n=lib.import_guide(self.value,self.isInterruptionRequested)
            elif self.mode=='guide_auto':
                from guide_refresh404 import refresh_sources
                def import_one(url):
                    with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':f'EliteVisionWindows/{CURRENT}'}),timeout=15) as r:
                        return lib.import_guide(r,self.isInterruptionRequested)
                n,self.guide_success,self.guide_failed=refresh_sources(self.value,import_one,self.isInterruptionRequested)
            elif self.mode=='file':
                with playlist_stream(self.value) as f:n=lib.import_playlist(self.name,f,self.isInterruptionRequested,refresh=self.refresh,source_input=(self.mode,self.value))
            else:
                with urllib.request.urlopen(urllib.request.Request(self.value,headers={'User-Agent':'EliteVisionWindows/383'}),timeout=15) as r:
                    if self.mode=='guide_url':n=lib.import_guide(r,self.isInterruptionRequested)
                    else:
                        with playlist_stream(r) as f:n=lib.import_playlist(self.name,f,self.isInterruptionRequested,refresh=self.refresh,source_input=(self.mode,self.value),artwork_base=r.geturl())
            lib.close();lib=None
            self.done.emit(n)
        except ImportCancelled:self.cancelled.emit()
        except Exception as e:self.failed.emit('Import failed. Check the source and network or storage. ('+type(e).__name__+')')
        finally:
            if lib:lib.close()
class BackupThread(QThread):
    done=Signal(str);failed=Signal();cancelled=Signal()
    def __init__(self,source,destination,parent=None):super().__init__(parent);self.source=source;self.destination=destination
    def run(self):
        try:self.done.emit(backup_library(self.source,self.destination,self.isInterruptionRequested))
        except InterruptedError:self.cancelled.emit()
        except Exception:self.failed.emit()
class RestoreThread(QThread):
    def __init__(self,source,live,safety,parent=None):
        super().__init__(parent);self.source=source;self.live=live;self.safety=safety;self.outcome='failed'
    def run(self):
        try:
            restore_from_path(self.source,self.live,self.safety,self.isInterruptionRequested)
            self.outcome='restored'
        except InterruptedError:self.outcome='cancelled'
        except Exception:self.outcome='failed'
class RestoreDialog(QDialog):
    def __init__(self,worker,parent=None):
        super().__init__(parent);self.worker=worker;self.setWindowTitle('Restore library');self.setWindowModality(Qt.WindowModality.ApplicationModal)
        layout=QVBoxLayout(self);self.message=QLabel('Validating backup and saving the current library…');layout.addWidget(self.message)
        self.cancel=QPushButton('Cancel');self.cancel.clicked.connect(self.reject);layout.addWidget(self.cancel)
        self.resize(440,120);worker.finished.connect(self.accept)
    def reject(self):
        self.worker.requestInterruption();self.cancel.setEnabled(False);self.message.setText('Cancellation requested. Waiting for the current operation…')
class UpdateThread(QThread):
    result=Signal(object);failed=Signal(str)
    def run(self):
        try:self.result.emit(check_published_update(cancel=self.isInterruptionRequested))
        except Exception as error:self.failed.emit(update_error_message(error))
class DownloadThread(QThread):
    done=Signal(str);failed=Signal(str);cancelled=Signal();progress=Signal(int,int);stage=Signal(str)
    def __init__(self,version,path,parent=None):super().__init__(parent);self.version=version;self.path=path
    def run(self):
        try:
            self.done.emit(download_and_prepare(self.version,self.path,self.isInterruptionRequested,ProgressThrottle(self.progress.emit),stage=self.stage.emit))
        except InterruptedError:self.cancelled.emit()
        except Exception as error:self.failed.emit(preparation_error_message(error))
class Video(QVideoWidget):
    toggle_fullscreen=Signal()
    reveal_controls=Signal()
    def mouseReleaseEvent(self,event):
        if event.button()==Qt.MouseButton.LeftButton:
            (self.reveal_controls if self.isFullScreen() else self.toggle_fullscreen).emit();event.accept();return
        super().mouseReleaseEvent(event)
    def keyPressEvent(self,event):
        if event.key() in (Qt.Key.Key_Escape,Qt.Key.Key_F11,Qt.Key.Key_Backspace) and self.isFullScreen():self.toggle_fullscreen.emit();event.accept();return
        super().keyPressEvent(event)
class Window(QMainWindow):
    def __init__(self,db,startup_section=None):
        super().__init__();self.dbpath=db;self.lib=Library(db);self.kind='home';self.prefs=QSettings(str(Path(db).with_name('desktop.ini')),QSettings.Format.IniFormat);self.offset=0;self.rows=[];self.item=None;self.completed=False;self.job=None;self.update_job=None;self.download_job=None;self.backup_job=None;self.restore_job=None;self.resume_queue=ResumeQueue();self.recovery=Recovery();self.startup_timing=StartupTiming();self.generation=0;self.requested=False;self.pending=False;self.resume=0;self.last_pos=0;self.last_progress=time.monotonic();self.full=False;self.full_controls=None;self.previous_live=None;self.categories_open=True;self.last_guide_minute=None;self.loaded_filter=None;self.catalog_token=0;self.catalog_jobs=[];self.catalog_loading=False
        self.multi_selection=None;self.multi_return=None
        self.dvr=DVR(self,str(Path(db).with_name("recordings.sqlite3")))
        self.setWindowTitle(f'Elite Vision | Windows {CURRENT}');self.setWindowIcon(QIcon(asset('elite_icon.png')));self.resize(1450,850);self.setMinimumSize(900,560)
        root=QWidget();self.setCentralWidget(root);outer=QVBoxLayout(root);outer.setContentsMargins(12,8,12,8);outer.setSpacing(6)
        top=QHBoxLayout();top.setContentsMargins(0,0,0,0);top.setSpacing(8);brand=QLabel('ELITE  VISION');brand.setObjectName('brand');top.addWidget(brand);top.addSpacing(18)
        self.nav={}
        for k,title in [('home','Home'),('live','Live TV'),('movies','Movies'),('series','TV Series')]:
            b=QPushButton(title);b.setObjectName('topNavButton');b.setCheckable(True);b.clicked.connect(lambda checked=False,k=k:self.section(k));top.addWidget(b);self.nav[k]=b
        top.addStretch();self.view_button=self.button('View',self.view_options);self.view_button.setObjectName('toolbarButton');top.addWidget(self.view_button);self.settings_button=self.button('Settings',self.settings);self.settings_button.setObjectName('toolbarButton');top.addWidget(self.settings_button);self.clock=QLabel();self.clock.setObjectName('clockLabel');top.addWidget(self.clock);self.cancel_button=self.button('Cancel import',self.cancel_import);self.cancel_button.setObjectName('toolbarButton');self.cancel_button.hide();top.addWidget(self.cancel_button);self.topbar=QWidget();self.topbar.setObjectName('appToolbar');self.topbar.setLayout(top);outer.addWidget(self.topbar)
        self.update_strip=QWidget();self.update_strip.setParent(root);self.update_strip.setObjectName('floatingUpdate');self.update_strip.setAttribute(Qt.WidgetAttribute.WA_StyledBackground,True);self.update_strip.setStyleSheet('QWidget#floatingUpdate{background:#202d40;border:1px solid #50627a;border-radius:8px} QWidget#floatingUpdate QLabel{color:#f2f6fc;background:transparent}');strip=QVBoxLayout(self.update_strip);strip.setContentsMargins(12,8,12,8);strip.setSpacing(5);self.update_label=QLabel();self.update_label.setWordWrap(True);self.update_label.setTextFormat(Qt.TextFormat.PlainText);strip.addWidget(self.update_label);controls=QHBoxLayout();self.update_bar=QProgressBar();controls.addWidget(self.update_bar,1);self.update_cancel=self.button('Cancel update',self.cancel_update);self.update_cancel.setFocusPolicy(Qt.FocusPolicy.ClickFocus);controls.addWidget(self.update_cancel);strip.addLayout(controls);self.update_strip.hide();self.update_pending_path=None;self.update_cancel_requested=False;self.update_handoff=None;self.update_handoff_timer=QTimer(self);self.update_handoff_timer.setInterval(100);self.update_handoff_timer.timeout.connect(self.poll_update_handoff);self.update_wait=QTimer(self);self.update_wait.setInterval(1000);self.update_wait.timeout.connect(self.install_when_idle);self.stack=QStackedWidget();outer.addWidget(self.stack,1);self.home=SignatureScene();self.stack.addWidget(self.home);browse=QWidget();self.stack.addWidget(browse);outer=QVBoxLayout(browse);outer.setContentsMargins(0,0,0,0)
        self.make_home()
        filters=QHBoxLayout();filters.setContentsMargins(0,0,0,0);filters.setSpacing(6);self.groups=QComboBox();self.groups.setObjectName('toolbarCombo');self.groups.setMinimumWidth(190);self.groups.currentIndexChanged.connect(self.reset_page);self.groups.hide();self.category_button=self.button("☰",self.toggle_categories);self.category_button.setObjectName('menuButton');self.category_button.setToolTip('Show or hide categories');filters.addWidget(self.category_button);self.search=QLineEdit();self.search.setObjectName('searchField');self.search.setPlaceholderText('Search channels, movies or series');filters.addWidget(self.search,1);self.search_timer=QTimer(self);self.search_timer.setSingleShot(True);self.search_timer.setInterval(220);self.search_timer.timeout.connect(self.commit_search);self.search.textChanged.connect(lambda _:self.search_timer.start());self.search.returnPressed.connect(self.commit_search);self.favs=QCheckBox('Favorites');self.favs.setObjectName('favoritesToggle');self.favs.toggled.connect(self.reset_page);filters.addWidget(self.favs);self.filter_panel=QWidget();self.filter_panel.setLayout(filters);outer.addWidget(self.filter_panel)
        workspace=QHBoxLayout();outer.addLayout(workspace,1);self.category_rail=QListWidget();self.category_rail.setObjectName("categoryRail");self.category_rail.setFixedWidth(180);self.category_rail.setWordWrap(True);self.category_rail.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);self.category_rail.setTextElideMode(Qt.TextElideMode.ElideNone);self.category_rail.currentRowChanged.connect(self.groups.setCurrentIndex);workspace.addWidget(self.category_rail)
        self.split=QSplitter(Qt.Orientation.Horizontal);workspace.addWidget(self.split,1);left=QWidget();self.browse_panel=left;ll=QVBoxLayout(left);ll.setContentsMargins(0,0,0,0);ll.setSpacing(4);self.table=QTableWidget(0,3);self.table.setHorizontalHeaderLabels(['Channel','On now','Up next']);self.table.setSelectionBehavior(QAbstractItemView.SelectionBehavior.SelectRows);self.table.setSelectionMode(QAbstractItemView.SelectionMode.SingleSelection);self.table.setEditTriggers(QAbstractItemView.EditTrigger.NoEditTriggers);self.table.verticalHeader().hide();self.table.horizontalHeader().setSectionResizeMode(QHeaderView.ResizeMode.Stretch);self.table.cellActivated.connect(lambda r,c:self.play_selected());self.table.itemSelectionChanged.connect(self.describe);ll.addWidget(self.table,1);self.empty_prompt=self.button('Connect your playlist  ›',self.playlist);ll.addWidget(self.empty_prompt);self.posters=QListWidget();self.posters.setViewMode(QListView.ViewMode.IconMode);self.posters.setResizeMode(QListView.ResizeMode.Adjust);self.posters.setMovement(QListView.Movement.Static);self.posters.setIconSize(QSize(112,158));self.posters.setGridSize(QSize(146,210));self.posters.setWordWrap(True);self.posters.currentRowChanged.connect(self.describe);self.posters.itemActivated.connect(lambda _:self.details());ll.addWidget(self.posters,1);self.catalog_info=QWidget();self.catalog_info.setObjectName('catalogInfo');ci=QVBoxLayout(self.catalog_info);ci.setContentsMargins(12,8,12,8);self.catalog_title=QLabel();self.catalog_title.setObjectName('mediaTitle');self.catalog_title.setTextFormat(Qt.TextFormat.PlainText);self.catalog_title.setWordWrap(True);ci.addWidget(self.catalog_title);self.catalog_description=QLabel();self.catalog_description.setTextFormat(Qt.TextFormat.PlainText);self.catalog_description.setWordWrap(True);self.catalog_description.setMaximumHeight(100);ci.addWidget(self.catalog_description);ll.addWidget(self.catalog_info);self.catalog_info.hide();self.artwork=Artwork(self);self.artwork.ready.connect(self.art_ready);self.art_urls={};self.art_tiles={};self.guide=GuideCanvas();self.guide_scroll=QScrollArea();self.guide_scroll.setWidgetResizable(True);self.guide_scroll.setWidget(self.guide);self.guide_scroll.verticalScrollBar().valueChanged.connect(self.guide.set_scroll_offset);self.guide_scroll.setSizePolicy(QSizePolicy.Policy.Expanding,QSizePolicy.Policy.Ignored);self.guide_scroll.setMinimumHeight(100);ll.addWidget(self.guide_scroll,1);self.guide.selected.connect(self.guide_select);self.guide.activated.connect(lambda i:self.play_selected());self.guide.pick_requested.connect(self.pick_multi_channel);self.guide_offset=0;guidebar=QHBoxLayout();self.guide_back=self.button('Earlier',lambda:self.shift_guide(-3600));self.guide_now=self.button('Current Time',lambda:self.shift_guide(0));self.guide_next=self.button('Later',lambda:self.shift_guide(3600));self.guide_label=QLabel();self.guide_controls=QWidget();self.guide_controls.setLayout(guidebar);guidebar.setContentsMargins(0,0,0,0);guidebar.setSpacing(4);guidebar.addWidget(self.guide_back);guidebar.addWidget(self.guide_now);guidebar.addWidget(self.guide_next);guidebar.addWidget(self.guide_label,1);self.refresh_guide_button=self.button('Refresh Guide',self.refresh_provider_guide);guidebar.addWidget(self.refresh_guide_button);self.guide_controls.hide();self.multi_button=self.button('Cancel selection',self.cancel_multiscreen);self.multi_button.hide();self.multi_hint=QLabel();self.multi_hint.setWordWrap(True);self.multi_pick_bar=QWidget();pick_layout=QHBoxLayout(self.multi_pick_bar);pick_layout.setContentsMargins(0,0,0,0);pick_layout.addWidget(self.multi_hint,1);pick_layout.addWidget(self.button('Previous',lambda:self.move(-100)));pick_layout.addWidget(self.button('Next',lambda:self.move(100)));self.multi_clear=self.button('Clear',self.clear_multi_selection);pick_layout.addWidget(self.multi_clear);self.multi_start=self.button('Start Multi-Screen',lambda:self.launch_multi_selection(self.multi_selection) if self.multi_selection is not None else None);pick_layout.addWidget(self.multi_start);pick_layout.addWidget(self.multi_button);self.multi_pick_bar.hide();ll.addWidget(self.multi_pick_bar);pages=QHBoxLayout();pages.setSpacing(4);self.prev_page=self.button('Previous',lambda:self.move(-100));pages.addWidget(self.prev_page);self.page_label=QLabel();pages.addWidget(self.page_label,1);self.next_page=self.button('Next',lambda:self.move(100));pages.addWidget(self.next_page);self.page_controls=QWidget();self.page_controls.setLayout(pages);ll.addWidget(self.page_controls);pages.addWidget(self.button('Play',self.play_selected));pages.addWidget(self.button('Info',self.details));pages.addWidget(self.button('Favorite',self.favorite));self.split.addWidget(left)
        self.live_actions=self.button('Guide',self.live_menu);self.live_actions.setObjectName('toolbarButton');filters.addWidget(self.live_actions);self.favs.hide()
        # Android 4062 header: Settings, section tabs, View, search, clock.
        while top.count():top.takeAt(0)
        brand.hide();self.nav['home'].hide();filters.removeWidget(self.search)
        top.addWidget(self.settings_button)
        for key in ('live','movies','series'):top.addWidget(self.nav[key])
        top.addWidget(self.view_button);top.addWidget(self.search,1);top.addWidget(self.clock);self.import_strip=QWidget(root);self.import_strip.setObjectName('eliteUpdatePanel435');self.import_strip.setStyleSheet(dialog_style(self.pref('theme')));import_layout=QHBoxLayout(self.import_strip);import_layout.setContentsMargins(10,6,10,6);self.import_label=QLabel('Refreshing library…');self.import_label.setWordWrap(True);import_layout.addWidget(self.import_label,1);import_layout.addWidget(self.cancel_button);self.cancel_button.hide();self.import_strip.hide();self.statusBar().hide()
        self.nav['home'].setText('Home');self.nav['home'].setAccessibleName('Home');self.nav['home'].setToolTip('Home (Esc)');top.insertWidget(0,self.nav['home']);self.nav['home'].show();self.exit_button=self.button('Close App',self.close);self.exit_button.setObjectName('toolbarButton');self.exit_button.setAccessibleName('Close App');self.exit_button.setToolTip('Close App');top.addWidget(self.exit_button);self.category_button.setText('☰');self.category_button.setToolTip('Categories; Esc returns Home')
        right=QWidget();self.preview=right;rl=QVBoxLayout(right);rl.setContentsMargins(0,0,0,0);self.video=Video();self.video.toggle_fullscreen.connect(self.fullscreen);self.video.reveal_controls.connect(self.show_full_controls);self.video.setToolTip("Click to enter fullscreen; click again for playback controls");self.video.setMinimumHeight(140);rl.addWidget(self.video,1);self.title=QLabel('Select a title to watch');self.title.setObjectName('mediaTitle');self.title.setWordWrap(True);self.title.setMinimumWidth(0);self.title.setTextFormat(Qt.TextFormat.PlainText);rl.addWidget(self.title);self.status=QLabel('Ready');self.status.setTextFormat(Qt.TextFormat.PlainText);self.status.setWordWrap(True);rl.addWidget(self.status);self.desc=QLabel();self.desc.setWordWrap(True);self.desc.setMaximumHeight(76);self.desc.setMinimumWidth(0);self.desc.setTextFormat(Qt.TextFormat.PlainText);rl.addWidget(self.desc);self.seek=QSlider(Qt.Orientation.Horizontal);self.seek.setRange(0,0);self.seek.sliderReleased.connect(self.manual_seek);rl.addWidget(self.seek);controls=QHBoxLayout();self.back_button=self.button('Back to titles',self.stop);controls.addWidget(self.back_button);controls.addWidget(self.button('⏯',self.toggle));controls.itemAt(controls.count()-1).widget().setToolTip('Play / Pause');controls.addWidget(self.button('Stop',self.stop));self.previous_channel_button=self.button('↶',self.previous_channel);controls.addWidget(self.previous_channel_button);self.previous_channel_button.setToolTip('Previous channel');controls.addWidget(self.button('⛶',self.fullscreen));controls.itemAt(controls.count()-1).widget().setToolTip('Fullscreen');volume_row=QHBoxLayout();volume_row.setContentsMargins(0,0,0,0);volume_row.addWidget(QLabel('Volume'));self.vol=QSlider(Qt.Orientation.Horizontal);self.vol.setRange(0,100);self.vol.setValue(self.pref("volume"));self.vol.setMinimumWidth(40);volume_row.addWidget(self.vol,1);rl.addLayout(controls);rl.addLayout(volume_row);self.diag=QLabel();self.diag.setWordWrap(True);rl.addWidget(self.diag);self.split.addWidget(right);self.stage_layout=QBoxLayout(QBoxLayout.Direction.LeftToRight);right.setObjectName('liveStage');info=QWidget();info.setObjectName('stageInfo');info_layout=QVBoxLayout(info);info_layout.setContentsMargins(8,0,8,0);rl.removeWidget(self.video)
        while rl.count():
            element=rl.takeAt(0)
            if element.widget():info_layout.addWidget(element.widget())
            elif element.layout():info_layout.addLayout(element.layout())
        info_layout.removeWidget(self.desc);self.desc_scroll=QScrollArea();self.desc_scroll.setWidgetResizable(True);self.desc_scroll.setMinimumHeight(0);self.desc_scroll.setSizePolicy(QSizePolicy.Policy.Expanding,QSizePolicy.Policy.Ignored);self.desc_scroll.setFrameShape(QScrollArea.Shape.NoFrame);self.desc_scroll.setWidget(self.desc);info_layout.insertWidget(2,self.desc_scroll,1);self.stage_layout.addWidget(self.video,2);self.stage_layout.addWidget(info,3);rl.addLayout(self.stage_layout,1);self.stage_info=info;self.stage_controls=controls;controls.setAlignment(Qt.AlignmentFlag.AlignLeft);self.stage_volume=volume_row;info_layout.setSpacing(3);self.stage_layout.setSpacing(8);controls.setSpacing(4);self.split.setSizes([1000,390]);
        self.player=QMediaPlayer(self);self.audio=QAudioOutput(self);self.audio.setVolume(self.pref("volume")/100);self.vol.valueChanged.connect(self.change_volume);self.player.setAudioOutput(self.audio);self.player.setVideoOutput(self.video);self.player.positionChanged.connect(self.position);self.player.durationChanged.connect(self.duration_changed);self.player.mediaStatusChanged.connect(self.media_status);self.player.errorOccurred.connect(lambda *_:self.schedule_retry());self.player.playbackStateChanged.connect(self.state_changed);self.player.seekableChanged.connect(lambda _:self.state_changed(self.player.playbackState()))
        self.art_priority_timer=QTimer(self);self.art_priority_timer.setSingleShot(True);self.art_priority_timer.setInterval(75);self.art_priority_timer.timeout.connect(self.prioritize_posters);self.posters.verticalScrollBar().valueChanged.connect(lambda _:self.art_priority_timer.start());self.posters.horizontalScrollBar().valueChanged.connect(lambda _:self.art_priority_timer.start())
        self.playback_clock495=PlaybackClock();self.clock_recovery495=0.0;self.tick=QTimer(self);self.tick.timeout.connect(self.monitor);self.tick.start(1000);self.persist=QTimer(self);self.persist.timeout.connect(self.save_position);self.persist.start(10000)
        for key,fn in [('Ctrl+F',self.focus_search),('Ctrl+Space',self.toggle),('Ctrl+Backspace',self.previous_channel),('F11',self.fullscreen),('Escape',self.back_or_exit)]:QShortcut(QKeySequence(key),self,activated=fn)
        self.guide_deadline=time.monotonic()+5;self.auto_guide_job=False
        self.apply_preferences();self.section(startup_section or {'Home':'home','Live TV':'live','Movies':'movies','TV Series':'series'}[self.pref('startup')])
    def sync_player_layout(self):
        live=self.kind=='live'
        self.split.setOrientation(Qt.Orientation.Vertical if live else Qt.Orientation.Horizontal)
        if live:
            self.split.insertWidget(0,self.preview) if self.split.indexOf(self.preview)!=0 else None;self.stage_layout.setDirection(QBoxLayout.Direction.LeftToRight);self.video.setMinimumHeight(0);self.preview.setSizePolicy(QSizePolicy.Policy.Expanding,QSizePolicy.Policy.Ignored);self.split.setStretchFactor(0,0);self.split.setStretchFactor(1,1)
        else:
            self.split.insertWidget(0,self.browse_panel) if self.split.indexOf(self.browse_panel)!=0 else None;self.stage_layout.setDirection(QBoxLayout.Direction.TopToBottom);self.preview.setMinimumHeight(0);self.preview.setMaximumHeight(16777215);self.preview.setSizePolicy(QSizePolicy.Policy.Expanding,QSizePolicy.Policy.Expanding);self.video.setMinimumHeight(140);self.video.setMinimumWidth(0);self.video.setMaximumWidth(16777215);self.split.setStretchFactor(0,1);self.split.setStretchFactor(1,1)
        only=player_only(self.kind,self.item is not None);self.browse_panel.setVisible(not only);self.filter_panel.setVisible(not only);self.category_rail.setVisible(not only and self.categories_open);self.preview.setVisible(only or self.kind=='live');self.catalog_info.setVisible(not only and self.kind in ('movies','series'));self.seek.setVisible(only);self.back_button.setVisible(only);self.view_button.setVisible(not only);self.search.setVisible(not only)
        self.diag.setVisible(not live);self.desc.setMaximumHeight(16777215 if live else 76);self.desc.setSizePolicy(QSizePolicy.Policy.Expanding,QSizePolicy.Policy.Preferred);self.desc_scroll.setMaximumHeight(16777215 if live else 100)
        self.title.setMaximumHeight(42 if live else 16777215);self.status.setMaximumHeight(32 if live else 16777215)
        for i in range(self.stage_controls.count()):
            button=self.stage_controls.itemAt(i).widget()
            if button:button.setMaximumWidth(100 if live else 16777215);button.setMaximumHeight(30 if live else 16777215);button.setVisible(not live)
        self.back_button.setVisible(only);self.previous_channel_button.setVisible(False);self.vol.setVisible(not live);self.stage_volume.itemAt(0).widget().setVisible(not live);self.page_controls.setVisible(not live);self.live_actions.setVisible(live);self.favs.setVisible(not live)
        if live:self.fit_live_stage();QTimer.singleShot(0,self,self.fit_live_stage)
    def fit_live_stage(self):
        if self.kind!='live' or self.video.isFullScreen():return
        height=max(120,min(176,int(self.height()*.23)))
        self.video.setFixedWidth(min(max(160,int(self.split.width()*.40)),round(height*16/9)))
        self.preview.setFixedHeight(height)
        self.split.setSizes([height,max(100,self.split.height()-height-self.split.handleWidth())])
    def resizeEvent(self,event):
        super().resizeEvent(event)
        if hasattr(self,'update_strip') and self.update_strip.isVisible():self.position_update_strip()
        if hasattr(self,'import_strip') and self.import_strip.isVisible():self.position_import_strip()
        if hasattr(self,'stage_info') and self.kind=='live':self.fit_live_stage()
        if hasattr(self,'art_priority_timer') and self.kind in ('movies','series'):self.art_priority_timer.start()
    def back_or_exit(self):
        if self.multi_selection is not None:self.cancel_multiscreen();return
        if self.video.isFullScreen():self.exit_fullscreen()
        elif player_only(self.kind,self.item is not None):self.stop()
        elif self.kind!='home':self.show_home()
    def manual_seek(self):
        if not self.item or self.item[1]=='live' or self.pending:return
        target=manual_seek_target(self.seek.value(),self.player.duration(),self.player.isSeekable())
        if target is not None:
            self.playback_clock495.reset();self.resume=0;self.last_progress=time.monotonic();self.last_pos=target;self.player.setPosition(target)
    def duration_changed(self,d):
        self.seek.setMaximum(max(0,d//1000));self.state_changed(self.player.playbackState())
    def pref(self,key):return normalize(key,self.prefs.value(key,DEFAULTS[key]))
    def change_volume(self,value):
        self.audio.setVolume(value/100);self.prefs.setValue('volume',value)
    def apply_preferences(self):
        self.setStyleSheet(style_for(STYLE,self.pref('theme')));self.guide.color_style=self.pref('guide_color');self.guide.update()
        a,b,c,d=POSTER_SIZES[self.pref('poster_size')];self.posters.setIconSize(QSize(a,b));self.posters.setGridSize(QSize(c,d))
    def make_home(self):
        self.home.setObjectName('signatureHome')
        layout=QVBoxLayout(self.home);layout.setContentsMargins(36,20,36,30);layout.setSpacing(4)
        header=QHBoxLayout();header.addStretch();self.home_clock=QLabel();header.addWidget(self.home_clock);header.addWidget(QLabel(f'Windows {CURRENT}'));layout.addLayout(header)
        self.home_tabs={k:QPushButton(t,self.home) for k,t in [('home','Home'),('live','Live TV'),('movies','Movies'),('series','TV Series')]}
        for k,b in self.home_tabs.items():b.setCheckable(True);b.setChecked(k=='home');b.hide()
        self.home_view_button=QPushButton(self.home);self.home_view_button.hide();self.home_settings_button=QPushButton(self.home);self.home_settings_button.hide()
        body=QHBoxLayout();body.setSpacing(12);rail=QVBoxLayout();rail.addStretch(1);self.home_buttons={}
        for i,(key,title,fn) in enumerate([('live','Live TV',lambda:self.section('live')),('movies','Movies',lambda:self.section('movies')),('series','TV Series',lambda:self.section('series')),('playlist','+ Playlists',self.playlist),('update',UPDATE_ACTION_LABEL,self.update_info),('tutorials','Tutorials',self.tutorials),('offline','Elite Offline',lambda:offline_menu(self))]):
            if i==3:rail.addSpacing(20)
            button=self.button(title,fn);button.setObjectName('homeNav');button.setIcon(home_icon(i));button.setIconSize(QSize(25,25));button.setMinimumHeight(48);self.home_buttons[key]=button;rail.addWidget(button)
        rail.addStretch(1);body.addLayout(rail,3);body.addWidget(BrandScene(),7);layout.addLayout(body,1)
        self.home_buttons['update'].setToolTip('Download and verify updates from the configured publisher and restart when idle. Only continue if you trust this publisher.');self.home_summary=QLabel();self.home_summary.setObjectName('homeSummary');self.home_summary.setWordWrap(True);layout.addWidget(self.home_summary)
    def position_import_strip(self):
        root=self.centralWidget();margin=12;width=min(360,max(1,root.width()-2*margin))
        self.import_strip.setFixedWidth(width);self.import_strip.adjustSize();self.import_strip.move(max(0,root.width()-width-margin),max(0,root.height()-self.import_strip.height()-margin));self.import_strip.raise_()
    def import_activity(self,message):
        self.import_label.setText(message);self.cancel_button.show();self.import_strip.show();self.position_import_strip()
    def position_update_strip(self):
        root=self.centralWidget();margin=12
        width=min(380,max(1,root.width()-2*margin))
        self.update_strip.setFixedWidth(width)
        self.update_strip.adjustSize()
        self.update_strip.move(max(0,root.width()-width-margin),margin)
        self.update_strip.raise_()
    def update_activity(self,message,progress=True):
        self.update_label.setText(message);self.update_bar.setVisible(progress);self.position_update_strip();self.update_strip.show();self.update_strip.raise_()
    def clear_update_activity(self):
        self.update_wait.stop();self.update_strip.hide();self.home_buttons['update'].setEnabled(True)
    def cancel_update(self):
        self.update_cancel_requested=True;self.update_pending_path=None;self.update_wait.stop()
        if self.download_job is not None:self.download_job.requestInterruption()
        if self.update_job is not None or self.download_job is not None:
            self.update_cancel.setEnabled(False);self.update_activity('Cancelling update…')
        else:self.clear_update_activity()
    def update_info(self):
        if self.update_job is not None or self.download_job is not None or self.update_pending_path is not None or self.update_handoff is not None:return
        self.update_cancel_requested=False;self.update_cancel.setEnabled(True);self.home_buttons['update'].setEnabled(False);self.update_bar.setRange(0,0)
        self.update_activity(f'Checking Windows {CURRENT} for updates…')
        self.update_job=UpdateThread(self);self.update_outcome=None;self.update_job.result.connect(self.store_update_result);self.update_job.failed.connect(self.store_update_failure);self.update_job.finished.connect(self.update_finished);self.update_job.start()
    def update_panel(self,title,message,actions):
        # Same heading, palette and flat option controls as Settings and playlists.
        d=QDialog(self,Qt.WindowType.Dialog | Qt.WindowType.FramelessWindowHint);d.setWindowTitle(title);d.setObjectName('eliteUpdatePanel435');d.setMinimumSize(540,240);d.setStyleSheet(dialog_style(self.pref('theme')))
        layout=QVBoxLayout(d);layout.setContentsMargins(24,18,24,18);layout.setSpacing(12)
        heading=QLabel(title);heading.setObjectName('mediaTitle');layout.addWidget(heading)
        description=QLabel(message);description.setWordWrap(True);description.setTextFormat(Qt.TextFormat.PlainText);layout.addWidget(description,1)
        row=QHBoxLayout();layout.addLayout(row);selected=[]
        for label in actions:
            button=self.button(label,lambda checked=False,name=label:(selected.append(name),d.accept()));button.setObjectName('flatOption');button.setMinimumHeight(44);row.addWidget(button)
        d.exec();return selected[0] if selected else None
    def store_update_result(self,result):
        self.update_outcome=(True,result)
    def store_update_failure(self,message):
        self.update_outcome=(False,message)
    def update_result(self,result):
        if result is None:
            self.clear_update_activity();self.update_panel('App Update',f'Installed  •  {CURRENT}\n\nThe published Windows update manifest does not advertise a newer version.',('Close',))
        else:
            version,url=result
            if automatic_install_available():self.start_download(version)
            else:
                choice=self.update_panel('App Update',f'Installed  •  {CURRENT}     Available  •  {version}\n\nA compatible Windows update is available. Download and verify the release before installation.',('Close','Release page','Download & Install'))
                if choice=='Download & Install':self.start_download(version)
                elif choice=='Release page':QDesktopServices.openUrl(QUrl(url))
    def update_failed(self,message):
        self.clear_update_activity()
        choice=self.update_panel('App Update',f'Installed Windows version: {CURRENT}\n\n{message}\n\nThe update manifest must point to a published Windows release.',('Close','Open Releases','Open Build Downloads'))
        if choice=='Open Releases':QDesktopServices.openUrl(QUrl(REPO+'/releases'))
        elif choice=='Open Build Downloads':QDesktopServices.openUrl(QUrl(REPO+'/actions'))
    def update_finished(self):
        self.update_job.deleteLater();self.update_job=None
        outcome=self.update_outcome;self.update_outcome=None
        self.clear_update_activity()
        if outcome is not None and not self.update_cancel_requested:
            (self.update_result if outcome[0] else self.update_failed)(outcome[1])
    def start_download(self,version):
        if type(version) is not int or version<=CURRENT:
            self.update_panel('App Update',f'Installed {CURRENT}. Older or invalid updates cannot be installed.',('Close',));return
        if automatic_install_available():
            try:folder=tempfile.mkdtemp(prefix='elite-update-',dir=str(Path(self.dbpath).parent))
            except OSError:
                self.update_failed('Could not create a private update folder. Check storage and permissions.');return
        else:
            folder=QFileDialog.getExistingDirectory(self,'Choose update download folder',QStandardPaths.writableLocation(QStandardPaths.StandardLocation.DownloadLocation))
            if not folder:return
        path=Path(folder)/f'EliteVision-{version}-Windows-x64.zip'
        if path.exists() and self.update_panel('App Update','Replace the existing release ZIP?',('Cancel','Replace'))!='Replace':return
        self.prepared_update_path=None;self.download_error=None;self.download_job=DownloadThread(version,path,self);self.home_buttons['update'].setEnabled(False)
        self.update_bar.setRange(0,0);self.update_cancel.setEnabled(True);self.update_activity('Downloading update… Elite Vision remains available.')
        self.download_started=time.monotonic();self.download_job.stage.connect(self.download_stage_changed);self.download_job.progress.connect(self.download_progress_changed);self.download_job.done.connect(self.download_done);self.download_job.failed.connect(self.download_failed);self.download_job.cancelled.connect(self.download_cancelled);self.download_job.finished.connect(self.download_finished);self.download_job.start()
    def download_stage_changed(self,message):
        if self.update_cancel_requested:return
        self.update_bar.setRange(0,0);self.update_activity(message+'…')
    def download_progress_changed(self,count,total):
        if self.update_cancel_requested:return
        if count==0:self.download_started=time.monotonic()
        elapsed=max(.1,time.monotonic()-self.download_started);rate=count/elapsed
        if total:
            self.update_bar.setRange(0,100);self.update_bar.setValue(min(100,count*100//total))
            remaining=max(0,int((total-count)/rate)) if rate else 0
            detail=f'{count/1048576:.1f} / {total/1048576:.1f} MiB · {rate/1048576:.1f} MiB/s · ~{remaining}s left'
        else:
            self.update_bar.setRange(0,0);detail=f'{count/1048576:.1f} MiB · {rate/1048576:.1f} MiB/s'
        self.update_label.setText('Downloading update… '+detail);self.position_update_strip()
    def download_done(self,path):self.prepared_update_path=path
    def download_failed(self,message):self.download_error=message
    def download_cancelled(self):self.update_cancel_requested=True
    def download_finished(self):
        self.download_job.deleteLater();self.download_job=None
        path=self.prepared_update_path;self.prepared_update_path=None
        error=self.download_error;self.download_error=None
        if self.update_cancel_requested:self.clear_update_activity();return
        if error:
            self.clear_update_activity();self.update_panel('App Update',error+' No update was installed.',('Close',));return
        if path and automatic_install_available():
            self.update_pending_path=path;self.update_bar.setRange(0,100);self.update_bar.setValue(100)
            if (self.item is not None or self.pending or self.requested) and not self.dvr.busy():
                choice=self.update_panel('Update ready','The verified update is ready. Stop playback and restart now?',('Keep watching','Restart now'))
                if choice=='Restart now':self.stop(refresh=False,layout=False)
                elif choice=='Keep watching' or choice is None:
                    self.update_pending_path=None;self.clear_update_activity()
                    QDesktopServices.openUrl(QUrl.fromLocalFile(path));return
            self.update_deadline=time.monotonic()+120
            self.update_activity('Update verified. Restarting when idle…');self.update_wait.start();self.install_when_idle();return
        self.clear_update_activity()
        if path:
            opened=QDesktopServices.openUrl(QUrl.fromLocalFile(path))
            message=f'Update prepared at {path}. Only install releases you trust; a checksum does not authenticate the publisher. After closing Elite Vision, run Install.cmd from the prepared folder or open the new executable.'
            if not opened:message+=' The folder could not be opened automatically.'
            if QMessageBox.question(self,'Update ready',message+' Close Elite Vision now?')==QMessageBox.StandardButton.Yes:self.close()
    def install_when_idle(self):
        if not self.update_pending_path or self.update_cancel_requested:return
        from update_flow import may_restart
        if time.monotonic()>=self.update_deadline:
            self.update_wait.stop();path=self.update_pending_path;self.update_pending_path=None;self.clear_update_activity()
            choice=self.update_panel('Update ready','Restart was blocked by active work. The verified installer is saved. Close playback or other work and run Install.cmd from the saved folder.',('Close','Open installer folder'))
            if choice=='Open installer folder':QDesktopServices.openUrl(QUrl.fromLocalFile(path))
            return
        if not may_restart(playback=self.item is not None or self.pending or self.requested, recording=self.dvr.busy(), library=any(x is not None for x in (self.job,self.backup_job,self.restore_job,self.update_job,self.download_job)) or bool(self.catalog_jobs), dialog=self.multi_selection is not None or QApplication.activeModalWidget() is not None or any(isinstance(w,QDialog) and w.isVisible() for w in QApplication.topLevelWidgets())):
            self.update_activity('Update ready. Restart after playback, dialogs or other work finish.');return
        self.update_wait.stop();path=self.update_pending_path;self.update_pending_path=None
        self.update_activity('Opening the installation screen…');self.update_cancel.setEnabled(False)
        try:
            process,marker=launch_installer(path,CURRENT,self.pref('theme'),self.kind,int(self.winId()))
        except Exception as error:
            self.clear_update_activity();self.update_panel('App Update',f'Could not open the installer: {error}. Your current installation is unchanged.',('Close',));return
        self.update_handoff=(process,marker,time.monotonic()+12)
        self.setEnabled(False);self.update_handoff_timer.start()
    def poll_update_handoff(self):
        if self.update_handoff is None:return
        process,marker,deadline=self.update_handoff
        state=panel_status(process,marker,time.monotonic(),deadline)
        if state=='waiting':return
        self.update_handoff_timer.stop();self.update_handoff=None
        if state=='ready':
            # The separately owned window is already painted; only now may the main window close.
            if self.close():
                try:marker.unlink(missing_ok=True)
                except OSError:pass
                return
        if process.poll() is None:
            try:process.terminate()
            except OSError:pass
        self.setEnabled(True);self.clear_update_activity()
        self.update_panel('App Update','The installation screen could not take over safely. Elite Vision remains open; try again later.',('Close',))
    def tutorials(self):
        from tutorial_catalog import available,LESSONS
        d=QDialog(self);d.setWindowTitle('Tutorials');d.resize(1050,620)
        layout=QHBoxLayout(d);rail=QListWidget();rail.setObjectName('categoryRail');rail.setFixedWidth(260);layout.addWidget(rail)
        lessons=available(asset('tutorials'))
        for label,file in lessons:rail.addItem(label)
        body=QVBoxLayout();layout.addLayout(body,1);heading=QLabel('Windows video tutorials');heading.setObjectName('mediaTitle');body.addWidget(heading)
        video=QVideoWidget(d);body.addWidget(video,1);status=QLabel();status.setWordWrap(True);body.addWidget(status)
        player=QMediaPlayer(d);audio=QAudioOutput(d);audio.setVolume(.85);player.setAudioOutput(audio);player.setVideoOutput(video)
        timeline=QSlider(Qt.Orientation.Horizontal);timeline.setRange(0,0);body.addWidget(timeline)
        player.durationChanged.connect(lambda duration:timeline.setRange(0,duration))
        player.positionChanged.connect(lambda pos:timeline.setValue(pos) if not timeline.isSliderDown() else None)
        timeline.sliderReleased.connect(lambda:player.setPosition(timeline.value()))
        controls=QHBoxLayout();body.addLayout(controls)
        def start():
            if player.mediaStatus()==QMediaPlayer.MediaStatus.EndOfMedia:player.setPosition(0)
            player.play()
        play=self.button('Play',start);pause=self.button('Pause',player.pause);replay=self.button('Restart',lambda:(player.setPosition(0),player.play()))
        for control in (play,pause,replay):controls.addWidget(control)
        controls.addStretch(1);controls.addWidget(self.button('Back',d.accept))
        def error(*_):status.setText('Tutorial playback error: '+player.errorString())
        def media_status(state):
            M=QMediaPlayer.MediaStatus
            if state==M.LoadingMedia:status.setText('Loading tutorial…')
            elif state in (M.LoadedMedia,M.BufferedMedia):status.setText('Playing tutorial' if player.playbackState()==QMediaPlayer.PlaybackState.PlayingState else 'Ready — select Play')
            elif state==M.EndOfMedia:status.setText('Tutorial completed — select Restart to watch again')
            elif state==M.InvalidMedia:error()
        player.errorOccurred.connect(error);player.mediaStatusChanged.connect(media_status)
        def playback_status(state):
            if state==QMediaPlayer.PlaybackState.PlayingState:status.setText('Playing tutorial')
            elif state==QMediaPlayer.PlaybackState.PausedState:status.setText('Paused — select Play to resume')
        player.playbackStateChanged.connect(playback_status)
        def choose(index):
            player.stop();player.setSource(QUrl());timeline.setRange(0,0)
            valid=0<=index<len(lessons)
            for control in (play,pause,replay):control.setEnabled(valid)
            if valid:
                label,file=lessons[index];heading.setText(label);status.setText('Select Play to watch the Windows demonstration.');player.setSource(QUrl.fromLocalFile(asset('tutorials/'+file)))
            else:
                heading.setText('Windows tutorials');status.setText('Windows tutorial recordings are missing from this package. Rebuild the tutorial assets before distributing.')
        rail.currentRowChanged.connect(choose)
        if lessons:rail.setCurrentRow(0)
        else:choose(-1)
        try:d.exec()
        finally:player.stop();player.setSource(QUrl());player.setVideoOutput(None)
    def show_home(self):
        self.cancel_multiscreen(restore=False)
        self.cancel_catalog_entry();self.search_timer.stop()
        if self.item:self.stop()
        self.artwork.request([]);self.kind='home';self.stack.setCurrentIndex(0);self.topbar.hide();self.home_summary.setText('Importing playlist or guide…' if self.job is not None else ('' if self.lib.sources() else 'Connect your playlist to get started.'));self.home_buttons['live'].setFocus()
        # Keep cancellation accessible even when the home navigation hides the toolbar.
        if self.job is not None:self.import_activity('Refreshing library…')
        for name,b in self.nav.items():b.setChecked(name=='home')
        for name,b in getattr(self,'home_tabs',{}).items():b.setChecked(name=='home')
    def toggle_categories(self):
        self.categories_open=self.category_rail.isHidden();self.category_rail.setVisible(self.categories_open)
    def view_options(self):
        if self.kind=='live':
            if self.multi_selection is not None:
                choice=self.update_panel('Multi-Screen','Choose an action for your selected channels.',('Start selected channels','Continue selecting','Clear selection','Cancel selection'))
                if choice=='Start selected channels':self.launch_multi_selection(self.multi_selection)
                elif choice=='Clear selection':self.clear_multi_selection()
                elif choice=='Cancel selection':self.cancel_multiscreen()
                return
            options=['Timeline guide','Compact guide','Channel list','Multiscreen'];choice,ok=self.choose_view('Live TV · View',options,['Premium Guide','Compact Guide','Channel List','Multi-Screen'],self.pref('live_view'))
            if not ok:return
            if choice=='Multiscreen':self.multiscreen();return
            selected=self.selected();self.prefs.setValue('live_view',choice);self.apply_live_view();self.load(selected[0] if selected else None)
        else:
            options=list(OPTIONS['poster_size']);choice,ok=self.choose_view('Choose your view',options,['Compact gallery','Poster gallery','Large posters'],self.pref('poster_size'))
            if ok:self.prefs.setValue('poster_size',choice);self.apply_preferences()
    def choose_view(self,title,values,labels,current):
        d=QDialog(self);d.setWindowTitle(title);d.resize(700,490);layout=QVBoxLayout(d);heading=QLabel(title);heading.setObjectName('mediaTitle');layout.addWidget(heading)
        selected=[];grid=QGridLayout();layout.addLayout(grid,1)
        for i,(value,label) in enumerate(zip(values,labels)):
            button=self.button(label+('   • Selected' if value==current else ''),lambda checked=False,v=value:(selected.append(v),d.accept()))
            button.setIcon(QIcon(view_preview(value)));button.setIconSize(QSize(220,120));button.setMinimumHeight(150);button.setCheckable(True);button.setChecked(value==current);grid.addWidget(button,i//2,i%2)
        layout.addWidget(self.button('Back',d.reject));ok=d.exec();return (selected[0],True) if ok and selected else (current,False)
    def apply_live_view(self):
        choice='Timeline guide' if self.multi_selection is not None else self.pref('live_view');self.table.setVisible(choice=='Channel list');self.guide_scroll.setVisible(choice!='Channel list');self.guide_controls.hide();self.guide.row_height=30 if choice=='Compact guide' else 38
    def live_menu(self):
        from PySide6.QtWidgets import QMenu
        menu=QMenu(self)
        for label,fn in [('Earlier',lambda:self.shift_guide(-3600)),('Return to Current Time',lambda:self.shift_guide(0)),('Later',lambda:self.shift_guide(3600)),('Previous channels',lambda:self.move(-100)),('Next channels',lambda:self.move(100)),('Program information',self.details),('Schedule recording',self.schedule_recording),('Toggle favorite',self.favorite)]:
            action=menu.addAction(label);action.triggered.connect(lambda checked=False,fn=fn:fn())
        menu.exec(self.live_actions.mapToGlobal(self.live_actions.rect().bottomLeft()))
    def schedule_recording(self):
        row=self.selected()
        program=None
        if row and not self.guide_scroll.isHidden():
            selected=self.guide.cursor_time()
            programs=self.lib.guide_window([row[3]],selected,selected+1).get(row[3],[])
            program=next(((a,b,title) for a,b,title,desc in programs if a<=selected<b and b>time.time()),None)
        self.dvr.add(self.lib.item(row[0]) if row else self.item,program,row[3] if row else None)
    def focus_search(self):
        if self.kind=='home':self.section('live')
        if search_target(self.kind,self.item is not None)=='browse':self.stop()
        self.search.setFocus();self.search.selectAll()
    def button(self,title,fn):
        b=QPushButton(title);b.clicked.connect(fn);return b
    def section(self,k):
        if k=='home':self.show_home();return
        previous_kind=self.kind
        if previous_kind==k:
            self.nav[k].setChecked(True);return
        self.cancel_multiscreen(restore=False)
        self.cancel_catalog_entry()
        if self.item and self.item[1]!=k:self.stop()
        self.stack.setCurrentIndex(1);self.topbar.show();self.settings_button.show();self.view_button.show();self.preview.setVisible(k=='live' or bool(self.item));self.category_rail.show();self.search_timer.stop();
        if self.kind!=k:
            self.search.blockSignals(True);self.search.clear();self.search.blockSignals(False);self.favs.blockSignals(True);self.favs.setChecked(False);self.favs.blockSignals(False)
        self.kind=k;self.sync_player_layout();self.previous_channel_button.hide();self.search.setPlaceholderText({'live':'Search channels','movies':'Search movies','series':'Search TV series'}[k]);self.guide_offset=0;self.table.hide();self.posters.setVisible(k!='live');self.guide_scroll.setVisible(k=='live');self.guide_controls.hide();self.multi_button.hide()
        if k=='live':self.apply_live_view()
        for name,b in self.nav.items():b.setChecked(name==k)
        for name,b in getattr(self,'home_tabs',{}).items():b.setChecked(name==k)
        if k in ('movies','series'):
            self.rows=[];self.has_more=False;self.posters.clear();self.artwork.request([]);self.art_tiles={};self.loaded_filter=None;self.offset=0
            self.set_catalog_groups(k,[]);self.catalog_title.setText('Loading library…');self.catalog_description.clear();self.empty_prompt.hide()
            self.catalog_loading=True;self.search.setEnabled(False);self.category_rail.setEnabled(False);self.page_controls.setEnabled(False)
            worker=CatalogEntry(self.dbpath,k,self.catalog_token,self);self.catalog_jobs.append(worker)
            worker.result.connect(self.catalog_entry_result);worker.finished.connect(self.catalog_entry_finished);worker.start();return
        # Submit the first channel to the decoder before category and EPG work.
        self.offset=0
        first_page=self.lib.page('live',limit=101)
        target=auto_live_target(previous_kind,k,self.item is not None,self.pref('live_autoplay')=='On',first_page)
        if target is not None:self.play_id(target,refresh=False)
        self.set_catalog_groups(k,self.lib.groups(k));self.load(preserve_selection=False,prefetched=first_page)
    def set_catalog_groups(self,k,categories):
        self.groups.blockSignals(True);self.groups.clear();self.groups.addItem('All Channels' if k=='live' else 'All Titles','')
        for g in categories:self.groups.addItem(g,g)
        self.category_rail.blockSignals(True);self.category_rail.clear();self.category_rail.addItems([self.groups.itemText(i) for i in range(self.groups.count())])
        for i in range(self.category_rail.count()):self.category_rail.item(i).setToolTip(html.escape(self.category_rail.item(i).text()))
        self.category_rail.setCurrentRow(0);self.category_rail.blockSignals(False);self.groups.blockSignals(False)
    def cancel_catalog_entry(self):
        self.catalog_token+=1;self.catalog_loading=False
        for worker in self.catalog_jobs:worker.requestInterruption()
        self.search.setEnabled(True);self.category_rail.setEnabled(True);self.page_controls.setEnabled(True)
    def catalog_entry_finished(self):
        worker=self.sender()
        if worker in self.catalog_jobs:self.catalog_jobs.remove(worker)
        worker.deleteLater()
    def catalog_entry_result(self,token,data):
        if token!=self.catalog_token or self.kind not in ('movies','series'):return
        self.catalog_loading=False;self.search.setEnabled(True);self.category_rail.setEnabled(True);self.page_controls.setEnabled(True)
        if data is None:self.catalog_title.setText('Library could not load. Return Home and retry.');return
        categories,results=data;self.set_catalog_groups(self.kind,categories);self.load(preserve_selection=False,prefetched=results)
    def filter_key(self):
        return browse_filter_key(self.kind,self.groups.currentData(),self.search.text(),self.favs.isChecked())
    def commit_search(self):
        self.search_timer.stop()
        if self.kind!='home' and self.filter_key()!=self.loaded_filter:self.reset_page()
    def reset_page(self,*_):
        self.search_timer.stop()
        if self.kind!='home' and not self.catalog_loading:self.offset=0;self.load(preserve_selection=False)
    def move(self,d):
        if self.search_timer.isActive():
            changed=self.filter_key()!=self.loaded_filter;self.commit_search()
            if changed:return
        old=self.offset;self.offset=page_offset(old,d,self.has_more)
        if self.offset==old:return
        self.load(preserve_selection=False)
        if d>0 and not self.rows:self.offset=old;self.load()
    def load(self,previous_id=None,*,preserve_selection=True,prefetched=None):
        if self.catalog_loading:self.cancel_catalog_entry()
        old=self.selected()
        previous_id=page_selection(previous_id,old,preserve_selection)
        self.loaded_filter=self.filter_key()
        results=prefetched if prefetched is not None else self.lib.page(self.kind,self.groups.currentData() or '',self.search.text(),self.favs.isChecked(),self.offset,101)
        table_block=QSignalBlocker(self.table);poster_block=QSignalBlocker(self.posters)
        self.rows,self.has_more=split_page(results);self.prev_page.setEnabled(self.offset>0);self.next_page.setEnabled(self.has_more)
        self.guide.chosen=-1;self.guide.selected_time=None;self.guide_scroll.verticalScrollBar().setValue(0);self.desc.clear();self.catalog_title.clear();self.catalog_description.clear();self.table.clearSelection();self.table.setCurrentCell(-1,-1);self.table.setRowCount(len(self.rows) if self.kind=='live' else 0);self.empty_prompt.setVisible(not self.rows and not self.lib.sources())
        schedules={} # Compact table schedules are filled once in refresh_guide.
        for i,row in enumerate(self.rows if self.kind=='live' else []):
            id,name,grp,tvg,desc,fav=row;current,nxt=schedules.get(tvg,('',''))
            for j,v in enumerate([('★ ' if fav else '')+name,current or '—',nxt or '—']):self.table.setItem(i,j,QTableWidgetItem(v))
        self.art_tiles={};self.posters.clear();self.art_urls={}
        if self.kind!='live':
            self.art_urls=self.lib.artwork(r[0] for r in self.rows)
            for r in self.rows:
                tile=QListWidgetItem(('★ ' if r[5] else '')+r[1]);tile.setData(Qt.ItemDataRole.UserRole,r[0]);tile.setToolTip(html.escape(r[1]));self.posters.addItem(tile)
            self.art_tiles=artwork_index((self.art_urls.get(self.posters.item(i).data(Qt.ItemDataRole.UserRole)),self.posters.item(i)) for i in range(self.posters.count()))
            self.artwork.request(self.art_tiles);self.art_priority_timer.start()
        else:
            self.art_urls=self.lib.artwork(r[0] for r in self.rows);self.guide.set_logos(self.art_urls);self.artwork.request([u for u in self.art_urls.values() if u])
        del table_block,poster_block
        self.refresh_guide();
        if self.rows:
            selected_index=selection_index(self.rows,previous_id)
            if self.kind=='live':
                if not self.table.isHidden():self.table.selectRow(selected_index)
                else:self.guide.choose(selected_index)
            else:self.posters.setCurrentRow(selected_index)
        if not self.rows:self.describe()
        self.page_label.setText(f'{self.offset+1}–{self.offset+len(self.rows)}'+('  •  More available' if self.has_more else '  •  End of results') if self.rows else 'No matching titles')
    def auto_refresh_guide(self,now):
        if self.multi_selection is not None:return
        if not due(now,self.guide_deadline,library_operation_busy(self.job,self.backup_job,self.restore_job)):return
        self.guide_deadline=next_deadline(now,'empty')
        sources=self.lib.guide_sources()
        if sources:
            self.auto_guide_job=True
            self.start_import('guide_auto',list(dict.fromkeys(url for _,url in sources)),'Guide')
    def refresh_provider_guide(self):
        if library_operation_busy(self.job,self.backup_job,self.restore_job):return
        sources=self.lib.guide_sources()
        if not sources:
            self.settings_action('Import guide URL');return
        self.start_import('guide_auto',list(dict.fromkeys(url for _,url in sources)),'Guide')
    def shift_guide(self,delta):
        self.guide.selected_time=None;self.guide_offset=max(-86400,min(7*86400,self.guide_offset+delta)) if delta else 0
        self.refresh_guide()
        if self.guide.chosen>=0 and not self.guide_scroll.isHidden():self.guide.choose(self.guide.chosen,at=guide_description_time(int(time.time()),self.guide.start,self.guide.end,self.guide_offset) if self.guide_offset else None)
    def guide_select(self,i,description):
        with QSignalBlocker(self.table):self.table.selectRow(i)
        if self.multi_selection is None:self.describe_live(i)
        bar=self.guide_scroll.verticalScrollBar();bar.setValue(guide_scroll_target(bar.value(),self.guide_scroll.viewport().height(),self.guide.header,self.guide.row_height,i))
    def describe_live(self,i):
        if not 0<=i<len(self.rows):self.desc.clear();return
        row=self.rows[i];now=int(time.time());at=self.guide.cursor_time(now) if not self.guide_scroll.isHidden() else now
        if at is None:at=now
        from program_info401 import format_program
        text=format_program(row[1],row[4],self.lib.guide_window([row[3]],at,at+10800).get(row[3],()),at)
        if self.desc.text()!=text:self.desc.setText(text);self.desc_scroll.verticalScrollBar().setValue(0)
        self.desc.setToolTip(html.escape(text))
    def refresh_guide(self):
        if self.kind!='live':return
        now=int(time.time());start=now-now%1800+self.guide_offset;end=start+10800
        self.guide_label.setText(time.strftime('%a %b %d · %I:%M %p',time.localtime(start)))
        self.guide_now.setEnabled(self.guide_offset!=0)
        self.last_guide_minute=now//60
        if not self.table.isHidden():
            schedules=self.lib.now_next_many([r[3] for r in self.rows],now)
            for i,row in enumerate(self.rows):
                for j,text in enumerate(schedules.get(row[3],('','')),1):
                    cell=self.table.item(i,j)
                    if cell is not None and cell.text()!=(text or '—'):cell.setText(text or '—')
            self.describe()
        if not self.guide_scroll.isHidden():
            self.guide.set_data(self.rows,self.lib.guide_window([r[3] for r in self.rows],start,end),start,end,self.item[0] if self.item else None)
            if self.multi_selection is None and 0<=self.guide.chosen<len(self.rows):
                self.describe_live(self.guide.chosen)
    def selected(self):
        if self.kind=='home':return None
        r=(self.table.currentRow() if not self.table.isHidden() else self.guide.chosen) if self.kind=='live' else self.posters.currentRow();return self.rows[r] if 0<=r<len(self.rows) else None
    def prioritize_posters(self):
        if self.kind not in ('movies','series') or not self.posters.isVisible():return
        if QApplication.activeModalWidget() is not None:return
        viewport=self.posters.viewport().rect();visible=[]
        for i in range(self.posters.count()):
            tile=self.posters.item(i)
            if self.posters.visualItemRect(tile).intersects(viewport):
                url=self.art_urls.get(tile.data(Qt.ItemDataRole.UserRole))
                if url:visible.append(url)
        self.artwork.prioritize(visible)
    def art_ready(self,url,pix):
        tiles=self.art_tiles.get(url,())
        if tiles:
            icon=QIcon(pix)
            for tile in tiles:tile.setIcon(icon)
        if self.kind=='live':self.guide.set_logo(url,pix)
    def details(self):
        if self.search_timer.isActive() and self.filter_key()!=self.loaded_filter:
            self.commit_search();return
        r=self.selected()
        if not r:return
        if self.kind=='live':
            now=self.guide.cursor_time() if not self.guide_scroll.isHidden() else int(time.time());programs=self.lib.guide_window([r[3]],now,now+10800).get(r[3],[])
            d=QDialog(self);d.setWindowTitle('Program information');d.resize(640,420);layout=QVBoxLayout(d)
            title=QLabel(r[1]);title.setTextFormat(Qt.TextFormat.PlainText);title.setObjectName('mediaTitle');layout.addWidget(title)
            text=QLabel('\n\n'.join(time.strftime('%I:%M %p',time.localtime(a))+' — '+name+'\n'+(description or '') for a,b,name,description in programs) or 'No program schedule available.');text.setTextFormat(Qt.TextFormat.PlainText);text.setWordWrap(True);scroll=QScrollArea();scroll.setWidgetResizable(True);scroll.setWidget(text);layout.addWidget(scroll,1)
            layout.addWidget(self.button('Play channel',lambda:(d.accept(),self.play_id(r[0]))));layout.addWidget(self.button('Close',d.reject));d.exec();return
        d=QDialog(self);d.setWindowTitle('Title details');d.resize(max(720,self.width()-100),max(500,self.height()-100));d.setWindowState(d.windowState() | Qt.WindowState.WindowMaximized);layout=QVBoxLayout(d);layout.setContentsMargins(32,24,32,24);d.setWindowTitle('Elite Vision • '+r[1])
        title=QLabel(r[1]);title.setTextFormat(Qt.TextFormat.PlainText);title.setWordWrap(True);title.setObjectName('mediaTitle');layout.addWidget(title)
        picture=QLabel();picture.setAlignment(Qt.AlignmentFlag.AlignCenter);picture.setMinimumHeight(180);picture.setMaximumHeight(260);layout.addWidget(picture);picture.hide()
        artwork_url=None
        original_artwork=list(self.art_tiles)
        def show_picture(url,pix):
            if url and url==artwork_url and pix is not None:
                picture.setPixmap(pix.scaled(460,250,Qt.AspectRatioMode.KeepAspectRatio,Qt.TransformationMode.SmoothTransformation));picture.show()
        category=QLabel(r[2] or ('TV Series' if self.kind=='series' else 'Movie'));category.setTextFormat(Qt.TextFormat.PlainText);category.setObjectName('eyebrow');layout.addWidget(category)
        desc=QLabel(r[4] or 'No description supplied by playlist.');desc.setTextFormat(Qt.TextFormat.PlainText);desc.setWordWrap(True);scroll=QScrollArea();scroll.setWidgetResizable(True);scroll.setWidget(desc);layout.addWidget(scroll,1)
        choice=QComboBox();choice.addItem('Selected title',r[0]);episodes=self.lib.episodes(r[0]) if self.kind=='series' else []
        if episodes:
            seasons=season_options(episodes);season_box=QComboBox()
            for season in seasons:season_box.addItem(f'Season {season}',season)
            def fill_episodes(*_):
                choice.clear()
                for ep,ident,label in seasons.get(season_box.currentData(),[]):choice.addItem(f'Episode {ep} — {label}',ident)
            season_box.setCurrentIndex(max(0,season_box.findData(selected_season(seasons,r[0]))));fill_episodes();choice.setCurrentIndex(max(0,choice.findData(r[0])));season_box.currentIndexChanged.connect(fill_episodes)
            form=QFormLayout();form.addRow('Season',season_box);form.addRow('Episode',choice);layout.addLayout(form)
        b=QDialogButtonBox(QDialogButtonBox.StandardButton.Ok|QDialogButtonBox.StandardButton.Cancel);b.button(QDialogButtonBox.StandardButton.Ok).setText('Play');b.button(QDialogButtonBox.StandardButton.Cancel).setText('Back to titles');b.accepted.connect(d.accept);b.rejected.connect(d.reject);layout.addWidget(b)
        def update_detail(*_):
            nonlocal artwork_url
            item=self.lib.item(choice.currentData()) if choice.currentData() is not None else None
            b.button(QDialogButtonBox.StandardButton.Ok).setEnabled(item is not None)
            if item:
                title.setText(item[2])
                new_url=self.lib.artwork([item[0]]).get(item[0]) or self.art_urls.get(r[0])
                if new_url!=artwork_url:
                    artwork_url=new_url;picture.clear();picture.hide()
                    show_picture(artwork_url,self.artwork.cache.get(artwork_url))
                    self.artwork.request(([artwork_url] if artwork_url else [])+original_artwork)
                desc.setText(item[5] or 'No description supplied by playlist.')
                b.button(QDialogButtonBox.StandardButton.Ok).setText(resume_label(self.resume_queue.position(item[0],item[4])))
        layout.addWidget(self.button('Save offline',lambda:save_dialog(d,self.lib.item(choice.currentData())[3],self.lib.item(choice.currentData())[2]) if choice.currentData() is not None and self.lib.item(choice.currentData()) else None))
        self.artwork.ready.connect(show_picture)
        try:
            choice.currentIndexChanged.connect(update_detail);update_detail();accepted=d.exec()
        finally:
            self.artwork.ready.disconnect(show_picture);self.artwork.request(original_artwork)
        if accepted and choice.currentData() is not None:self.play_id(choice.currentData())
    def describe(self,*_):
        r=self.selected();description=r[4] or '' if r else ''
        if r and self.kind=='live' and not self.table.isHidden():
            self.describe_live(self.table.currentRow());return
        self.desc.setText(description);self.desc.setToolTip(html.escape(description))
        if self.kind in ('movies','series'):
            self.art_priority_timer.start()
            self.catalog_title.setText(r[1] if r else 'No matching titles');self.catalog_description.setText((r[4] or 'No description supplied by playlist.') if r else '');self.catalog_description.setToolTip(html.escape(r[4] or '') if r else '')
    def favorite(self):
        r=self.selected()
        if library_operation_busy(self.job,self.backup_job,self.restore_job):QMessageBox.information(self,'Library','Finish the current library operation before changing favorites.');return
        if r:self.lib.favorite(r[0]);self.load(r[0]);
        while not self.rows and self.offset:
            self.offset=previous_results_offset(self.offset);self.load(preserve_selection=False)
    def playlist(self,refresh=None):
        if isinstance(refresh,bool):refresh=None
        if library_operation_busy(self.job,self.backup_job,self.restore_job):QMessageBox.information(self,'Import','Finish the current library operation first.');return
        d=QDialog(self);d.setWindowTitle('+ Playlists');d.resize(440,280);layout=QVBoxLayout(d);heading=QLabel('+ Playlists');heading.setObjectName('mediaTitle');layout.addWidget(heading);selected=[]
        for name in ['Xtream Codes','M3U URL','M3U / M3U8 File']:
            b=self.button(name+'  ›',lambda checked=False,n=name:(selected.append(n),d.accept()));b.setObjectName('flatOption');layout.addWidget(b)
        layout.addWidget(self.button('Back',d.reject))
        if not d.exec() or not selected:return
        mode=selected[0]
        if mode=='M3U / M3U8 File':
            path,_=QFileDialog.getOpenFileName(self,'Open playlist','','Playlists (*.m3u *.m3u8 *.txt *.gz);;All files (*)')
            if path:self.start_import('file',path,Path(path).stem,refresh)
        elif mode=='M3U URL':
            url,ok=QInputDialog.getText(self,'M3U URL','Playlist URL (HTTPS preferred)')
            if ok:
                url=url.strip()
                if valid_url(url) and url.startswith(('http://','https://')):self.start_import('url',url,'M3U playlist',refresh)
                else:QMessageBox.warning(self,'Invalid playlist','Enter a valid HTTP or HTTPS playlist URL.')
        else:
            d=QDialog(self);d.setWindowTitle('Xtream Codes');f=QFormLayout(d);server=QLineEdit();user=QLineEdit();pw=QLineEdit();pw.setEchoMode(QLineEdit.EchoMode.Password);f.addRow('Server',server);f.addRow('Username',user);f.addRow('Password',pw);f.addRow(QLabel('Use HTTPS. Stream URLs may contain credentials and are stored locally.'));b=QDialogButtonBox(QDialogButtonBox.StandardButton.Ok|QDialogButtonBox.StandardButton.Cancel);b.accepted.connect(d.accept);b.rejected.connect(d.reject);f.addRow(b)
            if d.exec():
                try:self.start_import('url',xtream_url(server.text(),user.text(),pw.text()),'Xtream playlist',refresh)
                except ValueError:QMessageBox.warning(self,'Invalid source','Check server address and credentials.')
    def manage_playlists435(self):
        d=QDialog(self);d.setWindowTitle('Manage Playlists');d.resize(560,390)
        layout=QVBoxLayout(d);layout.setContentsMargins(24,16,24,16)
        title=QLabel('Manage Playlists');title.setObjectName('mediaTitle');layout.addWidget(title)
        sources=self.lib.sources();summary=QLabel(f'{len(sources)} saved playlists');layout.addWidget(summary)
        for label,fn in (('Refresh playlist',self.refresh_playlist),('Remove playlist',lambda:self.settings_action('Remove playlist'))):
            b=self.button(label,lambda checked=False,task=fn:(d.accept(),task()));b.setObjectName('flatOption');b.setMinimumHeight(48);b.setEnabled(bool(sources));layout.addWidget(b)
        add=self.button('Add playlist',lambda:(d.accept(),self.playlist()));add.setObjectName('flatOption');add.setMinimumHeight(48);layout.addWidget(add);layout.addStretch(1);b=self.button('Back',d.reject);b.setObjectName('flatOption');layout.addWidget(b);d.exec()
    def refresh_playlist(self):
        if library_operation_busy(self.job,self.backup_job,self.restore_job):QMessageBox.information(self,'Import','Finish the current library operation first.');return
        sources=self.lib.sources();labels=[f'{n} ({i})' for i,n in sources]
        if not labels:QMessageBox.information(self,'Refresh playlist','Connect a playlist first.');return
        label,ok=QInputDialog.getItem(self,'Refresh playlist','Choose a playlist to refresh',labels,0,False)
        if not ok:return
        ident,name=sources[labels.index(label)];saved=self.lib.source_input(ident)
        if QMessageBox.question(self,'Refresh playlist','Replace this playlist’s contents? Matching stream URLs retain favorites and resume positions; removed streams will be deleted.')!=QMessageBox.StandardButton.Yes:return
        if saved:self.start_import(saved[0],saved[1],name,ident)
        else:self.playlist(ident)
    def start_import(self,mode,value,name,refresh=None):
        if library_operation_busy(self.job,self.backup_job,self.restore_job):QMessageBox.information(self,'Import','Finish the current library operation first.');return
        self.home_summary.setText('Importing playlist or guide…');self.job=ImportThread(self.dbpath,mode,value,name,refresh);self.job.done.connect(self.import_done);self.job.failed.connect(self.import_failed);self.job.finished.connect(self.import_finished);self.job.cancelled.connect(self.import_cancelled);self.cancel_button.setEnabled(True);self.import_activity('Refreshing library…' if mode not in ('guide','guide_auto','guide_url') else 'Refreshing TV guide…');self.job.start()
    def import_done(self,n):
        if self.job and self.job.mode in ('guide','guide_url','guide_auto'):
            self.refresh_guide()
        else:
            was_empty=self.kind=='live' and not self.rows
            if self.job and self.job.refresh is not None:
                if self.item:
                    updated=refreshed_playback(self.item,self.lib.item(self.item[0]))
                    if updated is None:self.stop()
                    else:self.item=updated;self.title.setText(updated[2])
                if self.previous_live is not None:
                    previous=self.lib.item(self.previous_live)
                    if not previous or previous[1]!='live':self.previous_live=None
            if self.kind=='home':self.show_home()
            else:self.reload_catalog()
            target=import_live_target(self.kind,was_empty,self.item is not None,self.pref('live_autoplay')=='On',self.rows)
            if target is not None:self.play_id(target)
        message=f'Imported {n:,} entries'
        if self.job and self.job.mode=='guide_auto':
            message=f'Guide: {n:,} programmes from {self.job.guide_success} source(s); {self.job.guide_failed} unavailable.'
        if self.job and self.job.mode=='guide_auto':self.guide_deadline=next_deadline(time.monotonic(),'success' if not self.job.guide_failed else 'failure')
        elif self.job and self.job.mode not in ('guide','guide_url'):self.guide_deadline=time.monotonic()+5
        self.statusBar().showMessage(message,10000)
    def reload_catalog(self):
        """Refresh data without navigating away or resetting active playback."""
        selected=self.selected();ident=selected[0] if selected else None
        previous=self.groups.currentData() or '';categories=self.lib.groups(self.kind)
        category=retained_category(categories,previous)
        self.groups.blockSignals(True);self.category_rail.blockSignals(True)
        self.groups.clear();self.groups.addItem('All Channels' if self.kind=='live' else 'All Titles','')
        for g in categories:self.groups.addItem(g,g)
        index=max(0,self.groups.findData(category));self.groups.setCurrentIndex(index)
        self.category_rail.clear();self.category_rail.addItems([self.groups.itemText(i) for i in range(self.groups.count())]);
        for i in range(self.category_rail.count()):self.category_rail.item(i).setToolTip(html.escape(self.category_rail.item(i).text()))
        self.category_rail.setCurrentRow(index)
        self.groups.blockSignals(False);self.category_rail.blockSignals(False)
        if category!=previous:self.offset=0
        self.load(ident)
        if not self.rows and self.offset:self.offset=0;self.load(ident)
    def import_failed(self,msg):
        self.statusBar().showMessage(msg,15000)
        if self.job and self.job.mode=='guide_auto':self.guide_deadline=next_deadline(time.monotonic(),'failure')
        if not self.auto_guide_job:self.update_panel('Import failed',msg,('Close',))
    def cancel_import(self):
        if self.job:self.job.requestInterruption();self.cancel_button.setEnabled(False);self.home_summary.setText('Cancelling import…');self.import_activity('Cancelling import…')
    def import_cancelled(self):
        self.statusBar().showMessage('Import cancelled; previous library retained.',10000)
        if self.job and self.job.mode=='guide_auto':self.guide_deadline=next_deadline(time.monotonic(),'cancelled')
        if not self.auto_guide_job:self.update_panel('Import cancelled','No partial import was saved.',('Close',))
    def import_finished(self):
        self.auto_guide_job=False;self.job.deleteLater();self.job=None;self.cancel_button.hide();self.import_strip.hide();self.statusBar().hide();self.flush_resumes();self.topbar.setVisible(self.kind!='home');self.home_summary.setText('' if self.lib.sources() else 'Connect your playlist to get started.')
    def settings(self):
        # Android 4062 uses a full-page section rail, a right-hand option pane,
        # and a Back action in the header. Keep native file/track pickers where needed.
        d=QDialog(self);section={'live':'Live TV','movies':'Movies','series':'TV Series'}.get(self.kind,'Elite Vision');d.setWindowTitle(section+' Settings');d.resize(max(720,self.width()-32),max(480,self.height()-32));d.setObjectName('settingsPage410');outer=QVBoxLayout(d);outer.setContentsMargins(14,8,14,8);outer.setSpacing(8)
        header=QHBoxLayout();heading=QLabel(section+' Settings');heading.setObjectName('mediaTitle');header.addWidget(heading,1);back=self.button('Back',d.accept);back.setObjectName('flatOption');header.addWidget(back);outer.addLayout(header)
        body=QHBoxLayout();body.setSpacing(16);outer.addLayout(body,1);rail=QListWidget();rail.setObjectName('settingsRail410');rail.setWordWrap(True);rail.setFixedWidth(max(210,min(380,int(self.width()*.30))));body.addWidget(rail);right=QVBoxLayout();right.setSpacing(6);body.addLayout(right,1);category_heading=QLabel();category_heading.setObjectName('mediaTitle');right.addWidget(category_heading);pages=QStackedWidget();right.addWidget(pages,1)
        def note(layout,text):
            label=QLabel(text);label.setWordWrap(True);label.setTextFormat(Qt.TextFormat.PlainText);layout.addWidget(label)
        def action(layout,label,fn,leave=True):
            def run(checked=False):
                if leave:d.accept()
                fn()
            button=self.button(label,run);button.setObjectName('flatOption');button.setMinimumHeight(54);layout.addWidget(button);return button
        def preference(layout,key,label):
            note(layout,label);combo=QComboBox();combo.addItems(OPTIONS[key]);combo.setCurrentText(self.pref(key));combo.currentTextChanged.connect(lambda value,k=key:self.save_preferences({k:combo}));layout.addWidget(combo);return combo
        def standard(layout,labels):
            for label in labels:action(layout,label,lambda a=label:self.settings_action(a))
        for name in settings_sections(self.kind):
            item=QListWidgetItem(name);item.setSizeHint(QSize(0,54));rail.addItem(item);scroll=QScrollArea();scroll.setWidgetResizable(True);scroll.setFrameShape(QScrollArea.Shape.NoFrame);widget=QWidget();layout=QVBoxLayout(widget);layout.setContentsMargins(22,8,8,8);layout.setSpacing(5);scroll.setWidget(widget);pages.addWidget(scroll)
            if name=='TV Guide':
                standard(layout,['EPG diagnostics']);action(layout,'Scheduled recordings',self.dvr.show);action(layout,'Previous channel',self.previous_channel);action(layout,'Play / Pause',self.toggle);action(layout,'Stop playback',self.stop);action(layout,'TV Layout   ›',self.view_options);standard(layout,['Refresh Guide','Playlist guide sources','Import guide URL','Import XMLTV guide','Return to Current Time','Favorites']);preference(layout,'live_autoplay','Start first channel');guide_colors=preference(layout,'guide_color','Guide color style (independent of app theme)');action(layout,'Restore default guide colors',lambda:guide_colors.setCurrentText(DEFAULTS['guide_color']),False)
            elif name=='Channels':
                note(layout,'Browse categories and favorite titles. Firestick hidden-content management is not implemented on Windows.');action(layout,'Show / hide category panel',self.toggle_categories);standard(layout,['Favorites']);action(layout,'Toggle favorite for selected title',self.favorite)
            elif name=='Playback':
                standard(layout,['Audio track','Subtitle track']);note(layout,'Volume');slider=QSlider(Qt.Orientation.Horizontal);slider.setRange(0,100);slider.setValue(self.pref('volume'));slider.valueChanged.connect(self.vol.setValue);layout.addWidget(slider);note(layout,'Windows uses its own playback backend; Android picture-quality and buffer presets are not available.')
            elif name=='Diagnostics':
                standard(layout,['Playback diagnostics']+(['EPG diagnostics'] if self.kind=='live' else []))
            elif name in ('Movies','TV Series'):
                action(layout,'Display layout',self.view_options);preference(layout,'poster_size','Poster layout');note(layout,'Trailer autoplay and Firestick sorting controls are not implemented on Windows.')
            elif name=='Personalization':
                theme=preference(layout,'theme','Theme Colors — choose from 40 palettes');theme.setObjectName('themeColorPicker461')
                swatches=QGridLayout();swatches.setSpacing(6);layout.addLayout(swatches)
                for i,(palette,colors) in enumerate(THEMES.items()):
                    swatch=QPushButton(palette);swatch.setMinimumHeight(38);swatch.setToolTip(palette);swatch.setStyleSheet(f'QPushButton{{background:{colors[1]};color:#eef3fa;border:2px solid {colors[3]};border-radius:5px;}} QPushButton:hover,QPushButton:focus{{border:2px solid white;}}');swatch.clicked.connect(lambda checked=False,value=palette:theme.setCurrentText(value));swatches.addWidget(swatch,i//4,i%4)
                theme.currentTextChanged.connect(lambda value:d.setStyleSheet(style_for(STYLE,value)));startup=preference(layout,'startup','Startup screen');action(layout,'Restore personalization defaults',lambda:(theme.setCurrentText(DEFAULTS['theme']),startup.setCurrentText(DEFAULTS['startup'])),False)
            elif name=='Playlists':
                action(layout,'+ Playlist',self.playlist);action(layout,'Manage Playlists',self.manage_playlists435)
            elif name=='Help & Maintenance':
                action(layout,'Tutorials',self.tutorials);standard(layout,['Back up library','Restore library']);action(layout,'Clean old update downloads',self.clean_update_downloads);note(layout,'Elite Vision Windows '+str(CURRENT))
            elif name=='App Update':
                note(layout,'Installed version: '+str(CURRENT));note(layout,'Update & Restart downloads and checks the configured release, then restarts when idle. Only continue if you trust the configured publisher.');action(layout,UPDATE_ACTION_LABEL,lambda:(d.accept(),self.update_info()))
            elif name=='Personal Media':
                action(layout,'Elite Offline',lambda:offline_menu(self));action(layout,'Scheduled recordings',self.dvr.show)
            elif name=='Network':note(layout,'Use your device VPN app for encrypted connections.')
            elif name=='Account & License':
                from sandbox_membership import configured
                sandbox=configured()
                if sandbox is None:note(layout,name+' is not implemented on Windows yet.')
                else:
                    from sandbox_membership_ui import show_preview
                    note(layout,'Sandbox test account preview only. No payment or sign-in is required for playback. Use an already verified test account.')
                    for label,mode in (('Choose membership (sandbox)','checkout'),('Membership status (sandbox)','status'),('Manage / cancel membership (sandbox)','manage')):
                        action(layout,label,lambda m=mode:show_preview(self,sandbox,m))
            else:note(layout,name+' is not implemented on Windows yet.')
            layout.addStretch(1)
        def select(row):
            if row>=0:pages.setCurrentIndex(row);category_heading.setText(rail.item(row).text())
        rail.currentRowChanged.connect(select);rail.setCurrentRow(0);rail.setFocus()
        def first_option():
            page=pages.currentWidget()
            if page is None:return
            for control in page.findChildren(QWidget):
                if isinstance(control,(QPushButton,QComboBox,QSlider)) and control.isEnabled() and control.isVisible():control.setFocus();break
        right_key=QShortcut(QKeySequence('Right'),rail);right_key.setContext(Qt.ShortcutContext.WidgetShortcut);right_key.activated.connect(first_option)
        for control in pages.findChildren(QPushButton):
            left_key=QShortcut(QKeySequence('Left'),control);left_key.setContext(Qt.ShortcutContext.WidgetShortcut);left_key.activated.connect(rail.setFocus)
        back_key=QShortcut(QKeySequence('Escape'),d);back_key.activated.connect(d.reject)
        d.exec()
    def clean_update_downloads(self):
        from update_storage import candidates,clean
        if self.update_job or self.download_job or self.update_pending_path or self.update_handoff:
            QMessageBox.information(self,'Storage maintenance','Finish the current update first.');return
        root=Path(self.dbpath).parent
        try:count=len(candidates(root,CURRENT))
        except OSError:QMessageBox.warning(self,'Storage maintenance','Could not inspect old update downloads.');return
        if not count:
            QMessageBox.information(self,'Storage maintenance','No older successful update downloads to clean.');return
        if QMessageBox.question(self,'Storage maintenance',f'Remove {count} old update packages or extracted application copies? Current installation, playlists, offline media and installation logs are kept.')!=QMessageBox.StandardButton.Yes:return
        if self.update_job or self.download_job or self.update_pending_path or self.update_handoff:return
        try:removed,failed=clean(root,CURRENT)
        except OSError:QMessageBox.warning(self,'Storage maintenance','Could not finish cleanup.');return
        QMessageBox.information(self,'Storage maintenance',f'Removed {removed} old items. {failed} could not be removed.')
    def start_backup(self):
        if library_operation_busy(self.job,self.backup_job,self.restore_job):
            QMessageBox.information(self,'Library backup','Finish the current library operation first.');return
        self.save_position();self.flush_resumes()
        if QMessageBox.question(self,'Library backup','A backup includes playlist addresses and may contain provider credentials. Store it privately. Continue?')!=QMessageBox.StandardButton.Yes:return
        path,_=QFileDialog.getSaveFileName(self,'Save a new library backup',str(Path.home()/('EliteVision-library-'+time.strftime('%Y%m%d-%H%M%S')+'.sqlite3')),'SQLite backup (*.sqlite3)')
        if not path:return
        self.backup_job=BackupThread(self.dbpath,path,self);self.backup_progress=QProgressDialog('Backing up library…','Cancel',0,0,self);self.backup_progress.setAutoClose(False);self.backup_progress.setAutoReset(False)
        self.backup_progress.canceled.connect(self.backup_job.requestInterruption)
        self.backup_job.done.connect(self.backup_done);self.backup_job.failed.connect(self.backup_failed);self.backup_job.cancelled.connect(self.backup_cancelled);self.backup_job.finished.connect(self.backup_finished);self.backup_progress.show();self.backup_job.start()
    def restore_backup(self):
        if any(x is not None for x in (self.backup_job,self.job,self.update_job,self.download_job,self.restore_job)):
            QMessageBox.information(self,'Restore library','Finish the current library operation first.');return
        path,_=QFileDialog.getOpenFileName(self,'Choose Elite Vision backup','','SQLite backup (*.sqlite3);;All files (*)')
        if not path:return
        if QMessageBox.question(self,'Restore library','Replace the current library, favorites, guide and watch history with this backup? Playback will stop. A safety backup of the current library will be kept.')!=QMessageBox.StandardButton.Yes:return
        import uuid
        safety=Path(self.dbpath).with_name('before-restore-'+uuid.uuid4().hex+'.sqlite3')
        self.stop(refresh=False);self.flush_resumes();self.previous_live=None;self.resume_queue.pending.clear();self.search_timer.stop()
        self.tick.stop();self.persist.stop()
        worker=RestoreThread(path,self.dbpath,safety,self);self.restore_job=worker
        dialog=RestoreDialog(worker,self)
        try:
            QTimer.singleShot(0,worker.start);dialog.exec();worker.wait();outcome=worker.outcome
        finally:
            self.restore_job=None;dialog.deleteLater();worker.deleteLater();self.tick.start();self.persist.start()
        if outcome=='cancelled':
            QMessageBox.information(self,'Restore library','Restore cancelled. The current library was retained.');return
        if outcome!='restored':
            QMessageBox.warning(self,'Restore library','Restore failed. Check that this is an Elite Vision backup and that sufficient disk space is available.');return
        self.rows=[];self.show_home()
        QMessageBox.information(self,'Restore library',f'Library restored. Previous library backup saved privately at:\n{safety}')
    def backup_done(self,path):
        self.backup_progress.hide();QMessageBox.information(self,'Library backup','Verified library backup saved. Keep this file private.')
    def backup_failed(self):
        self.backup_progress.hide();QMessageBox.warning(self,'Library backup','Backup failed. Choose a new filename and check available storage.')
    def backup_cancelled(self):
        self.backup_progress.hide();self.statusBar().showMessage('Backup cancelled; existing backups retained.',10000)
    def backup_finished(self):
        self.backup_progress.deleteLater();self.backup_job.deleteLater();self.backup_job=None
    def save_preferences(self,choices):
        for key,combo in choices.items():self.prefs.setValue(key,normalize(key,combo.currentText()))
        self.prefs.sync();self.apply_preferences()
    def settings_action(self,action):
        if action=='Favorites':self.favs.setChecked(not self.favs.isChecked())
        elif action=='Return to Current Time':self.shift_guide(0)
        elif action=='Refresh Guide':self.refresh_provider_guide()
        elif action=='EPG diagnostics':
            count=self.lib.db.execute('SELECT count(*) FROM guide').fetchone()[0];matched=self.lib.db.execute("SELECT count(*) FROM media WHERE kind='live' AND EXISTS(SELECT 1 FROM guide WHERE channel=media.tvg)").fetchone()[0]
            QMessageBox.information(self,'EPG diagnostics',f'{count:,} stored programmes\n{matched:,} live channels with matching guide IDs\n{len(self.lib.guide_sources())} detected guide addresses')
        elif action=='Import XMLTV guide':
            path,_=QFileDialog.getOpenFileName(self,'XMLTV guide','','XMLTV (*.xml *.gz);;All files (*)')
            if path:self.start_import('guide',path,'Guide')
        elif action=='Import guide URL':
            url,ok=QInputDialog.getText(self,'XMLTV guide URL','HTTPS XMLTV or XMLTV.gz URL')
            if ok and valid_url(url) and url.startswith(('http://','https://')):self.start_import('guide_url',url,'Guide')
        elif action=='Playlist guide sources':
            sources=self.lib.guide_sources()
            if not sources:QMessageBox.information(self,'Guide sources','No XMLTV addresses were declared in imported playlists. You can enter a guide URL manually.');return
            # Do not expose credential-bearing query strings in the selection dialog.
            labels=[f'{name} — Guide {i+1}' for i,(name,url) in enumerate(sources)]
            label,ok=QInputDialog.getItem(self,'Playlist guide sources','Select a guide to import (refreshes matching channels)',labels,0,False)
            if ok:self.start_import('guide_url',sources[labels.index(label)][1],'Guide')
        elif action=='Refresh playlist':self.refresh_playlist()
        elif action=='Back up library':self.start_backup()
        elif action=='Restore library':self.restore_backup()
        elif action=='Remove playlist':
            sources=self.lib.sources();labels=[f'{n} ({i})' for i,n in sources]
            if not labels:return
            label,ok=QInputDialog.getItem(self,'Remove playlist','Playlist',labels,0,False)
            if ok and QMessageBox.question(self,'Remove playlist','Remove this local library?')==QMessageBox.StandardButton.Yes:
                if library_operation_busy(self.job,self.backup_job,self.restore_job):QMessageBox.information(self,'Library','Finish the current library operation first.');return
                self.stop();self.previous_live=None;self.lib.remove_source(sources[labels.index(label)][0]);self.reload_catalog() if self.kind!='home' else self.show_home()
        elif action=='Playback diagnostics':QMessageBox.information(self,'Playback health',self.diag.text())
        else:
            audio=action=='Audio track';tracks=self.player.audioTracks() if audio else self.player.subtitleTracks()
            active=self.player.activeAudioTrack() if audio else self.player.activeSubtitleTrack()
            if not tracks:QMessageBox.information(self,action,'No tracks available in this stream.');return
            descriptions=[str(t.stringValue(QMediaMetaData.Key.Title) or t.stringValue(QMediaMetaData.Key.Language) or '') for t in tracks]
            labels,index=track_options(descriptions,active);label,ok=QInputDialog.getItem(self,action,'Track',labels,index,False)
            if ok:(self.player.setActiveAudioTrack if audio else self.player.setActiveSubtitleTrack)(labels.index(label)-1)
    def multiscreen(self):
        if self.kind!='live':return
        if self.search_timer.isActive():self.commit_search()
        if self.restore_job is not None or self.backup_job is not None:
            self.update_panel('Multiscreen','Finish the current backup or restore first.',('Close',));return
        if not self.rows:
            self.update_panel('Multiscreen','No channels are available in this guide yet. Try another category or wait for the first playlist import.',('Close',));return
        if self.multi_selection is not None:return
        row=self.selected();self.multi_selection=FlexibleGuideSelection();self.multi_return=multiscreen_return_target(self.item,self.requested,self.pending)
        self.apply_live_view();self.refresh_guide();
        if self.rows:self.guide.choose(selection_index(self.rows,row[0] if row else None))
        self.multi_button.show();self.multi_pick_bar.show();self.guide.set_picking(True,{});self.refresh_multi_hint();self.guide.setFocus()
    def refresh_multi_hint(self):
        selection=self.multi_selection
        if selection is None:return
        self.multi_hint.setText(f'Multi-Screen · {len(selection.ids)} / 4 selected. Choose 2–4 channels, then Start. Click again to remove.')
        self.multi_start.setEnabled(selection.complete);self.multi_clear.setEnabled(bool(selection.ids))
        self.guide.set_picking(True,selection.marks)
    def clear_multi_selection(self,checked=False):
        if self.multi_selection is None:return
        self.multi_selection.clear();self.refresh_multi_hint();self.guide.setFocus()
    def cancel_multiscreen(self,checked=False,*,restore=True):
        if self.multi_selection is None:return
        self.multi_selection=None;self.multi_return=None;self.guide.set_picking(False,{});self.multi_button.hide();self.multi_pick_bar.hide()
        if restore and self.kind=='live':self.apply_live_view();self.refresh_guide()
    def pick_multi_channel(self,index):
        if self.multi_selection is None or self.kind!='live' or not 0<=index<len(self.rows):return
        if self.search_timer.isActive() and self.filter_key()!=self.loaded_filter:self.commit_search();return
        ident=self.rows[index][0]  # existing committed guide row; no write or lookup during selection
        self.multi_selection.toggle(ident);self.refresh_multi_hint()
    def launch_multi_selection(self,selection):
        if self.multi_selection is not selection or not selection.complete or self.kind!='live':return
        try:
            with interactive_read(self.lib.db):
                items=unique_channels(self.lib.items_by_ids(selection.ids))
        except sqlite3.Error:
            self.update_panel('Multiscreen','Channel library is busy. Your selection is kept; try Start again.',('Close',));return
        except ValueError:
            self.cancel_multiscreen();self.update_panel('Multiscreen','Selected channels are no longer available. Please select again.',('Close',));return
        if len(items)!=len(selection.ids):
            self.cancel_multiscreen();self.update_panel('Multiscreen','Selected channels changed. Please select again.',('Close',));return
        # Construct the dialog before stopping the currently playing channel.
        view=MultiScreen(items,self.vol.value(),self,library=self.lib)
        return_id=self.multi_return;self.cancel_multiscreen();self.exit_fullscreen();self.stop()
        try:view.exec()
        finally:view.shutdown();view.deleteLater()
        if return_id is not None and self.kind=='live':
            item=self.lib.item(return_id)
            if item and item[1]=='live':self.play_id(return_id)
    def play_selected(self):
        if self.multi_selection is not None:self.pick_multi_channel(self.guide.chosen);return
        if self.search_timer.isActive() and self.filter_key()!=self.loaded_filter:
            self.commit_search();return
        r=self.selected()
        if not r:return
        if self.kind=='live' and same_active_stream(self.item,self.requested,self.pending,r[0]):self.fullscreen();return
        self.play_id(r[0])
    def play_id(self,ident,*,refresh=True):
        item=self.lib.item(ident)
        if not item:return
        if same_active_stream(self.item,self.requested,self.pending,ident):return
        if self.item and self.item[1]=='live' and item[1]=='live' and self.item[0]!=ident:self.previous_live=self.item[0]
        self.stop(refresh=False,layout=False,clear_source=self.player.source()==QUrl(item[3]));self.preview.show();self.item=item;self.completed=False;self.recovery.reset();self.generation+=1;self.resume=self.resume_queue.position(item[0],item[4]) if item[1]!='live' else 0;self.title.setText(item[2]);self.title.setToolTip(html.escape(item[2]));self.seek.setEnabled(item[1]!='live');self.requested=True;self.last_progress=time.monotonic();self.last_pos=0;self.status.setText('Opening stream…');self.startup_timing.begin(time.monotonic());self.live_ready_kick_used=False;self.playback_clock495.reset();self.clock_recovery495=0.0;self.player.setPlaybackRate(1.0);self.player.setSource(QUrl(item[3]));self.start_if_ready();self.sync_player_layout()
        if refresh:self.refresh_guide()
    def start_if_ready(self):
        invalid=self.player.mediaStatus()==QMediaPlayer.MediaStatus.InvalidMedia
        if invalid:self.schedule_retry()
        elif may_start(self.requested,self.pending,invalid):
            self.player.play();self.state_changed(self.player.playbackState())
    def nudge_live_start(self):
        M=QMediaPlayer.MediaStatus
        if live_ready_nudge(self.requested,self.pending,bool(self.item and self.item[1]=='live'),self.recovery.established,getattr(self,'live_ready_kick_used',False),self.player.mediaStatus() in (M.LoadedMedia,M.BufferedMedia),self.player.playbackState()==QMediaPlayer.PlaybackState.StoppedState):
            self.live_ready_kick_used=True
            self.start_if_ready()
    def previous_channel(self):
        if self.kind=='live' and self.previous_live is not None:
            item=self.lib.item(self.previous_live)
            if item and item[1]=='live':self.play_id(item[0])
    def save_position(self):
        if self.item and self.item[1]!='live' and not self.completed and self.player.mediaStatus()!=QMediaPlayer.MediaStatus.EndOfMedia:
            pos=resume_checkpoint(self.player.position(),self.resume,self.pending,self.last_pos)
            if pos>0 or self.recovery.established:self.record_resume(self.item[0],pos)
    def record_resume(self,ident,pos):
        self.resume_queue.record(ident,pos);self.flush_resumes()
    def flush_resumes(self):
        if self.job is None:self.resume_queue.flush(self.lib)
    def stop(self,checked=False,*,refresh=True,layout=True,clear_source=True):
        if self.video.isFullScreen():self.exit_fullscreen()
        self.save_position();self.requested=False;self.pending=False;self.generation+=1;self.player.stop()
        if clear_source:self.player.setSource(QUrl())
        self.item=None;self.recovery.boundary(time.monotonic());self.status.setText('Stopped');self.title.setText('Select a title to watch');self.title.setToolTip('');self.desc.clear();self.seek.setRange(0,0);self.startup_timing.clear()
        if layout:self.sync_player_layout()
        if refresh:self.refresh_guide()
    def toggle(self):
        if not self.item:self.play_selected();return
        if self.requested:
            recovering=self.pending
            if recovering and self.item[1]!='live':
                self.resume=resume_checkpoint(self.player.position(),self.resume,True,self.last_pos)
            self.save_position();self.requested=False;self.pending=False;self.generation+=1
            if recovering:
                self.player.stop();self.player.setSource(QUrl());self.last_pos=0
            else:self.player.pause()
            self.recovery.boundary(time.monotonic());self.status.setText('Paused')
        else:
            restarting=self.completed or self.player.mediaStatus()==QMediaPlayer.MediaStatus.EndOfMedia
            if restarting:self.completed=False;self.resume=0;self.last_pos=0;self.player.setPosition(0);self.recovery.reset()
            self.requested=True;self.last_progress=time.monotonic();self.recovery.reset();self.live_ready_kick_used=False
            if self.player.mediaStatus() in (QMediaPlayer.MediaStatus.InvalidMedia,QMediaPlayer.MediaStatus.NoMedia):
                self.resume=restart_checkpoint(restarting,self.item[1]=='live',self.player.position(),self.resume,self.last_pos);self.player.setSource(QUrl(self.item[3]))
            self.start_if_ready()
    def position(self,p):
        if self.pending:return
        if self.item and self.item[1]!='live' and not self.seek.isSliderDown():
            value=seek_display_value(p,self.seek.maximum())
            if self.seek.value()!=value:self.seek.setValue(value)
        if accept_position(self.requested,self.pending,self.last_pos,p,bool(self.item and self.item[1]=='live')):
            self.last_progress=time.monotonic();self.recovery.progressing(self.last_progress);self.startup_timing.progressed(self.last_progress)
            if self.status.text()!='Playing':self.status.setText('Playing')
        self.last_pos=p
    def state_changed(self,state):
        if self.requested and not self.pending and state==QMediaPlayer.PlaybackState.PlayingState and self.resume and self.player.isSeekable():
            p=resume_target(self.resume,self.player.duration())
            if p is not None:self.playback_clock495.reset();self.resume=0;self.last_progress=time.monotonic();self.player.setPosition(p)
    def media_status(self,s):
        if not self.requested or self.pending:return
        M=QMediaPlayer.MediaStatus
        if s in (M.LoadedMedia,M.BufferedMedia) and self.item and self.item[1]=='live' and not self.recovery.established:
            # Defer until Qt finishes its source/state transition; ignore abandoned attempts.
            token=self.generation;attempt=self.recovery.attempts
            def ready():
                if token==self.generation and attempt==self.recovery.attempts:self.nudge_live_start()
            QTimer.singleShot(0,self,ready)
        if s==M.StalledMedia:self.recovery.stalled(time.monotonic());self.status.setText('Buffering…')
        elif s==M.BufferingMedia and not self.recovery.established:self.status.setText('Buffering…')
        elif s==M.InvalidMedia:self.schedule_retry()
        elif s==M.EndOfMedia:
            if self.item and self.item[1]=='live':self.schedule_retry()
            else:
                self.requested=False;self.generation+=1;self.completed=True;self.resume=0;self.recovery.boundary(time.monotonic())
                if self.item:self.record_resume(self.item[0],0)
                self.status.setText('Finished')
    def schedule_retry(self, checkpoint=None):
        if not self.requested or self.pending or not self.item:return
        self.recovery.stalled(time.monotonic());delay=self.recovery.retry()
        if delay is None:
            self.resume=resume_checkpoint(self.player.position(),self.resume,False,self.last_pos) if self.item[1]!='live' else 0;self.save_position();self.requested=False;self.pending=False;self.generation+=1;self.player.stop();self.player.setSource(QUrl());self.last_pos=0;self.recovery.boundary(time.monotonic());self.status.setText('Stream unavailable. Select Play to try again.');return
        pos=(max(0,checkpoint) if checkpoint is not None else resume_checkpoint(self.player.position(),self.resume,False,self.last_pos)) if self.item[1]!='live' else 0;self.resume=pos;self.pending=True;token=self.generation;self.status.setText(f'Reconnecting same stream ({self.recovery.attempts}/2)…')
        def retry():
            if token!=self.generation or not self.requested or not self.item:return
            self.playback_clock495.reset();self.player.stop();self.player.setSource(QUrl());self.player.setPlaybackRate(1.0);self.resume=pos;self.last_pos=0;self.last_progress=time.monotonic();self.pending=False;self.live_ready_kick_used=False;self.player.setSource(QUrl(self.item[3]))
            self.start_if_ready()
        QTimer.singleShot(live_retry_delay(delay,self.item[1]=='live',self.recovery.established)*1000,self,retry)
    def monitor(self):
        clock=time.strftime('%I:%M %p');now=time.monotonic()
        if self.full_controls and self.full_controls.isVisible():self.refresh_full_controls()
        self.nudge_live_start()
        self.auto_refresh_guide(now)
        if self.clock.text()!=clock:self.clock.setText(clock)
        if self.home_clock.text()!=clock:self.home_clock.setText(clock)
        if self.kind=='live' and self.last_guide_minute!=int(time.time())//60:self.refresh_guide()
        if self.requested and not self.pending and self.resume:self.state_changed(self.player.playbackState())
        timeout=watchdog_timeout(self.recovery.established,self.player.mediaStatus()==QMediaPlayer.MediaStatus.StalledMedia)
        timeout=live_startup_timeout(timeout,bool(self.item and self.item[1]=='live'),self.recovery.established,self.recovery.attempts)
        seeking=self.seek.isSliderDown() or bool(self.full_controls and self.full_seek.isSliderDown())
        active_vod=bool(self.item and self.item[1]!='live' and self.requested and not self.pending and not seeking and not self.resume and self.player.playbackState()==QMediaPlayer.PlaybackState.PlayingState and self.player.mediaStatus() in (QMediaPlayer.MediaStatus.BufferedMedia,QMediaPlayer.MediaStatus.LoadedMedia))
        if active_vod and abs(self.player.playbackRate()-1.0)>0.01:self.player.setPlaybackRate(1.0);self.playback_clock495.reset()
        if self.playback_clock495.observe(now,self.player.position(),active_vod) and (not self.clock_recovery495 or now-self.clock_recovery495>=60):
            self.clock_recovery495=now;self.schedule_retry(self.playback_clock495.recovery_position)
        self.last_progress=watchdog_progress(now,self.last_progress,seeking)
        if self.requested and not self.pending and not seeking:self.recovery.observe_gap(now,self.last_progress)
        if watchdog_due(self.requested,self.pending,seeking,now,self.last_progress,timeout):self.schedule_retry()
        active=max(0,now-self.recovery.started) if self.recovery.started is not None else 0
        resolution=(0,0);rate=0
        if self.item:
            meta=self.player.metaData();size=meta.value(QMediaMetaData.Key.Resolution);rate=meta.value(QMediaMetaData.Key.VideoBitRate);resolution=(size.width(),size.height()) if isinstance(size,QSize) else (0,0)
        health=format_health(resolution,rate if isinstance(rate,(int,float)) else 0,self.player.bufferProgress())+'\n'+f'Playback health  •  interruptions {self.recovery.events}  •  stalled {self.recovery.total+active:.1f}s  •  retries {self.recovery.attempts}/2'+'\n'+self.startup_timing.label()
        if self.diag.text()!=health:self.diag.setText(health);self.status.setToolTip(health)
    def make_full_controls(self):
        # A transient tool window stays above the native video surface on Windows.
        panel=QWidget(self.video,Qt.WindowType.Tool | Qt.WindowType.FramelessWindowHint | Qt.WindowType.WindowStaysOnTopHint)
        panel.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating);panel.setObjectName('fullscreenControls')
        panel.setStyleSheet('QWidget#fullscreenControls{background:#15191f;border:1px solid #46505e} QLabel{background:transparent;color:white} QPushButton{background:#303742;color:white;padding:8px;border-radius:4px} QPushButton:disabled{color:#777;background:#20242a}')
        layout=QVBoxLayout(panel);self.full_title=QLabel();self.full_title.setTextFormat(Qt.TextFormat.PlainText);layout.addWidget(self.full_title)
        timeline=QHBoxLayout();self.full_time=QLabel();timeline.addWidget(self.full_time);self.full_seek=QSlider(Qt.Orientation.Horizontal);timeline.addWidget(self.full_seek,1);layout.addLayout(timeline)
        row=QHBoxLayout();self.full_back=self.button('TV Guide',self.exit_fullscreen);row.addWidget(self.full_back);row.addStretch();self.full_rewind=self.button('−10 sec',lambda:self.full_jump(-10000));row.addWidget(self.full_rewind);self.full_pause=self.button('Pause',self.full_toggle);row.addWidget(self.full_pause);self.full_forward=self.button('+10 sec',lambda:self.full_jump(10000));row.addWidget(self.full_forward);row.addStretch();row.addWidget(self.button('Exit fullscreen',self.exit_fullscreen));layout.addLayout(row)
        self.full_seek.sliderPressed.connect(lambda:self.full_hide_timer.stop());self.full_seek.sliderReleased.connect(self.full_seek_release)
        self.full_hide_timer=QTimer(panel);self.full_hide_timer.setSingleShot(True);self.full_hide_timer.timeout.connect(self.hide_full_controls)
        for key in ('Escape','F11','Backspace'):QShortcut(QKeySequence(key),panel,activated=self.exit_fullscreen)
        self.full_controls=panel
    def full_can_seek(self):
        return can_seek(self.item is not None,self.pending,self.player.isSeekable(),self.player.duration())
    def refresh_full_controls(self):
        if not self.full_controls:return
        enabled=self.full_can_seek();self.full_title.setText(self.item[2] if self.item else '')
        self.full_back.setText('TV Guide' if self.kind=='live' else 'Back to player');self.full_pause.setText('Pause' if self.requested else 'Play')
        for widget in (self.full_seek,self.full_rewind,self.full_forward):widget.setEnabled(enabled)
        if not self.full_seek.isSliderDown():
            self.full_seek.setRange(0,max(0,self.player.duration()//1000) if enabled else 0);self.full_seek.setValue(seek_display_value(self.player.position(),self.full_seek.maximum()))
        self.full_time.setText(f'{self.player.position()//60000}:{self.player.position()//1000%60:02d}' if enabled else 'Live / not seekable')
    def show_full_controls(self):
        if not self.video.isFullScreen() or not self.item:return
        if self.full_controls is None:self.make_full_controls()
        self.refresh_full_controls();panel=self.full_controls;panel.resize(max(300,self.video.width()-48),panel.sizeHint().height());panel.move(self.video.mapToGlobal(self.video.rect().bottomLeft())+QPoint(24,-panel.height()-24));panel.show();panel.raise_();self.full_hide_timer.start(5000)
    def hide_full_controls(self):
        if self.full_controls:
            if self.full_seek.isSliderDown() or self.full_controls.underMouse():self.full_hide_timer.start(1500);return
            self.full_controls.hide();self.video.setFocus()
    def full_toggle(self):
        if self.item:self.toggle();self.show_full_controls()
    def full_jump(self,delta):
        if self.full_can_seek():self.apply_full_seek(seek_target(self.player.position(),self.player.duration(),delta))
        self.show_full_controls()
    def full_seek_release(self):
        if self.full_can_seek():self.apply_full_seek(seek_target(self.full_seek.value()*1000,self.player.duration()))
        self.show_full_controls()
    def apply_full_seek(self,target):
        self.playback_clock495.reset();self.resume=0;self.last_progress=time.monotonic();self.last_pos=target;self.player.setPosition(target)
    def fullscreen(self):
        if self.video.isFullScreen():self.exit_fullscreen()
        elif self.item is not None and self.preview.isVisible():self.full=True;self.video.setFullScreen(True);self.video.setFocus()
    def exit_fullscreen(self):
        if self.full_controls:self.full_hide_timer.stop();self.full_controls.hide()
        self.full=False;self.video.setFullScreen(False);self.fit_live_stage()
    def closeEvent(self,e):
        if self.update_handoff is not None:e.ignore();return
        if self.dvr.busy():
            QMessageBox.information(self,"Recording active","Stop or finish the recording before closing Elite Vision.");e.ignore();return
        if self.restore_job is not None:self.restore_job.requestInterruption();e.ignore();return
        if self.backup_job is not None:self.backup_job.requestInterruption();e.ignore();return
        if self.download_job is not None:self.cancel_update();e.ignore();return
        if self.update_job is not None:QMessageBox.information(self,'Update check','Finish the update check before closing.');e.ignore();return
        if self.job is not None:QMessageBox.information(self,'Import in progress','Finish the current import before closing.');e.ignore();return
        self.cancel_catalog_entry();
        for worker in list(self.catalog_jobs):worker.wait()
        self.dvr.timer.stop();self.tick.stop();self.persist.stop();self.search_timer.stop();self.stop(refresh=False,layout=False);self.flush_resumes();self.artwork.request([]);self.lib.close();e.accept()
STYLE='''
QWidget{background:#11151b;color:#e8edf4;font:14px "Segoe UI"}
QWidget#signatureHome{background:transparent}
QWidget#signatureHome QLabel,QWidget#signatureHome QWidget,QWidget#signatureHome QPushButton{background:transparent}
QListWidget#settingsRail410{background:#151b23;border:0;outline:0;font-size:17px} QListWidget#settingsRail410::item{padding:8px;border:0;background:transparent;color:#eef3f8} QListWidget#settingsRail410::item:selected{background:transparent;color:#afd6ff;border:0} QListWidget#settingsRail410::item:selected:focus{background:#e7edf5;color:#10151a} QDialog#settingsPage410 QPushButton#flatOption{font-size:17px} QWidget#appToolbar{background:transparent} QPushButton#flatOption{background:transparent;border:1px solid transparent;text-align:left;padding:10px 16px} QPushButton#flatOption:focus,QPushButton#flatOption:hover{background:#eeeeee;color:#181818}
QLabel#brand{font-size:24px;font-weight:700;letter-spacing:2px}
QPushButton#topNavButton,QPushButton#toolbarButton{background:transparent;border:1px solid transparent;border-radius:3px;padding:7px 12px;color:#eef4fb}
QPushButton#topNavButton:hover,QPushButton#toolbarButton:hover{background:#2a3647}
QPushButton#topNavButton:checked,QPushButton#topNavButton:focus{background:#eeeeee;color:#181818;border:1px solid #eeeeee}
QLabel#clockLabel{font-size:14px;color:#f2f6fb;padding-left:8px}
QLabel#signatureBrand{font-size:52px;font-weight:300;color:#e3edf8;letter-spacing:2px}
QLabel#brandMark{font-size:76px;color:#b9cee5}
QLabel#hero{font-size:32px;font-weight:700;color:#f2f6fb}
QLabel#homeSupporting{font-size:16px;color:#becbda}
QLabel#homeSummary{font-size:13px;color:#d8e1ec;background:transparent;border:0;padding:0}
QLabel#eyebrow{font-size:12px;font-weight:600;color:#a9b8c8;letter-spacing:1px}
QPushButton#heroTile{background:#172131;border:1px solid #314359;border-radius:14px;text-align:left;padding:26px 22px;font-size:24px;font-weight:600;color:#f2f6fb}
QPushButton#heroTile:hover,QPushButton#heroTile:focus{background:#223149;border:1px solid #a9b9d1}
QPushButton#quickTile{background:#172131;border:1px solid #314359;border-radius:12px;text-align:left;padding:18px 18px;font-size:18px;font-weight:500;color:#e5edf7}
QPushButton#quickTile:hover,QPushButton#quickTile:focus{background:#223149;border:1px solid #a9b9d1}
QPushButton,QComboBox,QLineEdit{background:#222a34;border:1px solid #37414f;border-radius:6px;padding:6px 9px}
QPushButton:hover{background:#37414f}
QPushButton:checked,QPushButton:focus{border:1px solid #e5edf7;background:#364251}
QPushButton#menuButton{min-width:46px;max-width:46px;padding:5px 0;font-size:18px;font-weight:700}
QLineEdit#searchField{background:#1c2431;border:1px solid #41516a;border-radius:8px;padding:6px 10px;font-size:14px}
QCheckBox#favoritesToggle{font-size:14px;padding-left:6px}
QListWidget#categoryRail{border:0;background:#202020;outline:0}
QListWidget#categoryRail::item{padding:6px;border-bottom:1px solid #303030}
QListWidget#categoryRail::item:selected{background:#dce5ef;color:#11151b}
QListWidget::item:selected{border:2px solid white;background:#364251;color:white}
QWidget#catalogInfo{background:#151d29;border:1px solid #283344;border-radius:6px}
QWidget#catalogInfo QLabel{background:transparent}
QLabel#mediaTitle{font-size:18px;font-weight:600}
QTableWidget{background:#151b23;alternate-background-color:#1d2631;gridline-color:#313a45;border:0}
QTableWidget::item{padding:8px}
QTableWidget::item:selected{background:#e4eaf2;color:#11151b}
QHeaderView::section{background:#252e39;color:#dce4ee;padding:10px;border:0}
QVideoWidget{background:black}
QSplitter::handle{background:#303844;width:5px;height:4px}
QPushButton#homeNav{background:transparent;border:2px solid transparent;border-radius:10px;text-align:left;padding:8px 12px;font-size:20px;color:#d5e1ef}
QPushButton#homeNav:hover,QPushButton#homeNav:focus{background:#304967;border:2px solid #9db9d4;color:white}
QWidget#liveStage,QWidget#stageInfo{background:#181818}
QWidget#stageInfo QLabel{background:transparent;font-size:12px}
QWidget#stageInfo QLabel#mediaTitle{font-size:15px;font-weight:600}
QWidget#stageInfo QPushButton{padding:3px 8px}
QScrollBar:vertical{background:#181818;width:8px;margin:0}
QScrollBar::handle:vertical{background:#59616a;min-height:24px;border-radius:3px}
QScrollBar::add-line:vertical,QScrollBar::sub-line:vertical{height:0}
QScrollBar::add-page:vertical,QScrollBar::sub-page:vertical{background:#181818}
QScrollArea{border:0}
QDialog#eliteUpdatePanel435,QProgressDialog#eliteUpdatePanel435{background:#11151b} QDialog#eliteUpdatePanel435 QLabel{font-size:16px} QDialog#eliteUpdatePanel435 QLabel#mediaTitle{font-size:24px;font-weight:600} QDialog#eliteUpdatePanel435 QProgressBar,QProgressDialog#eliteUpdatePanel435 QProgressBar{background:#222a34;border:1px solid #37414f;border-radius:5px;min-height:16px;text-align:center} QDialog#eliteUpdatePanel435 QProgressBar::chunk,QProgressDialog#eliteUpdatePanel435 QProgressBar::chunk{background:#e7edf5;border-radius:4px}

'''

def main():
    app=QApplication(sys.argv);app.setApplicationName('Elite Vision');app.setOrganizationName('Elite Vision');app.setStyleSheet(STYLE);folder=Path(QStandardPaths.writableLocation(QStandardPaths.StandardLocation.AppLocalDataLocation));folder.mkdir(parents=True,exist_ok=True)
    lock=QLockFile(str(folder/'desktop.lock'))
    lock.setStaleLockTime(0)  # A long-running import is not a stale lock.
    if not lock.tryLock(0):
        QMessageBox.warning(None,'Elite Vision','Another Elite Vision instance is running, or the library is not writable. Close the other instance and try again.')
        sys.exit(1)
    try:
        from update_flow import restart_section
        w=Window(str(folder/'library.sqlite3'),startup_section=restart_section(os.environ));w.show()
        from update_ready import acknowledge
        def confirm_startup():
            if acknowledge(CURRENT):
                # The installer owns the completion panel; avoid a second modal dialog.
                w.statusBar().showMessage(f'Windows {CURRENT} has started successfully.',10000)
        QTimer.singleShot(1500,confirm_startup)
        exit_code=app.exec()
    finally:
        lock.unlock()
    return exit_code

if __name__=='__main__':
    if '--smoke-test' in sys.argv:
        from smoke_entry import run_logged
        from smoke import run_smoke
        sys.exit(run_logged(lambda: run_smoke(Window, STYLE, asset)))
    sys.exit(main())
