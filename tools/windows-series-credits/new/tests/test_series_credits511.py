import io,tempfile,unittest
from pathlib import Path
from core import Library,parse_m3u

def playlist(first='',second='',movie='',live=''):
    return io.StringIO('#EXTM3U\n'
      '#EXTINF:-1 group-title="Series" description="First plot" '+first+',Fixture Series S01E01\nhttps://example.test/series/fixture1.mp4\n'
      '#EXTINF:-1 group-title="Series" description="Second plot" '+second+',Fixture Series S01E02\nhttps://example.test/series/fixture2.mp4\n'
      '#EXTINF:-1 group-title="Movies" description="Movie plot" '+movie+',Fixture Movie\nhttps://example.test/movie/fixture.mp4\n'
      '#EXTINF:-1 group-title="Live" '+live+',Station\nhttps://example.test/live/station.ts\n')

class SeriesCreditsTests(unittest.TestCase):
    def test_credits_scope_and_missing(self):
        rows=list(parse_m3u(playlist(
          'series-cast="Ada Example, ADA EXAMPLE" series-director="Blair Fiction" cast="Casey Episode" director="Dana Episode"',
          'cast="unknown cast;https://invalid.test;<markup>" series-director="N/A"',
          'cast="Movie Actor" series-cast="Wrong Scope"',
          'cast="Live Actor" series-cast="Wrong Scope"')))
        self.assertEqual(rows[0][-1],'First plot\n\nCast: Ada Example\nDirector: Blair Fiction\nEpisode cast: Casey Episode\nEpisode director: Dana Episode')
        self.assertEqual(rows[1][-1],'Second plot')
        self.assertEqual(rows[2][-1],'Movie plot\n\nCast: Movie Actor')
        self.assertEqual(rows[3][-1],'')
    def test_normal_refresh_preserves_identity_and_preferences(self):
        with tempfile.TemporaryDirectory() as d:
            lib=Library(Path(d)/'library.db')
            try:
                lib.import_playlist('Synthetic',playlist())
                row=lib.page('series')[0];ident=row[0]
                lib.favorite(ident);lib.save_resume(ident,12345)
                self.assertEqual(row[4],'First plot')
                source=lib.sources()[0][0]
                lib.import_playlist('Synthetic',playlist('series-cast="Show Actor" cast="Episode Actor"','cast="Second Actor"'),refresh=source)
                self.assertEqual(lib.sources(),[(source,'Synthetic')])
                self.assertEqual(len(lib.page('series')),2)
                self.assertEqual(lib.item(ident)[5],'First plot\n\nCast: Show Actor\nEpisode cast: Episode Actor')
                self.assertEqual(lib.item(ident)[4],12345)
                self.assertEqual(lib.page('series',favorites=True)[0][0],ident)
                self.assertEqual(lib.page('series')[1][4],'Second plot\n\nEpisode cast: Second Actor')
                self.assertEqual(len(lib.episodes(ident)),2)
            finally:lib.close()
if __name__=='__main__':unittest.main()
