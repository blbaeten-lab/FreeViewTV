"""Optional Qt test-account UI; never records credentials, orders, or entitlements locally."""
from PySide6.QtCore import Qt, QThread, QTimer, QUrl
from PySide6.QtGui import QDesktopServices
from PySide6.QtWidgets import (QDialog, QDialogButtonBox, QVBoxLayout, QLabel, QLineEdit,
                               QFormLayout, QCheckBox, QRadioButton, QButtonGroup,
                               QMessageBox)
from sandbox_membership import SandboxClient, HttpFailure, hosted_destination, checkout_destination


def _label(text):
    label = QLabel(text)
    label.setTextFormat(Qt.TextFormat.PlainText)
    label.setWordWrap(True)
    return label


def _notice(parent, title, message):
    dialog = QMessageBox(parent)
    dialog.setWindowTitle(title)
    dialog.setTextFormat(Qt.TextFormat.PlainText)
    dialog.setText(message)
    dialog.setStandardButtons(QMessageBox.StandardButton.Ok)
    dialog.exec()


class _Job(QThread):
    def __init__(self, fn, parent):
        super().__init__(parent)
        self.fn = fn
        self.result = None
        self.failure = None

    def run(self):
        try:
            self.result = self.fn()
        except HttpFailure as exc:
            self.failure = exc.status
        except Exception:
            self.failure = -1
        finally:
            self.fn = None


class _Busy(QDialog):
    """Modal only while a bounded network request runs; closing cannot strand its worker."""
    def reject(self):
        pass

    def closeEvent(self, event):
        event.ignore()


def _network(parent, action, fn):
    dialog = _Busy(parent)
    dialog.setWindowTitle("Sandbox membership")
    dialog.setWindowModality(Qt.WindowModality.ApplicationModal)
    dialog.setWindowFlag(Qt.WindowType.WindowCloseButtonHint, False)
    layout = QVBoxLayout(dialog)
    layout.addWidget(_label(action))
    dialog.resize(430, 110)
    worker = _Job(fn, dialog)
    worker.finished.connect(dialog.accept)
    QTimer.singleShot(0, worker.start)
    dialog.exec()
    worker.wait()
    result, failure = worker.result, worker.failure
    worker.result = None
    worker.deleteLater()
    dialog.deleteLater()
    if failure is not None:
        raise HttpFailure(failure)
    return result


def _credentials(parent, action):
    dialog = QDialog(parent)
    dialog.setWindowTitle(action)
    layout = QVBoxLayout(dialog)
    layout.addWidget(_label("Sandbox testing only. Use an already verified test account and only test payment details. Never enter real card details. Playback remains available."))
    form = QFormLayout()
    email, password = QLineEdit(), QLineEdit()
    email.setMaxLength(254)
    password.setMaxLength(256)
    password.setEchoMode(QLineEdit.EchoMode.Password)
    form.addRow("Test account email", email)
    form.addRow("Test account password", password)
    layout.addLayout(form)
    buttons = QDialogButtonBox(QDialogButtonBox.StandardButton.Ok | QDialogButtonBox.StandardButton.Cancel)
    buttons.button(QDialogButtonBox.StandardButton.Ok).setText("Sign in")
    buttons.accepted.connect(dialog.accept)
    buttons.rejected.connect(dialog.reject)
    layout.addWidget(buttons)
    dialog.resize(480, 240)
    result = (email.text().strip(), password.text()) if dialog.exec() == QDialog.DialogCode.Accepted else None
    email.clear()
    password.clear()
    dialog.deleteLater()
    return result


def _choose(parent, catalog):
    dialog = QDialog(parent)
    dialog.setWindowTitle("Review sandbox membership offers")
    layout = QVBoxLayout(dialog)
    layout.addWidget(_label("Choose a test offer. Prices are reported by the sandbox server, not final retail prices."))
    group = QButtonGroup(dialog)
    for index, offer in enumerate(catalog):
        radio = QRadioButton(offer.plan.title())
        group.addButton(radio, index)
        layout.addWidget(radio)
        layout.addWidget(_label(offer.description))
    consent = QCheckBox("I affirmatively accept the selected offer and its stated billing terms.")
    consent.setChecked(False)
    consent.setEnabled(False)
    layout.addWidget(consent)
    buttons = QDialogButtonBox(QDialogButtonBox.StandardButton.Ok | QDialogButtonBox.StandardButton.Cancel)
    submit = buttons.button(QDialogButtonBox.StandardButton.Ok)
    submit.setText("Continue to hosted checkout")
    submit.setEnabled(False)
    def selection_changed(_button, checked):
        if checked:
            consent.setChecked(False)
            consent.setEnabled(True)
            submit.setEnabled(False)
    group.buttonToggled.connect(selection_changed)
    consent.toggled.connect(lambda checked:submit.setEnabled(checked and group.checkedId() >= 0))
    buttons.accepted.connect(dialog.accept)
    buttons.rejected.connect(dialog.reject)
    layout.addWidget(buttons)
    dialog.resize(600, 430)
    result = catalog[group.checkedId()] if dialog.exec() == QDialog.DialogCode.Accepted and consent.isChecked() and group.checkedId() >= 0 else None
    dialog.deleteLater()
    return result


def _open(parent, url, trusted, managing):
    title = "Open sandbox billing management?" if managing else "Open sandbox checkout?"
    message = ("Manage or cancel the test subscription on the hosted page. Opening or returning from the page does not confirm cancellation. Check server-reported membership afterward."
               if managing else "Review eligibility, exact dates and terms on the hosted page. Use only test payment details. Opening or returning from checkout does not confirm membership or payment. Check server-reported membership afterward.")
    box = QMessageBox(parent)
    box.setWindowTitle(title)
    box.setTextFormat(Qt.TextFormat.PlainText)
    box.setText(message)
    box.setStandardButtons(QMessageBox.StandardButton.Yes | QMessageBox.StandardButton.No)
    box.setDefaultButton(QMessageBox.StandardButton.No)
    if box.exec() != QMessageBox.StandardButton.Yes:
        return
    try:
        validator = hosted_destination if managing else checkout_destination
        dest = validator(url, trusted)
        qt_url = QUrl(dest, QUrl.ParsingMode.StrictMode)
        if not qt_url.isValid():
            raise ValueError("Invalid hosted URL")
        validator(bytes(qt_url.toEncoded()).decode("ascii"), trusted)
        if not QDesktopServices.openUrl(qt_url):
            raise ValueError("Browser unavailable")
    except Exception:
        _notice(parent, "Browser unavailable", "The hosted page could not be opened. No membership or cancellation is confirmed.")


def show_preview(parent, config, action):
    if action not in ("checkout", "status", "manage"):
        raise ValueError("Unknown membership action")
    credentials = _credentials(parent, "Sandbox test account")
    if credentials is None:
        return
    client = SandboxClient(config)
    token = None
    destination = None
    status = None
    try:
        token = _network(parent, "Signing in to test account…", lambda:client.login(*credentials))
        credentials = None
        if action == "checkout":
            catalog = _network(parent, "Fetching current sandbox terms…", lambda:client.catalog(token))
            selected = _choose(parent, catalog)
            if selected is not None:
                destination = _network(parent, "Preparing sandbox checkout…", lambda:client.checkout(token, selected, True))
        elif action == "status":
            status = _network(parent, "Checking provider-reported membership…", lambda:client.status(token))
        else:
            destination = _network(parent, "Requesting sandbox billing management…", lambda:client.manage(token))
    except HttpFailure as exc:
        message = ("The offer may have changed. Review current terms again." if exc.status == 400 else
                   "Membership or checkout may already be active or pending. Check membership before trying again." if exc.status == 409 else
                   "Sandbox sign-in or request could not be confirmed. Check the test configuration and account before retrying.")
        _notice(parent, "Sandbox request unavailable", message)
    except Exception:
        _notice(parent, "Sandbox request unavailable", "The sandbox request could not be confirmed. Check account and membership status before retrying.")
    finally:
        credentials = None
        if token is not None:
            try:
                _network(parent, "Signing out of test account…", lambda:client.logout(token))
            except Exception:
                pass
            token = None
    if status is not None:
        _notice(parent, "Sandbox membership status", status)
    if destination is not None:
        _open(parent, destination, config.portal if action == "manage" else config.checkout, action == "manage")
