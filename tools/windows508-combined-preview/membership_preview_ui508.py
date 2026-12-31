"""Read-only offline Qt membership demo. No network, no account, no purchase path."""
from PySide6.QtCore import Qt
from PySide6.QtWidgets import QDialog, QDialogButtonBox, QVBoxLayout, QLabel, QComboBox, QCheckBox, QPlainTextEdit
from membership_preview508 import plan_text, describe, FIXTURES


def _label(text, name=""):
    label = QLabel(text)
    label.setTextFormat(Qt.TextFormat.PlainText)
    label.setWordWrap(True)
    if name:
        label.setObjectName(name)
    return label


def membership_preview_dialog(parent):
    d = QDialog(parent)
    d.setWindowTitle("Membership — private offline preview")
    d.setObjectName("membershipPreview508")
    d.resize(650, 580)
    layout = QVBoxLayout(d)
    layout.addWidget(_label("PRIVATE TEST PREVIEW — no account connected, purchase or access changes.", "membershipHeading508"))
    layout.addWidget(_label("Preview plan"))
    plans = QComboBox()
    plans.setObjectName("membershipPlan508")
    for title, value in (("Monthly — 14-day trial","MONTHLY"),("Yearly — 14-day trial","YEARLY"),("Lifetime — one-time","LIFETIME")):
        plans.addItem(title, value)
    layout.addWidget(plans)
    terms = _label("", "membershipTerms508"); layout.addWidget(terms)
    layout.addWidget(_label("Price: not configured or approved. This preview does not offer a permanent free tier."))
    ack = QCheckBox("I understand these are demo terms only, not consent to billing.")
    ack.setObjectName("membershipAck508")
    layout.addWidget(ack)
    readiness = _label("", "membershipReadiness508"); layout.addWidget(readiness)
    layout.addWidget(_label("Choose a fictional provider status"))
    scenario = QComboBox(); scenario.setObjectName("membershipScenario508"); scenario.addItems(list(FIXTURES));layout.addWidget(scenario)
    status = QPlainTextEdit();status.setObjectName("membershipStatus508");status.setReadOnly(True);layout.addWidget(status, 1)
    layout.addWidget(_label("Purchase, renewal, cancellation and restore are not enabled. No payment information is collected. Existing playback and local playlists are unchanged."))
    close = QDialogButtonBox(QDialogButtonBox.StandardButton.Close)
    close.rejected.connect(d.reject);layout.addWidget(close)
    def update_plan(_=None):
        ack.setChecked(False)
        terms.setText(plan_text(plans.currentData()))
        readiness.setText("Checkout unavailable: no approved prices or payment configuration. This is not consent to a charge.")
    def update_ack(checked):
        readiness.setText("Demo acknowledgement only. Checkout remains unavailable; no payment, actual consent or account change."
                          if checked else "Checkout unavailable: no approved prices or payment configuration. This is not consent to a charge.")
    def update_status(_=None):
        display = describe(FIXTURES[scenario.currentText()])
        status.setPlainText("\n".join(v for v in ("SIMULATED "+display.status, display.summary, display.trial, display.paid, "No membership access granted.") if v))
    plans.currentIndexChanged.connect(update_plan)
    ack.toggled.connect(update_ack)
    scenario.currentIndexChanged.connect(update_status)
    update_plan();update_status()
    return d


def show_membership_preview(parent):
    membership_preview_dialog(parent).exec()
