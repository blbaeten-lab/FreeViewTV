"""Inspect the exact source integration: no worker growth, no interruption, scope only at admission."""
from pathlib import Path
s=Path('app/src/main/java/com/freeview/tv/MainActivity.java').read_text()
fetch=s.split(' void fetchLogo(String url,boolean',1)[1].split(' void downloadArt3333(',1)[0]
download=s.split(' void downloadArt3333(',1)[1].split(' boolean publishArtwork3940(',1)[0]
assert 'discardQueuedPosters4189(){posterScope4194.advance();PosterQueue4189.discard' in s
assert fetch.count('posterScope4194.admits(posterRequest4026,scope4194)')==2
assert download.count('posterScope4194.admits(posterRequest4026,scope4194)')==1
assert download.index('posterScope4194.admits')<download.index('PosterTransport4094.open')
assert '(loaded3636||posterRequest4026||liveRequest4194)' in fetch
assert '(success||posterRequest4026||liveRequest4194)' in download
assert 'ArtworkRetry3975.blocked' in fetch and 'ArtworkRetry3975.blocked' in download
assert 'ThreadPoolExecutor(3,3,15L' in s and 'ThreadPoolExecutor(2,2,15L' in s
assert 'new ArtworkBudget2745(24)' in s and 'speculative3957?16:0' in fetch
assert 'VisibleArtwork4046.refreshDelay(mediaSection61())' in s
assert 'if(logoWorkAllowed2721()&&artworkRefreshQueued309.compareAndSet(false,true))' in s
print('Exact source admission, active-download independence, live release callback, worker cap and pressure/backoff guards passed')
