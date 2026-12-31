from pathlib import Path
s=Path('app/src/main/java/com/freeview/tv/MainActivity.java').read_text()
r=s.split(' void restoreGuideSurface4188(int token){',1)[1].split(' void toggle(){',1)[0]
# Baseline 4188 merely made parent visible; it could not restore hidden list/header or stale measured pane.
for needle in ['workspace.setOrientation(LinearLayout.VERTICAL)','side.setLayoutParams(new LinearLayout.LayoutParams(-1,0,2.8f))','list.setVisibility(gallery?View.GONE:View.VISIBLE)','library.setVisibility(gallery?View.VISIBLE:View.GONE)','guideHeader.setVisibility(GuideReturnR192.showTimeline','GuideReturnR192.rowsNeedRepair','guideReturnRepairTokenR192=token','GuideReturnR192.selected','guideReturnFocusTokenR192!=token']:
 assert needle in r,needle
assert 'stopPlayback' not in r and 'player.prepare()' not in r and 'openSection(' not in r and 'load(' not in r
assert 'sectionOpening3310' in r and 'guideReturnOpeningR192' in r and 'requestAdoptedSurface3784()' in r
print('Fullscreen guide pane, child visibility, bounded current-page repair, focus and unchanged player verified.')
