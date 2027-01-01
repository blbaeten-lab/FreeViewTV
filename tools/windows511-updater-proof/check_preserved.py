import json,sqlite3,sys
from pathlib import Path
evidence=Path(sys.argv[1]);f=json.loads((evidence/'fixture.json').read_text())
with sqlite3.connect(f['db']) as db:
 row=db.execute('SELECT id,source,name,favorite,resume,description FROM media WHERE id=?',(f['movieId'],)).fetchone()
 assert row==(f['movieId'],f['source'],'Fixture Movie',1,12345,'Original synopsis'),row
 assert db.execute('SELECT count(*) FROM media').fetchone()[0]==2
 assert db.execute('SELECT name FROM sources WHERE id=?',(f['source'],)).fetchone()[0]=='Synthetic'
assert Path(f['offline']).read_bytes()==b'Elite Vision synthetic preserved offline marker'
print('PASS startup after native automatic handoff: same library, source and movie ID, favorite, resume, synopsis and offline marker preserved.')
