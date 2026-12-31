import ast, tempfile, unittest, itertools, json, base64
from pathlib import Path
from unittest.mock import patch
from update_flow import may_restart,restart_section
from update_install import SCRIPT
import publish_windows as p
from update_manifest import make_manifest
from update_policy import CURRENT

class SeamlessUpdate467(unittest.TestCase):
    def test_all_busy_combinations(self):
        for flags in itertools.product((False,True),repeat=4):
            self.assertEqual(may_restart(**dict(zip(('playback','recording','library','dialog'),flags))),not any(flags))
    def test_restart_section_requires_handoff(self):
        for section in ('home','live','movies','series'):
            env={'ELITE_UPDATE_SECTION':section,'ELITE_UPDATE_TOKEN':'a'*32,'ELITE_UPDATE_READY':'ready'}
            self.assertEqual(restart_section(env),section)
            self.assertIsNone(restart_section({'ELITE_UPDATE_SECTION':section}))
            self.assertIsNone(restart_section(dict(env,ELITE_UPDATE_SECTION='arbitrary')))
    def test_success_panel_closes_failure_stays(self):
        success=SCRIPT.split("Show-UpdateStage 'Update completed successfully' 4")[1].split('} catch {')[0]
        self.assertIn('$form.Close()',success);self.assertNotIn('Finish-UpdatePanel',success)
        self.assertIn("Finish-UpdatePanel 'Update did not complete'",SCRIPT)
        self.assertIn('New version did not acknowledge startup',SCRIPT)
    def test_installer_only_after_worker_cleanup(self):
        s=Path('main.py').read_text();tree=ast.parse(s)
        methods={n.name:ast.get_source_segment(s,n) for n in ast.walk(tree) if isinstance(n,ast.FunctionDef)}
        self.assertNotIn('QProgressDialog',methods['start_download'])
        self.assertNotIn('Install & Restart',methods['download_finished'])
        self.assertLess(methods['download_finished'].index('self.download_job=None'),methods['download_finished'].index('self.install_when_idle()'))
        self.assertLess(methods['download_finished'].index('if self.update_cancel_requested'),methods['download_finished'].index('self.install_when_idle()'))
        self.assertIn('self.update_pending_path=None',methods['cancel_update'])
        self.assertIn('QApplication.activeModalWidget()',methods['install_when_idle'])
        self.assertIn('self.dvr.busy()',methods['install_when_idle'])
        self.assertNotIn('self.close()',methods['install_when_idle'])
        self.assertIn('if self.close()',methods['poll_update_handoff'])
    def test_release_folder_selection(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);(root/'release').mkdir()
            with self.assertRaises(ValueError):p.choose_folder(root)
            a=root/'release'/f'{CURRENT}-a';a.mkdir();(a/'windows-update.json').touch()
            self.assertEqual(p.choose_folder(root),a.resolve())
            b=root/'release'/f'{CURRENT}-b';b.mkdir();(b/'windows-update.json').touch()
            with self.assertRaises(ValueError):p.choose_folder(root)
            self.assertEqual(p.choose_folder(root,str(a)),a.resolve())
    def test_manifest_snapshot_blocks_downgrades(self):
        def reply(version):return json.dumps({'type':'file','path':'windows-update.json','encoding':'base64','sha':'a'*40,'content':base64.b64encode(json.dumps(make_manifest(version)).encode()).decode()})
        with patch.object(p,'gh',return_value=reply(CURRENT+1)):
            with self.assertRaisesRegex(ValueError,'newer manifest'):p.manifest_snapshot('endpoint')
        with patch.object(p,'gh',return_value=reply(CURRENT-1)) as call:
            self.assertEqual(p.manifest_snapshot('endpoint')['sha'],'a'*40)
            call.assert_called_once_with('api','--method','GET','endpoint?ref=main','-H','Accept: application/vnd.github+json')
