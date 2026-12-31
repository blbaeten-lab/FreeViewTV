from pathlib import Path
import sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
# Exact reader and listener paths. R191 first emits only one candidate and immediately terminally stops every HTTP missing error.
assert 'hintsR192.reserve(ColdLive3665.offer(' in s,'quarantined first hint blocks the next candidate until full page completion'
assert 'hintsR192.claim(ownsR192,validMulti3606(hint3665)&&autoLiveAllowed3624(hint3665)' in s
assert 'prepareEarlyLive3665("TV Guide",true,hint3665)' in s
assert 'ColdLive3665.owned(token,generation74,browseCancel77==signal77,signal77.isCanceled())' in s
assert 'final LiveSegmentRetryR192 segmentRetryR192=new LiveSegmentRetryR192()' in s
assert 'segmentRetryR192.playing();liveAvailability3624.playing' in s
i=s.index('if(!media(current)&&LiveUnavailable3620.missing(httpStatus3620(e)))')
j=s.index('if(Offline1569.stopError',i)
branch=s[i:j]
for token in ('segmentRetryR192.claim(codeR192,current.url,failedLiveRequestR192(e),mimeR192,','!recoveryPending117&&retries<recoveryLimit112()','Reconnect547.allowed(foreground110,owner134.getPlayWhenReady(),owner134.getPlaybackSuppressionReason())','recoverLive110("Live media segment unavailable • refreshing same channel");if(recoveryPending117)return;','showLiveUnavailable3620(owner134,current,codeR192);return;'):
 assert token in branch,token
recovery=s.split(' void recoverLive110(String reason)',1)[1].split('\n',1)[0]
assert 'if(player!=active||current!=channel)return;' in recovery
assert 'active.stop();active.seekToDefaultPosition();' in recovery and 'active.prepare();active.play();' in recovery
print('Cold live early candidate and bounded same-channel error recovery source integration passed')
