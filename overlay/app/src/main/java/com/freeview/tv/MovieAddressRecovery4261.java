package com.freeview.tv;
import java.util.function.BooleanSupplier;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
/** Resolve only the selected movie, after the active player is stopped. */
final class MovieAddressRecovery4261 {
 static final class Result {final String address,detail;final boolean confirm;Result(String a,String d){this(a,d,false);}Result(String a,String d,boolean c){address=a;detail=d;confirm=c;}}
 static boolean usable(EliteStreamConnection.Result r){return (r.status==200||r.status==206)&&!EliteRetryGate.blocks(r);}
 static Result resolve(String original,String api,String title,int status,BooleanSupplier active){
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(75);
  EliteStreamConnection.Result initial=EliteStreamConnection.probe(original,false,deadline,active,false,true,MovieTransport4195.AGENT);
  String detail="Original address check: "+initial.text();
  if(!active.getAsBoolean())return new Result(null,"Canceled");
  // The prior player error is historical. Retry the exact selected address once when the current
  // non-range probe responds instead of browsing other addresses or provider catalog first.
  if((status==404||status==0)&&usable(initial))return new Result(original,"Original address responds • retry same address; media not yet verified");
  // A 404 without a nested exception still warrants a real request check. Never try alternative paths for authorization failures.
  if(status!=404&&initial.status!=404)return new Result(null,detail);
  if(initial.status==401||initial.status==403||initial.status==429)return new Result(null,detail);
  LinkedHashSet<String> candidates=new LinkedHashSet<>(); LinkedHashMap<String,java.util.List<String>> stale=new LinkedHashMap<>(); boolean catalogComplete=false;
  String normalized=MovieRequest4260.alternative(original,404,false);if(normalized!=null)candidates.add(normalized);
  String metadata="Provider metadata unavailable";
  if(api!=null&&active.getAsBoolean()){
   HttpURLConnection c=null;
   try{c=(HttpURLConnection)new URL(api).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(2000);c.setReadTimeout(2000);c.setRequestProperty("User-Agent",MovieTransport4195.AGENT);
    int response=c.getResponseCode();metadata="Provider metadata HTTP "+response;
    if(response==200)try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
     byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(!active.getAsBoolean()||System.nanoTime()>=deadline||out.size()+n>512000)break;out.write(bytes,0,n);}if(n==-1){org.json.JSONObject root=new org.json.JSONObject(out.toString("UTF-8"));org.json.JSONObject data=root.optJSONObject("movie_data");if(data!=null){String id=data.optString("stream_id","");String ext=data.optString("container_extension","");String direct=data.optString("direct_source","");java.util.List<String> fresh=MovieMetadata4262.candidates(original,api,id,ext,direct);candidates.addAll(fresh);metadata+=" • Movie metadata alternatives: "+fresh.size()+(id.isEmpty()?" • ID from request":"");}else metadata+=" • No movie_data";}else metadata+=" • Response incomplete";
    }
   }catch(Exception ignored){metadata+=" • Lookup failed: "+ignored.getClass().getSimpleName();}finally{if(c!=null)c.disconnect();}
  }
  // Try small, same-movie address corrections before reading a very large catalog.
  candidates.addAll(MovieProvider4269.currentAddresses(original,api));
  String alternate=MovieRetry4248.alternate(original);if(alternate!=null)candidates.add(alternate);
  candidates.remove(original);Set<String> checked=new HashSet<>();MovieProbeBudget4271 budget=new MovieProbeBudget4271();
  for(String candidate:candidates){if(!active.getAsBoolean()||System.nanoTime()>=deadline||budget.exhausted(MovieProbeBudget4271.Phase.EARLY))break;if(!budget.take(MovieProbeBudget4271.Phase.EARLY,candidate))continue;checked.add(candidate);EliteStreamConnection.Result r=EliteStreamConnection.probe(candidate,false,Math.min(deadline,System.nanoTime()+TimeUnit.SECONDS.toNanos(5)),active,false,true,MovieTransport4195.AGENT);if(usable(r)&&active.getAsBoolean())return new Result(candidate,"Verified alternate address");}
  candidates.clear();
  // A successful detail response can contain no address changes. Consult the current catalog
  // using only the exact requested ID, with bounded response size/time and no title guessing.
  if(candidates.isEmpty()&&api!=null&&active.getAsBoolean()&&System.nanoTime()<deadline){
   String catalog=MovieCatalog4263.endpoint(api);String wanted=MovieMetadata4262.requestedId(api);
   if(catalog!=null){HttpURLConnection c=null;
    try{c=(HttpURLConnection)new URL(catalog).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(2000);c.setReadTimeout(8000);c.setRequestProperty("User-Agent",MovieTransport4195.AGENT);c.setRequestProperty("Accept-Encoding","identity");
     int response=c.getResponseCode();metadata+=" • Catalog HTTP "+response;
     if(response==200)try(android.util.JsonReader reader=new android.util.JsonReader(new java.io.InputStreamReader(new CatalogInput4263(c.getInputStream(),deadline-TimeUnit.SECONDS.toNanos(5),active),java.nio.charset.StandardCharsets.UTF_8))){
      reader.beginArray();int scanned=0;boolean found=false;
      while(scanned<1000000&&active.getAsBoolean()&&System.nanoTime()<deadline-TimeUnit.SECONDS.toNanos(5)&&reader.hasNext()){
       scanned++;String id="",ext="",direct="",name="";if(reader.peek()!=android.util.JsonToken.BEGIN_OBJECT){reader.skipValue();continue;}reader.beginObject();
       while(reader.hasNext()){String field=reader.nextName();if(field.equals("stream_id")||field.equals("container_extension")||field.equals("direct_source")||field.equals("name")){String value="";android.util.JsonToken token=reader.peek();if(token==android.util.JsonToken.STRING||token==android.util.JsonToken.NUMBER)value=reader.nextString();else reader.skipValue();if(field.equals("stream_id"))id=value;else if(field.equals("container_extension"))ext=value;else if(field.equals("name"))name=value;else direct=value;}else reader.skipValue();}
       reader.endObject();if(MovieProvider4269.titleMatch(title,name)&&stale.size()<9){java.util.List<String> replacement=MovieSourceMemory4268.catalogAddresses(original,wanted,id,ext,direct,api);if(!replacement.isEmpty())stale.computeIfAbsent(id,k->new java.util.ArrayList<>()).addAll(replacement);}if(wanted.equals(id)){found=true;java.util.List<String> fresh=MovieCatalog4263.candidates(original,api,id,ext,direct);candidates.addAll(fresh);metadata+=" • Catalog alternatives: "+fresh.size();break;}
      }
      catalogComplete=!found&&active.getAsBoolean()&&!reader.hasNext();
      if(!found)metadata+=" • Exact catalog ID not found • Rows scanned: "+scanned;
     }
    }catch(CatalogLimit4264 e){metadata+=" • Catalog limit: "+e.getMessage();}catch(Exception e){metadata+=" • Catalog lookup: "+e.getClass().getSimpleName();}finally{if(c!=null)c.disconnect();}
   }
  }
  candidates.remove(original);candidates.removeAll(checked);
  for(String candidate:candidates){if(!active.getAsBoolean()||System.nanoTime()>=deadline||budget.exhausted(MovieProbeBudget4271.Phase.CATALOG))break;if(!budget.take(MovieProbeBudget4271.Phase.CATALOG,candidate))continue;EliteStreamConnection.Result r=EliteStreamConnection.probe(candidate,false,Math.min(deadline,System.nanoTime()+TimeUnit.SECONDS.toNanos(5)),active,false,true,MovieTransport4195.AGENT);if(usable(r)&&active.getAsBoolean())return new Result(candidate,"Verified alternate address");}
  if(catalogComplete&&stale.size()==1&&initial.status==404&&active.getAsBoolean()&&System.nanoTime()<deadline){for(String replacement:new LinkedHashSet<>(stale.values().iterator().next())){if(!active.getAsBoolean()||System.nanoTime()>=deadline||budget.exhausted(MovieProbeBudget4271.Phase.STALE))break;if(!budget.take(MovieProbeBudget4271.Phase.STALE,replacement))continue;EliteStreamConnection.Result r=EliteStreamConnection.probe(replacement,false,Math.min(deadline,System.nanoTime()+TimeUnit.SECONDS.toNanos(5)),active,false,true,MovieTransport4195.AGENT);if(usable(r)&&active.getAsBoolean())return new Result(replacement,"Current catalog normalized title match • "+MovieSourceLabel4264.label(replacement),true);}}
  metadata+=" • Normalized title replacement candidates: "+stale.size();
  return new Result(null,detail+" • Alternate addresses checked: "+budget.count()+"\n"+metadata);
 }
 static String report(String selected,String requested,int status,long offset,long length,boolean retried){return "4274 • "+(status==0?"HTTP response code unavailable":("HTTP "+status))+" • "+MovieSourceLabel4264.label(selected)+" • Fingerprint: "+MovieDiagnostics4070.fingerprint(selected)+"\n"+(requested==null?"Request address unavailable":(selected.equals(requested)?"Original request":"Secondary request: "+MovieDiagnostics4070.fingerprint(requested)))+" • "+(offset<0?"Byte offset unavailable":("Byte offset "+offset))+" • Retry: "+(retried?"yes":"no");}
 // Bound both network consumption and scan time, including unusually large records.
 private static final class CatalogInput4263 extends FilterInputStream {
  private long remaining=256L*1024*1024;private final long deadline;private final BooleanSupplier active;
  CatalogInput4263(InputStream in,long deadline,BooleanSupplier active){super(in);this.deadline=deadline;this.active=active;}
  private void check() throws IOException {if(remaining<=0)throw new CatalogLimit4264("256 MiB read limit");if(System.nanoTime()>=deadline)throw new CatalogLimit4264("time limit");if(!active.getAsBoolean())throw new CatalogLimit4264("canceled");}
  @Override public int read() throws IOException {check();int n=in.read();if(n>=0)remaining--;return n;}
  @Override public int read(byte[] b,int off,int len) throws IOException {if(len==0)return 0;check();int n=in.read(b,off,(int)Math.min(len,remaining));if(n>0)remaining-=n;return n;}
 }
 private static final class CatalogLimit4264 extends IOException {CatalogLimit4264(String reason){super(reason);}}
 private MovieAddressRecovery4261(){}
}
