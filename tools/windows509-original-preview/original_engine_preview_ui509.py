"""Actual Qt dialog wired only into explicit private validation Settings."""
from PySide6.QtWidgets import QDialog,QVBoxLayout,QLabel,QPushButton
from PySide6.QtCore import Qt
from original_engine_preview509 import OriginalEngine

def show_original_engine_preview(parent,folder):
    d=QDialog(parent);d.setWindowTitle('Original engine — private validation');d.setObjectName('originalEnginePreview509');d.resize(560,270)
    layout=QVBoxLayout(d);description=QLabel('This test uses locally generated numeric samples only. It does not replace normal playback, change your playlists or connect to a provider.')
    description.setWordWrap(True);layout.addWidget(description)
    result=QLabel('Not tested');result.setObjectName('originalEngineResult509');result.setWordWrap(True);result.setTextFormat(Qt.TextFormat.PlainText);layout.addWidget(result)
    def run():
        try:
            e=OriginalEngine(folder);info=e.exact_preview()
            result.setText(f"PASS: {info['packets']} native Matroska packets; {info['samples']} exact FLAC samples first/replay; {info['pcm_samples']} native PCM samples; {info['transform_samples']} Main/Main10 transform samples.")
        except (ValueError,OSError,AttributeError,UnicodeError) as exc:
            result.setText('Validation unavailable: '+str(exc))
    check=QPushButton('Run local engine test');check.setObjectName('originalEngineRun509');check.clicked.connect(run);layout.addWidget(check)
    close=QPushButton('Close');close.clicked.connect(d.accept);layout.addWidget(close);d.exec()
