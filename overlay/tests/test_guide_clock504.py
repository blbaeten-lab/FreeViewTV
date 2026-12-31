import os,unittest
os.environ.setdefault("QT_QPA_PLATFORM","offscreen")
from unittest.mock import patch,Mock
from types import SimpleNamespace
from PySide6.QtCore import Qt
from PySide6.QtTest import QTest
from PySide6.QtWidgets import QApplication
from guide_widget import GuideCanvas
from timeline import current_program

class GuideClock504(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app=QApplication.instance() or QApplication([])
    def setUp(self):
        self.canvas=GuideCanvas()
        self.canvas.resize(900,200)
        self.rows=[(1,'Sample A','News','a','',False),(2,'Sample B','News','b','',False)]
        self.programs={k:[(0,30,'First',''),(30,60,'Next',''),(60,90,'Later','')] for k in ('a','b')}
    def tearDown(self):
        self.canvas.close()
    def refresh(self,now,start=0,end=90):
        with patch('guide_widget.time.time',return_value=now):
            self.canvas.set_data(self.rows,self.programs,start,end,None)
    def choose(self,now,**kwargs):
        with patch('guide_widget.time.time',return_value=now):
            self.canvas.choose(0,**kwargs)
    def test_channel_selection_follows_live_program(self):
        self.refresh(20)
        self.choose(20)
        self.assertEqual(self.canvas.selected_time,20)
        self.refresh(35)
        self.assertEqual(self.canvas.selected_time,35)
        self.assertEqual(current_program(self.canvas.segments['a'],self.canvas.selected_time),('Next',''))
    def test_explicit_program_retains_cursor(self):
        self.refresh(20)
        self.choose(20,at=70)
        self.refresh(35)
        self.assertEqual(self.canvas.selected_time,70)
        with patch('guide_widget.time.time',return_value=40):
            QTest.keyClick(self.canvas,Qt.Key.Key_Down)
        self.assertEqual((self.canvas.chosen,self.canvas.selected_time),(1,70))
    def test_keyboard_channel_navigation_keeps_follow_mode(self):
        self.refresh(20)
        self.choose(20)
        with patch('guide_widget.time.time',return_value=35):
            QTest.keyClick(self.canvas,Qt.Key.Key_Down)
        self.assertEqual((self.canvas.chosen,self.canvas.selected_time),(1,35))
        self.refresh(45)
        self.assertEqual(self.canvas.selected_time,45)
    def test_recording_uses_current_program_without_waiting_for_refresh(self):
        from main import Window
        self.refresh(20)
        self.choose(20)
        row=self.rows[0]
        lib=SimpleNamespace(guide_window=lambda ids,a,b:{'a':self.programs['a']},item=lambda id:row)
        add=Mock()
        window=SimpleNamespace(selected=lambda:row,guide_scroll=SimpleNamespace(isHidden=lambda:False),guide=self.canvas,lib=lib,dvr=SimpleNamespace(add=add),item=None)
        with patch('guide_widget.time.time',return_value=35):
            Window.schedule_recording(window)
        add.assert_called_once_with(row,(30,60,'Next'),'a')
        add.reset_mock()
        self.choose(35,at=70)
        with patch('guide_widget.time.time',return_value=40):
            Window.schedule_recording(window)
        add.assert_called_once_with(row,(60,90,'Later'),'a')
    def test_expired_explicit_program_falls_back_to_live(self):
        self.refresh(20)
        self.choose(20,at=25)
        self.refresh(35,30,120)
        self.assertEqual(self.canvas.selected_time,35)
        self.refresh(45,30,120)
        self.assertEqual(self.canvas.selected_time,45)

if __name__=='__main__':unittest.main()
