import os,sys,shutil,io,tempfile
from pathlib import Path
sys.path.insert(0,os.environ['ELITE_TEST_SOURCE'])
from core import Library
with tempfile.TemporaryDirectory() as d:
    copy=Path(d)/'library-copy.sqlite3'
    shutil.copy2(sys.argv[1],copy)
    lib=Library(str(copy))
    try:
        original=lib.page('movies')[0][0]
        source=lib.sources()[0][0]
        assert lib.item(original)[5]=='A synthetic plot'
        assert lib.db.execute('select favorite,resume from media where id=?',(original,)).fetchone()==(1,12345)
        def listing(cast):
            return io.StringIO('#EXTM3U\n#EXTINF:-1 group-title="News",Only local test\nhttps://example.invalid/live/demo.ts\n#EXTINF:-1 group-title="Movies" tvg-logo="posters/sample.png?sig=x%2By,c" description="A synthetic plot" cast="'+cast+'" director="Cora Fiction",Synthetic relative artwork\nhttps://streams.invalid/movie/demo.mp4\n')
        for c in ['Ada Example','Ben Sample','Ben Sample']:
            lib.import_playlist('Synthetic Upgrade Fixture',listing(c),refresh=source,source_input=('url','https://playlist.invalid/nested/get.php?username=synthetic&password=synthetic'))
            assert lib.page('movies')[0][0]==original
            assert lib.item(original)[5]=='A synthetic plot\n\nCast: '+c+'\nDirector: Cora Fiction'
            assert lib.db.execute('select favorite,resume from media where id=?',(original,)).fetchone()==(1,12345)
            assert lib.artwork([original])[original]=='https://playlist.invalid/nested/posters/sample.png?sig=x%2By,c'
        print('Normal synthetic refresh on copied old 505 DB: same title ID, favorites/resume preserved, explicit credits updated without duplicates, artwork preserved; no network.')
    finally:lib.close()
