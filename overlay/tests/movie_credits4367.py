from pathlib import Path
s=Path('app/src/main/java/com/freeview/tv/MainActivity.java').read_text()
assert 'readLimited(in,512000)' in s
assert 'parts[0].equals("movie")?MovieCredits4367.parse(movieCreditReader4367,info,root,movieData,parts[1]):MovieCredits4367.EMPTY' in s
assert 'MovieCredits4367.merge(previous.credits,result.credits)' in s
assert 'providerDetailsCache3415.get(providerKey3415(c));return d==null?"":d.credits.display()' in s
assert 'credits4367=movieDetail4020?label(movieCredits4367(c)' in s
assert 'credits4367.setMaxLines(Integer.MAX_VALUE);credits4367.setEllipsize(null)' in s
assert 'dialog.isShowing()&&creditsEpoch4367==backdropEpoch3407?movieCredits4367(c):""' in s
assert 'if(!synopsis141.isAttachedToWindow()||isDestroyed()||isFinishing()||!foreground110)return;' in s
assert 'onViewDetachedFromWindow(View v){synopsis141.removeCallbacks(refresh3541);}' in s
assert 'if(!c.url.equals(xtMedia69(address,parts[0],parts[1],parts[2])))' in s
assert 'if(epoch!=backdropEpoch3407)' in s
assert 'final android.util.LruCache<String,ProviderDetails3415> providerDetailsCache3415=new android.util.LruCache<>(128)' in s
assert 'scroll.setVerticalScrollBarEnabled(true);scroll.setFocusable(true)' in s
assert 'shell3643.addView(actions3286,new LinearLayout.LayoutParams(-1,-2))' in s
print("14 exact source checks: authorized existing request, source/stream cache key, bounded cache, stale guard, scroll/controls")
