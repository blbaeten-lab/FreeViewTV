import tempfile
import unittest
import zipfile
from pathlib import Path
from commercial_package_policy import prune_virtual_keyboard, verify_archive_omitted, verify_omitted


class CommercialPackage506(unittest.TestCase):
    def test_only_virtual_keyboard_removed(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            excluded = ['_internal/PySide6/Qt6VirtualKeyboard.dll',
                        '_internal/PySide6/plugins/platforminputcontexts/qtvirtualkeyboardplugin.dll',
                        '_internal/PySide6/qml/QtQuick/VirtualKeyboard/qmldir',
                        '_internal/PySide6/QtVirtualKeyboard.pyd',
                        '_internal/PySide6/translations/qtvirtualkeyboard_en.qm']
            preserved = ['_internal/PySide6/Qt6Core.dll', '_internal/PySide6/Qt6Gui.dll',
                         '_internal/PySide6/Qt6Widgets.dll', '_internal/PySide6/Qt6Multimedia.dll',
                         '_internal/PySide6/Qt6MultimediaWidgets.dll', '_internal/PySide6/Qt6Quick.dll',
                         '_internal/PySide6/plugins/multimedia/ffmpegmediaplugin.dll',
                         '_internal/PySide6/plugins/platforms/qwindows.dll',
                         '_internal/imageio_ffmpeg/binaries/ffmpeg-win-x86_64-v7.1.exe']
            for name in excluded + preserved:
                path = root / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_bytes(name.encode())
            removed = prune_virtual_keyboard(root)
            for name in excluded:
                self.assertIn(name, removed); self.assertFalse((root / name).exists())
            for name in preserved:
                self.assertEqual((root / name).read_bytes(), name.encode())
            self.assertEqual(prune_virtual_keyboard(root), [])

    def test_final_inventory_rejects_case_and_separator_variations(self):
        with self.assertRaisesRegex(ValueError, 'Qt Virtual Keyboard'):
            verify_omitted(['_internal\\PySide6\\QTVIRTUALKEYBOARD.DLL'])
        with tempfile.TemporaryDirectory() as d:
            archive = Path(d) / 'release.zip'
            with zipfile.ZipFile(archive, 'w') as z:
                z.writestr('EliteVision506/_internal/PySide6/Qt6Widgets.dll', 'fixture')
                z.writestr('EliteVision506/_internal/PySide6/qml/QtQuick/VirtualKeyboard/qmldir', 'fixture')
            with self.assertRaisesRegex(ValueError, 'Qt Virtual Keyboard'):
                verify_archive_omitted(archive)
            with zipfile.ZipFile(archive, 'w') as z:
                z.writestr('EliteVision506/_internal/PySide6/Qt6Widgets.dll', 'fixture')
            verify_archive_omitted(archive)

    def test_build_gates_order_and_preserves_media_collection(self):
        source = Path('build_windows.py').read_text()
        self.assertLess(source.index("run_step('04-compile'"), source.index('removed = prune_virtual_keyboard(dist)'))
        self.assertLess(source.index('removed = prune_virtual_keyboard(dist)'), source.index("run_step('05-packaged-smoke'"))
        self.assertLess(source.index('verify_archive_omitted(archive)'), source.index('write_checksum(archive)', source.index('verify_archive_omitted(archive)')))
        self.assertIn("'--collect-all', 'PySide6.QtMultimedia'", source)
        self.assertIn("'--collect-all', 'PySide6.QtMultimediaWidgets'", source)
