from pathlib import Path
import sys,hashlib,zipfile
base=Path(sys.argv[1]); dst=Path(sys.argv[2])
assert hashlib.sha256(base.read_bytes()).hexdigest()=="7ab6d011d741b00c1148f2ffdb3739b6a1bac67155a5010d4351dd795e544eb1"
with zipfile.ZipFile(base) as z:
    assert z.testzip() is None
    z.extractall(dst)
def edit(path,pairs):
    p=dst/path;s=p.read_text()
    for old,new in pairs:
        assert s.count(old)==1,(path,old,s.count(old))
        s=s.replace(old,new)
    p.write_text(s)
j="app/src/main/java/com/freeview/tv/"
edit(j+"MovieCredits4367.java",[
('  if(reader==null||requestedId==null||!requestedId.matches("[0-9]{1,18}"))return EMPTY;',
 '  return parse(reader,info,root,movieData,requestedId,false);\n }\n static MovieCredits4367 parse(Reader reader,Object info,Object root,Object movieData,String requestedId,boolean series){\n  if(reader==null||requestedId==null||!requestedId.matches("[0-9]{1,18}"))return EMPTY;'),
('(!sameId(reader.field(o,"vod_id"),requestedId)||!sameId(reader.field(o,"stream_id"),requestedId))',
 '(series?!sameId(reader.field(o,"series_id"),requestedId):(!sameId(reader.field(o,"vod_id"),requestedId)||!sameId(reader.field(o,"stream_id"),requestedId)))')
])
edit(j+"MainActivity.java",[
('parts[0].equals("movie")?MovieCredits4367.parse(movieCreditReader4367,info,root,movieData,parts[1]):MovieCredits4367.EMPTY',
 'MovieCredits4367.parse(movieCreditReader4367,info,root,movieData,parts[1],parts[0].equals("series"))'),
('credits4367=movieDetail4020?label(movieCredits4367(c)',
 'credits4367=(movieDetail4020||collection&&!c.external)?label(movieCredits4367(c)'),
('synopsisScroll3790.addView(synopsis,new ScrollView.LayoutParams(-1,-2));',
 'LinearLayout seriesInfo4368=new LinearLayout(this);seriesInfo4368.setOrientation(1);TextView cast4368=label(movieCredits4367(seriesTitle),television()?16:14,0xffc9d5e4);cast4368.setVisibility(cast4368.getText().length()==0?View.GONE:View.VISIBLE);seriesInfo4368.addView(cast4368,new LinearLayout.LayoutParams(-1,-2));seriesInfo4368.addView(synopsis,new LinearLayout.LayoutParams(-1,-2));synopsisScroll3790.addView(seriesInfo4368,new ScrollView.LayoutParams(-1,-2));'),
('ProviderDetails3415 metadata3603=providerDetails3415(seriesTitle);if(!desc.isEmpty())',
 'ProviderDetails3415 metadata3603=providerDetails3415(seriesTitle);String credits=movieCredits4367(seriesTitle);setLabel3263(cast4368,credits);cast4368.setVisibility(credits.isEmpty()?View.GONE:View.VISIBLE);if(!desc.isEmpty())'),
('(!metadataReady3603&&desc.isEmpty())','!metadataReady3603'),
('org.json.JSONObject seasons=new org.json.JSONObject(readLimited(in,16000000)).optJSONObject("episodes");',
 'org.json.JSONObject response4368=new org.json.JSONObject(readLimited(in,16000000));org.json.JSONObject info4368=response4368.optJSONObject("info");final MovieCredits4367 creditsFromEpisodes4368=MovieCredits4367.parse(movieCreditReader4367,info4368,response4368,null,id,true);final String descriptionFromEpisodes4368=Description3481.longest(descriptionFields3481(info4368),descriptionFields3481(response4368));runOnUiThread(()->{if(isDestroyed()||isFinishing()||request3487!=episodeRequest3487||opening3487!=sectionOpening3310)return;String key=providerKey3415(c);ProviderDetails3415 old=providerDetailsCache3415.get(key);providerDetailsCache3415.put(key,new ProviderDetails3415(old==null?"":old.scene,old==null?"":old.trailer,HorizonCache3523.keepDescription(old==null?"":old.description,descriptionFromEpisodes4368),MovieCredits4367.merge(old==null?MovieCredits4367.EMPTY:old.credits,creditsFromEpisodes4368),old!=null&&old.confirmed));});org.json.JSONObject seasons=response4368.optJSONObject("episodes");'),
('  if(group!=null)for(Channel episode:group){','  String remembered4368=seriesCoverMemory4191.fallback(key4191);if(!remembered4368.isEmpty())return remembered4368;\n  if(group!=null)for(Channel episode:group){'),
('"     Available  •  "+v','(v>installedBuild123()?"     Available  •  ":"     Published release  •  ")+v'),
('v>installedBuild123()?"A signed update is available":"You are up to date"','v>installedBuild123()?"A signed update is available":v<installedBuild123()?"Installed version is newer than the published release":"You are up to date"')
])
edit("app/build.gradle",[("versionCode 4367","versionCode 4368"),("versionName '4367.0'","versionName '4368.0'")])
edit("tests/movie_credits4367.py",[
('parts[0].equals("movie")?MovieCredits4367.parse(movieCreditReader4367,info,root,movieData,parts[1]):MovieCredits4367.EMPTY','MovieCredits4367.parse(movieCreditReader4367,info,root,movieData,parts[1],parts[0].equals("series"))'),
('credits4367=movieDetail4020?label(movieCredits4367(c)','credits4367=(movieDetail4020||collection&&!c.external)?label(movieCredits4367(c)')
])
edit("tests/MovieCredits4367Test.java",[
('  System.out.println("17 movie credit parsing, identity, limits, missing-data, cache merge and display cases passed");',
 '  assert MovieCredits4367.parse(R,data("series_id",42,"cast","Rick Sample"),null,null,"42",true).display().equals("Cast: Rick Sample");\n  assert MovieCredits4367.parse(R,data("series_id",43,"cast","Wrong Series"),null,null,"42",true).display().isEmpty();\n  assert MovieCredits4367.parse(R,data("actors",Arrays.asList("Alex Sample","Blair Example")),null,null,"42",true).display().equals("Cast: Alex Sample, Blair Example");\n  System.out.println("20 movie and series credit parsing, identity, limits, missing-data, cache merge and display cases passed");')
])
print("4368 exact-base patch applied")
