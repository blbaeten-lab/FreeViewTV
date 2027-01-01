from pathlib import Path
import sys,hashlib
base=Path(sys.argv[1]).read_text()
candidate=Path(sys.argv[2]).read_text()
def method(s,name):
 start=s.index(name);brace=s.index('{',start);level=1;i=brace+1
 while level:
  if s[i]=='{':level+=1
  elif s[i]=='}':level-=1
  i+=1
 return s[start:i]
# Baseline unapproved built-in defaults/links (do not fetch).
assert 'getBoolean("builtin62_"+i,true)' in base
assert 'https://iptv-org.github.io' in base
# Candidate: guard the actual startup/network paths, not merely hidden buttons.
assert 'return AuthorizedContentPolicy4370.bundledCatalogAllowed();' in method(candidate,'boolean builtinEnabled62(')
for name,flag in [('void refreshCatalog(','fetchingUS'),('void refreshMedia(','fetchingMedia')]:
 assert f'!AuthorizedContentPolicy4370.bundledCatalogAllowed()||{flag}' in method(candidate,name)
assert 'final String officialFeed="";' in candidate
assert 'final String[] builtinURLs62={"","",""};' in candidate
assert 'builtinNames62[j]' not in method(candidate,'void manageList3338(')
for url in ['https://iptv-org.github.io','https://archivewatch.org','https://biskyt.github.io','https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4','https://www.directv.com/guide/myfree-directv']:
 assert url not in candidate,url
# Preserve the exact user-supplied saved playlist/import, guide and playback logic.
for name in ['void remoteM3U302(','void importM3Disk81(','void xtImport69(','void restoreCache(','void persist58(','void rebuild58(boolean playlistChanged3973,String changedKind3995)','void discoverGuide381(','void showTitle124(Channel c,Runnable episodeBack4042)','void showSeasons97(']:
 assert method(base,name)==method(candidate,name),name
print('PASS source differential: unaudited bundled feed defaults and URLs removed/guarded; user playlists, import, source vault, provider guide, title details and playback paths unchanged')
