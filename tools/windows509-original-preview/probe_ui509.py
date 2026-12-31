"""Actual UI connection; default hidden, test flag shows verified modal, replay then cleanup."""
import os,sys,tempfile,pathlib,json
from PySide6.QtCore import QSettings,QTimer,qVersion
from PySide6.QtWidgets import QApplication,QDialog,QListWidget,QPushButton,QLabel
from main import Window
app=QApplication([]);errors=[];proof={}
with tempfile.TemporaryDirectory() as d:
    QSettings.setDefaultFormat(QSettings.Format.IniFormat)
    QSettings.setPath(QSettings.Format.IniFormat,QSettings.Scope.UserScope,d)
    QSettings.setPath(QSettings.Format.IniFormat,QSettings.Scope.SystemScope,d)
    w=Window(str(pathlib.Path(d)/'synthetic.sqlite3'));w.guide_deadline=float('inf');w.prefs.setValue('live_autoplay','Off')
    w.show();app.processEvents();w.section('live');app.processEvents()
    start=(w.kind,w.generation)
    def inspect(enabled):
        dialog=app.activeModalWidget()
        try:
            assert dialog.windowTitle()=='Live TV Settings'
            rail=next(x for x in dialog.findChildren(QListWidget) if 'Help & Maintenance' in [x.item(i).text() for i in range(x.count())])
            rail.setCurrentRow(next(i for i in range(rail.count()) if rail.item(i).text()=='Help & Maintenance'));app.processEvents()
            buttons={b.text():b for b in dialog.findChildren(QPushButton) if b.isVisible()}
            assert 'Membership preview' in buttons and 'Third-party notices' in buttons
            assert ('Original engine validation' in buttons)==enabled
            if enabled:
                def click_and_read():
                    child=app.activeModalWidget()
                    try:
                        assert child.objectName()=='originalEnginePreview509'
                        run=child.findChild(QPushButton,'originalEngineRun509');result=child.findChild(QLabel,'originalEngineResult509')
                        assert result.text()=='Not tested'
                        run.click();first=result.text()
                        assert first=='PASS: 2 native Matroska packets; 32 exact FLAC samples first/replay; 16 native PCM samples; 32 Main/Main10 transform samples.',first
                        run.click();assert result.text()==first
                        proof['native_dialog']=first
                    except Exception as e:errors.append(e)
                    finally:
                        if isinstance(child,QDialog):child.reject()
                QTimer.singleShot(100,click_and_read);buttons['Original engine validation'].click()
                assert buttons['Membership preview'].isVisible()
            assert (w.kind,w.generation)==start
            proof['enabled' if enabled else 'hidden_default']=True
        except Exception as e:errors.append(e)
        finally:
            if isinstance(dialog,QDialog):dialog.reject()
    os.environ.pop('ELITE_ORIGINAL_ENGINE_PRIVATE_VALIDATION',None)
    QTimer.singleShot(100,lambda:inspect(False));w.settings()
    os.environ['ELITE_ORIGINAL_ENGINE_PRIVATE_VALIDATION']='1'
    QTimer.singleShot(100,lambda:inspect(True));w.settings()
    os.environ.pop('ELITE_ORIGINAL_ENGINE_PRIVATE_VALIDATION',None)
    if errors:raise errors[0]
    assert proof['hidden_default'] and proof['enabled'] and 'native_dialog' in proof
    proof['qt']=qVersion();proof['platform']=sys.platform
    print(json.dumps(proof),flush=True);w.close();app.processEvents()
