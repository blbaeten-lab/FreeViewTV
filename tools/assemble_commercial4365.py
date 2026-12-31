#!/usr/bin/env python3
"""Apply the proven legacy-artwork origin correction to the exact public 4363 baseline."""
from pathlib import Path,PurePosixPath
from zipfile import ZipFile,ZIP_DEFLATED
import hashlib,stat,sys
base,out=map(Path,sys.argv[1:3])
if hashlib.sha256(base.read_bytes()).hexdigest()!='b3a49f6894b984c668e0e5974d7bf10cf823a18ecb35fd957b6a49b7dd9b5693':raise SystemExit('4363 baseline digest mismatch')
java='app/src/main/java/com/freeview/tv/MainActivity.java'
gradle='app/build.gradle'
patches={
 java:{
  'String poster="Free Series".equals(section)?seriesCover3338(c):PosterUrl4092.resolve(PosterUrl4092.origin(c.url),c.logo);':'String poster="Free Series".equals(section)?seriesCover3338(c):posterAddress4188(c);',
  'final String artUrl298=collection?seriesCover3338(c):PosterUrl4092.stored(null,c.url,c.logo);':'final String artUrl298=collection?seriesCover3338(c):posterAddress4188(c);',
  'String url3596=seriesNearby3596?seriesCover3338(c):PosterUrl4092.stored(null,c.url,c.logo);':'String url3596=seriesNearby3596?seriesCover3338(c):posterAddress4188(c);',
  'final String source=c.source125, group=c.group, name=seriesName125(c.name), origin=section;':'final String source=c.source125, group=c.group, name=seriesName125(c.name), origin=section;\n  final String episodeCoverOrigin4365=coverOrigins3340().get(source);',
  'e.logo=PosterUrl4092.stored(null,e.url,cursor.isNull(4)?"":cursor.getString(4));':'e.logo=PosterUrl4092.stored(episodeCoverOrigin4365,e.url,cursor.isNull(4)?"":cursor.getString(4));'},
 gradle:{'versionCode 4363':'versionCode 4365',"versionName '4363.0'":"versionName '4365.0'"}}
test='tests/PosterOriginParity4365Test.java'
testpath=Path(__file__).resolve().parents[1]/'overlay'/test
with ZipFile(base) as source,ZipFile(out,'w',ZIP_DEFLATED) as result:
 if source.testzip() is not None:raise SystemExit('invalid baseline ZIP')
 seen=set();changed=set()
 for item in source.infolist():
  path=PurePosixPath(item.filename)
  if path.is_absolute() or '..' in path.parts or item.filename in seen or stat.S_ISLNK(item.external_attr>>16):raise SystemExit('unsafe entry')
  seen.add(item.filename);data=source.read(item)
  if item.filename in patches:
   text=data.decode()
   for old,new in patches[item.filename].items():
    if text.count(old)!=1:raise SystemExit('unexpected source anchor '+old[:80])
    text=text.replace(old,new)
   data=text.encode();changed.add(item.filename)
  result.writestr(item,data)
 if changed!=set(patches) or test in seen:raise SystemExit('incomplete patch')
 result.write(testpath,test)
with ZipFile(out) as result:
 if result.testzip() is not None:raise SystemExit('invalid candidate ZIP')
print('Commercial 4365 validation source SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
