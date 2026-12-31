package com.freeview.tv;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
/** Loopback only. Exact resolver including HTTP probe, no external provider or real credentials. */
public final class MovieOriginalRetryR192Test {
 public static void main(String[] args)throws Exception{
  AtomicInteger original=new AtomicInteger(),other=new AtomicInteger(),metadata=new AtomicInteger();int[] response={200},alternative={404};
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{
   String path=exchange.getRequestURI().getPath();int status;
   if(path.endsWith("player_api.php")){metadata.incrementAndGet();status=403;}
   else if(path.endsWith("123.mkv")){original.incrementAndGet();status=response[0];}
   else{other.incrementAndGet();status=alternative[0];}
   exchange.getResponseHeaders().set("Content-Type","video/mp4");exchange.sendResponseHeaders(status,-1);exchange.close();
  });server.start();
  try{
   String base="http://127.0.0.1:"+server.getAddress().getPort(),url=base+"/movie/fixture/fixture/123.mkv";
   String api=base+"/player_api.php?username=fixture&password=fixture&action=get_vod_info&vod_id=123";
   for(int old:new int[]{404,0})for(int fresh:new int[]{200,206}){
    response[0]=fresh;original.set(0);other.set(0);metadata.set(0);
    MovieAddressRecovery4261.Result r=MovieAddressRecovery4261.resolve(url,api,"Synthetic Movie",old,()->true);
    System.out.println("old="+old+" fresh="+fresh+" original probes="+original.get()+" other="+other.get()+" metadata="+metadata.get()+" same="+url.equals(r.address));
    assert url.equals(r.address)&&!r.confirm:"Fresh usable same-address probe discarded";
    assert original.get()==1&&other.get()==0&&metadata.get()==0:"Unnecessary alternate/metadata request";
   }
   for(int denied:new int[]{401,403,429,410}){
    response[0]=denied;original.set(0);other.set(0);metadata.set(0);
    MovieAddressRecovery4261.Result r=MovieAddressRecovery4261.resolve(url,null,"Synthetic Movie",denied,()->true);
    assert r.address==null&&original.get()==1&&other.get()==0&&metadata.get()==0;
   }
   response[0]=404;alternative[0]=200;original.set(0);other.set(0);metadata.set(0);
   MovieAddressRecovery4261.Result r=MovieAddressRecovery4261.resolve(url,null,"Synthetic Movie",404,()->true);
   assert r.address!=null&&r.address.equals(base+"/movie/fixture/fixture/123.mp4")&&!r.confirm:"Prior exact same-ID alternate recovery lost";
   assert original.get()==1&&other.get()==1&&metadata.get()==0;
   original.set(0);other.set(0);metadata.set(0);
   r=MovieAddressRecovery4261.resolve(url,null,"Synthetic Movie",404,()->false);
   assert r.address==null&&original.get()==0&&other.get()==0&&metadata.get()==0;
   System.out.println("10 same-address, genuine 404 alternate, denial and cancellation loopback cases passed");
  }finally{server.stop(0);}
 }
}
