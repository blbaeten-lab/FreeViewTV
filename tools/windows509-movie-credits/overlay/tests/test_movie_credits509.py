import io,tempfile,unittest
from pathlib import Path
from core import Library,parse_m3u,movie_description_with_credits
class MovieCreditsTests(unittest.TestCase):
    def test_fields_and_limits(self):
        self.assertEqual(movie_description_with_credits('Plot',{'cast':'Ada Example; ADA EXAMPLE | Ben Sample','director':'Cora Fiction'}),'Plot\n\nCast: Ada Example, Ben Sample\nDirector: Cora Fiction')
        self.assertEqual(movie_description_with_credits('',{'cast':'https://example.test/secret','actors':'Ada Example','director':'N/A'}),'Cast: Ada Example')
        self.assertEqual(movie_description_with_credits('Plot\nCast: Existing',{'cast':'New','director':'Cora Fiction'}),'Plot\nCast: Existing\n\nDirector: Cora Fiction')
        self.assertEqual(movie_description_with_credits('Plot',{'cast':'<markup>;a@b;username=secret;unknown cast','director':'\u202eFake'}),'Plot')
        self.assertEqual(len(movie_description_with_credits('',{'cast':','.join('Name '+str(i) for i in range(50))}).split(', ')),12)
    def test_movie_scoping_and_refresh(self):
        def playlist(cast):
            return io.StringIO('#EXTM3U\n#EXTINF:-1 group-title="Movies" description="Plot" cast="'+cast+'" director="Cora Fiction",Fixture\nhttps://example.test/movie/fixture.mp4\n#EXTINF:-1 group-title="Live" cast="Wrong",Station\nhttps://example.test/live/station.ts\n')
        with tempfile.TemporaryDirectory() as d:
            lib=Library(Path(d)/'library.db')
            try:
                lib.import_playlist('Synthetic',playlist('Ada Example'))
                row=lib.page('movies')[0];ident=row[0];lib.favorite(ident);lib.save_resume(ident,4321)
                self.assertEqual(row[4],'Plot\n\nCast: Ada Example\nDirector: Cora Fiction')
                self.assertEqual(lib.page('live')[0][4],'')
                lib.import_playlist('Synthetic',playlist('Ben Sample'),refresh=lib.sources()[0][0])
                self.assertEqual(lib.item(ident)[5],'Plot\n\nCast: Ben Sample\nDirector: Cora Fiction')
                self.assertEqual(lib.item(ident)[4],4321);self.assertEqual(len(lib.page('movies',favorites=True)),1)
            finally:lib.close()
if __name__=='__main__':unittest.main()
