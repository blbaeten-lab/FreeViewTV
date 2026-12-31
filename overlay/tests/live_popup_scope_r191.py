"""Exact adapter and selected call sites; source-level checks, not device UI automation."""
from pathlib import Path
import sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
src=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
targets=[
 '"Record "+title','"Record "+c.name','"Recording duration • authorized streams only"','"Start in… (keep app open)"',
 'f.getName()','"Delete this recording?"','"No active stream"','text?"No subtitle tracks available":"No audio tracks available"',
 'c.name).setMessage(c.group+"\\n"','c.name).setMessage(c.group)','c.name+" • Program schedule"','"Current channel"','"Live TV layout"',
 '"Channel temporarily unavailable"','"Missing stream address"','c.name).setMessage("Online via "','current==null?"Program guide":current.name',
 'title).setMessage("Open a Live TV category first to load channels."','c.name).setMessage("No program listings for the selected time."',
 'GuideBrowse4002.title(e.title)','"Automatic Multi-Screen layout"'
]
prefix='new LivePopupR192().setTitle('
for t in targets: assert src.count(prefix+t)==1,t
assert src.count(prefix)==len(targets)
adapter=src.split(' final class LivePopupR192 {',1)[1].split(' final class Menu3338 {',1)[0]
for token in ('LivePopupPolicyR192.styled(television(),entries.length)','new AlertDialog.Builder(MainActivity.this)','nativeDialog.setSingleChoiceItems(entries,selected,pick)',
 'if(!LivePopupPolicyR192.closeOnPick(singleChoice)){selected=index;','pick.onClick(dialog,index);','finally{dialog.dismiss();}','action.onClick(dialog,which)','dialog.setCancelable(true)',
 'dialog.setCanceledOnTouchOutside(true)','new VisionBackdrop292()','stylePrimary3688(button)','flatOption3285(row)','setNextFocusDownId','setNextFocusUpId','initial.requestFocus()',
 'if(isDestroyed()||isFinishing())return null','LivePopupPolicyR192.validPick(index,entries.length)'):
 assert token in adapter,token
assert 'setOnCancelListener' not in adapter # device Back must never invoke a negative action.
for sensitive in ('"Xtream Codes • Authorized provider"','"XMLTV program guide (authorized source)"','"Rename recording"','"Elite Vision account"','"Check purchase status"'):
 assert 'new AlertDialog.Builder(this).setTitle('+sensitive in src,sensitive
if len(sys.argv)>2:
 original=(Path(sys.argv[2])/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
 start=src.index(' /** Common TV-only modal')
 end=src.index(' final class Menu3338 {',start)
 restored=src[:start]+src[end:]
 for t in targets: restored=restored.replace(prefix+t,'new AlertDialog.Builder(this).setTitle('+t)
 restored=restored.replace('Dialog unavailable4088=new AlertDialog.Builder(this)','AlertDialog unavailable4088=new AlertDialog.Builder(this)')
 restored=restored.replace('if(unavailable4088 instanceof AlertDialog){Button b=((AlertDialog)unavailable4088).getButton(which);if(b!=null)stylePrimary3688(b);}','Button b=unavailable4088.getButton(which);if(b!=null)stylePrimary3688(b);')
 assert restored==original,"Unrelated MainActivity bytes changed"
print(f'{len(targets)} exact popup call sites; TV-only renderer, focus, selection, cancellation, exclusions and callback source checks passed')
