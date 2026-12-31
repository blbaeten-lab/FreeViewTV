from pathlib import Path
s=Path('app/src/main/java/com/freeview/tv/MainActivity.java').read_text()
d=s.split(' void playlistFormats3322(){',1)[1].split(' void playlistSetup3293()',1)[0]
assert 'enableDialogTour' not in d and 'openTour' not in d and 'button("Tour"' not in d
for token in ('"Xtream Codes"','"M3U URL"','"M3U / M3U8 File"','pickPlaylist()','playlistSetup3293(mode)','showPanel3291(d,panel)'):
 assert token in d,token
assert 'void learningCenter3794()' in s
print('Home playlist chooser no Tour; all three connection methods and separate tutorials retained.')
