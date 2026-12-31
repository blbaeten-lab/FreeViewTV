"""Local-only plain-text notice viewer; no network, checkout, or runtime DLL lock."""
from pathlib import Path
from PySide6.QtCore import Qt
from PySide6.QtWidgets import QDialog,QDialogButtonBox,QHBoxLayout,QLabel,QListWidget,QListWidgetItem,QPlainTextEdit,QVBoxLayout
from attribution_payload import verify_notice_folder,checked_bytes

def attribution_dialog(parent,folder):
    d=QDialog(parent);d.setWindowTitle('Third-party notices — validation');d.resize(900,620)
    outer=QVBoxLayout(d)
    headline=QLabel('Third-party notices');headline.setObjectName('mediaTitle');outer.addWidget(headline)
    state=QLabel('PRIVATE VALIDATION — scoped, incomplete commercial notice review.');state.setWordWrap(True);state.setTextFormat(Qt.TextFormat.PlainText);outer.addWidget(state)
    detail=QLabel();detail.setWordWrap(True);detail.setTextFormat(Qt.TextFormat.PlainText);detail.setObjectName('attributionScope');outer.addWidget(detail)
    row=QHBoxLayout();outer.addLayout(row,1)
    listing=QListWidget();listing.setObjectName('attributionList');listing.setMinimumWidth(260);listing.setWordWrap(True);row.addWidget(listing,1)
    text=QPlainTextEdit();text.setObjectName('attributionText');text.setReadOnly(True);row.addWidget(text,2)
    close=QDialogButtonBox(QDialogButtonBox.StandardButton.Close);close.rejected.connect(d.reject);outer.addWidget(close)
    try:manifest=verify_notice_folder(folder)
    except (OSError,ValueError,KeyError,TypeError):
        state.setText('Notice bundle unavailable or failed validation.');detail.setText('This validation build cannot display verified notice resources. Do not treat it as a complete attribution package.');return d
    state.setText(manifest['status']+'\n'+manifest['limitations'])
    entries=manifest['entries']
    for entry in entries:
        listing.addItem(QListWidgetItem(entry['group']+' — '+entry['title']))
    def show(row_index):
        if not 0<=row_index<len(entries):return
        entry=entries[row_index]
        detail.setText(entry['scope']+'\nSource: '+entry['source']+'\nSHA-256: '+entry['sha256'])
        try:content=checked_bytes(entry,(Path(folder)/entry['path']).read_bytes()).decode('utf-8',errors='replace')
        except (OSError,ValueError):content='Notice file unavailable or changed. No verified text can be displayed.'
        text.setPlainText(content)
    listing.currentRowChanged.connect(show);listing.setCurrentRow(0)
    return d

def show_attribution(parent,folder):
    attribution_dialog(parent,folder).exec()
