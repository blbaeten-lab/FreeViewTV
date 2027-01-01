import os,sys
sys.path.insert(0,os.environ['ELITE_TEST_SOURCE'])
from core import Library
lib=Library(sys.argv[1])
try:
    ident=lib.page('movies')[0][0]
    assert lib.artwork([ident])[ident]=='https://playlist.invalid/nested/posters/sample.png?sig=x%2By,c'
    assert lib.db.execute('select logo,favorite,resume from media where id=?',(ident,)).fetchone()==('posters/sample.png?sig=x%2By,c',1,12345)
    assert lib.item(ident)[5]=='A synthetic plot', 'No invented cast on existing catalog'
finally:lib.close()
print('Existing relative artwork resolved with favorites/resume preserved; no network.')
