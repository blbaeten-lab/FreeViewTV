#!/usr/bin/env python3
"""Create a synthetic legacy playlist database and app preference fixture, not real user data."""
import base64,hashlib,json,sqlite3,sys,xml.etree.ElementTree as ET
from pathlib import Path
out=Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
db=sqlite3.connect(out/'xtream74-4368.sqlite')
db.executescript('''
CREATE TABLE items(kind TEXT NOT NULL,g TEXT NOT NULL,name TEXT NOT NULL,url TEXT NOT NULL,epg TEXT,logo TEXT,description TEXT,PRIMARY KEY(kind,url));
CREATE TABLE trailers3394(url TEXT PRIMARY KEY,trailer TEXT NOT NULL);
CREATE TABLE backdrops3407(url TEXT PRIMARY KEY,artwork TEXT NOT NULL);
CREATE INDEX browse_kind ON items(kind,name COLLATE NOCASE,url);
CREATE INDEX browse_group ON items(kind,g COLLATE NOCASE,name COLLATE NOCASE,url);
''')
db.executemany('INSERT INTO items VALUES(?,?,?,?,?,?,?)',[
 ('vod','Synthetic Movies','Synthetic Poster Movie','http://10.0.2.2:18082/movie/synthetic.mp4','','/art/cover.jpg?sig=x%2By','Synthetic original description'),
 ('series','Synthetic Series','Synthetic Series S01E01','http://10.0.2.2:18082/series/synthetic.mp4','','/art/cover.jpg?sig=x%2By','Synthetic episode description')])
db.executescript('CREATE TABLE totals AS SELECT kind,g,count(*) AS n FROM items GROUP BY kind,g;CREATE INDEX totals_kind_group83 ON totals(kind,g COLLATE NOCASE);')
assert db.execute('PRAGMA quick_check').fetchone()==('ok',);db.close()
root=ET.parse(out/'original-prefs.xml').getroot() if (out/'original-prefs.xml').exists() else ET.Element('map')
for node in list(root):
 if node.get('name') in ('playlists58','playlist','favorites'):root.remove(node)
ET.SubElement(root,'string',name='playlists58').text=json.dumps([{'id':'4368','url':'http://10.0.2.2:18081/get.php?username=synthetic&password=synthetic','name':'Synthetic Upgrade Library','enabled':True,'downloaded':2,'importStatus':'Saved'}])
movie='http://10.0.2.2:18082/movie/synthetic.mp4'
favorites=ET.SubElement(root,'set',name='favorites')
ET.SubElement(favorites,'string').text=movie
resume='resume92_'+base64.b64encode(hashlib.sha256(movie.encode()).digest()).decode()
for node in list(root):
 if node.get('name')==resume:root.remove(node)
ET.SubElement(root,'long',name=resume,value='12345')
ET.ElementTree(root).write(out/'MainActivity.xml',encoding='utf-8',xml_declaration=True)
(out/'synthetic-offline-marker.txt').write_text('Synthetic offline preservation marker\n')
