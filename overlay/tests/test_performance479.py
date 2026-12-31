import tempfile, unittest
from pathlib import Path
from core import Library
from update_transaction import ProgressThrottle

class Performance479(unittest.TestCase):
    def test_progress_coalescing_and_retry(self):
        events=[]; now=[0.0]; report=ProgressThrottle(lambda *v:events.append(v),lambda:now[0])
        for n in range(1,100):report(n,100)
        report(100,100);report(0,0);report(1,100)
        self.assertEqual(events,[(1,100),(100,100),(0,0),(1,100)])
        now[0]=.2;report(20,100);self.assertEqual(events[-1],(20,100))
    def test_page_and_artwork_cache(self):
        with tempfile.TemporaryDirectory() as d:
            lib=Library(Path(d)/'db')
            try:
                lib.import_playlist('Demo',['#EXTINF:-1 group-title="Movies" tvg-logo="https://example.com/a.png",Demo','https://example.com/movie/1.mp4'])
                trace=[];lib.db.set_trace_callback(trace.append)
                for _ in range(20):
                    rows=lib.page('movies');self.assertEqual(len(rows),1);ident=rows[0][0];rows.clear()
                    art=lib.artwork([ident]);self.assertTrue(art);art.clear()
                self.assertEqual(sum('SELECT id,name,grp,tvg,description,favorite' in x for x in trace),1)
                self.assertEqual(sum('SELECT m.id,m.logo,i.mode,i.value FROM media m LEFT JOIN source_inputs' in x for x in trace),1)
                lib.favorite(ident);self.assertEqual(lib.page('movies')[0][-1],1)
                with lib.db:lib.db.execute('UPDATE media SET logo=? WHERE id=?',('https://example.com/b.png',ident))
                self.assertEqual(lib.artwork([ident])[ident],'https://example.com/b.png')
            finally:lib.close()
