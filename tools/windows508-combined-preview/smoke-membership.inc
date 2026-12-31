                # Verify private membership preview coexists in the very same Settings pane.
                from PySide6.QtWidgets import QComboBox,QCheckBox,QLineEdit
                membership_buttons=[b for b in dialog.findChildren(QPushButton) if b.isVisible() and b.text()=='Membership preview']
                assert len(membership_buttons)==1,'Membership preview entry missing'
                member_seen=[];member_errors=[]
                def read_membership():
                    child=app.activeModalWidget()
                    try:
                        assert isinstance(child,QDialog) and child.objectName()=='membershipPreview508'
                        plan=child.findChild(QComboBox,'membershipPlan508');ack=child.findChild(QCheckBox,'membershipAck508')
                        scenario=child.findChild(QComboBox,'membershipScenario508');status=child.findChild(QPlainTextEdit,'membershipStatus508')
                        terms=child.findChild(QLabel,'membershipTerms508');ready=child.findChild(QLabel,'membershipReadiness508')
                        assert not ack.isChecked() and '14 days' in terms.text() and 'no approved prices' in ready.text()
                        ack.click();assert 'Demo acknowledgement only' in ready.text()
                        plan.setCurrentIndex(1);app.processEvents();assert not ack.isChecked() and 'every year' in terms.text()
                        plan.setCurrentIndex(2);app.processEvents();assert 'one-time' in terms.text() and not ack.isChecked()
                        assert scenario.count()==12 and status.isReadOnly()
                        for i in range(scenario.count()):
                            scenario.setCurrentIndex(i);app.processEvents()
                            assert 'SIMULATED' in status.toPlainText() and 'No membership access granted.' in status.toPlainText()
                        scenario.setCurrentText('Trial renewal canceled');app.processEvents()
                        assert 'TRIAL_CANCELED' in status.toPlainText() and 'Reported trial end' in status.toPlainText() and 'paid-through' not in status.toPlainText()
                        scenario.setCurrentText('Paid renewal canceled');app.processEvents()
                        assert 'CANCELED' in status.toPlainText() and 'Reported paid-through date' in status.toPlainText() and 'trial end' not in status.toPlainText()
                        assert not child.findChildren(QLineEdit),'Credential/payment entry not allowed'
                        assert [b.text() for b in child.findChildren(QPushButton)]==['Close'],'Purchase action not allowed'
                        member_seen.append(True)
                    except Exception as exc:member_errors.append(exc)
                    finally:
                        if isinstance(child,QDialog):child.reject()
                generation_before=w.generation;kind_before=w.kind
                QTimer.singleShot(100,read_membership)
                membership_buttons[0].click()
                if member_errors:raise member_errors[0]
                assert member_seen and w.generation==generation_before and w.kind==kind_before,'Offline preview disturbed playback/navigation'
                assert any(b.isVisible() and b.text()=='Third-party notices' for b in dialog.findChildren(QPushButton)),'Attribution entry lost after membership'
                print('Private membership preview: actual Settings UI, offline trial/lifetime/12 status fixtures and attribution coexistence verified.',flush=True)
