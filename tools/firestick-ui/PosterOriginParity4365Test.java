package com.freeview.tv;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;

public class PosterOriginParity4365Test {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        var artwork=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var video=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        AtomicInteger correct=new AtomicInteger(),wrong=new AtomicInteger();
        artwork.createContext("/art/cover.jpg",e->{correct.incrementAndGet();byte[] data={1,2,3};e.sendResponseHeaders(200,data.length);try(var out=e.getResponseBody()){out.write(data);}finally{e.close();}});
        video.createContext("/art/cover.jpg",e->{wrong.incrementAndGet();e.sendResponseHeaders(404,-1);e.close();});
        artwork.start();video.start();
        try{
            String provider="http://127.0.0.1:"+artwork.getAddress().getPort()+"/get.php?username=synthetic&password=synthetic";
            String stream="http://127.0.0.1:"+video.getAddress().getPort()+"/movie/item.mkv";
            String relative="/art/cover.jpg?sig=x%2By";
            String old=PosterUrl4092.stored(null,stream,relative),updated=PosterUrl4092.stored(provider,stream,relative);
            var a=PosterTransport4094.open(old,1000,()->true);
            try{check(a.getResponseCode()==404,"reproduce wrong video-origin art request");}finally{a.disconnect();}
            var b=PosterTransport4094.open(updated,1000,()->true);
            try{check(b.getResponseCode()==200&&b.getInputStream().readAllBytes().length==3,"playlist origin fetch");}finally{b.disconnect();}
            check(correct.get()==1&&wrong.get()==1&&updated.endsWith(relative),"preserve signed raw query and correct origin");
            check(PosterUrl4092.stored(provider,stream,"https://cdn.example/cover.jpg?sig=x%2By").equals("https://cdn.example/cover.jpg?sig=x%2By"),"absolute artwork unchanged");
            check(PosterUrl4092.stored(null,stream,relative).equals(old),"legacy fallback when no source address exists");
            check(PosterUrl4092.stored(provider,stream,"file:///tmp/private").isEmpty(),"reject unsafe artwork");
        }finally{artwork.stop(0);video.stop(0);}
        String main=Files.readString(Path.of("app/src/main/java/com/freeview/tv/MainActivity.java"));
        check(main.contains("String poster=\"Free Series\".equals(section)?seriesCover3338(c):posterAddress4188(c);"),"horizon movie resolver matches grid");
        check(main.contains("final String artUrl298=collection?seriesCover3338(c):posterAddress4188(c);"),"detail artwork uses same resolver");
        check(main.contains("String url3596=seriesNearby3596?seriesCover3338(c):liveGallery293()?c.logo:posterAddress4188(c);"),"prefetch uses same resolver");
        check(main.contains("final String episodeCoverOrigin4365=coverOrigins3340().get(source);"),"worker captures playlist origin");
        check(main.contains("e.logo=PosterUrl4092.stored(episodeCoverOrigin4365,e.url,"),"legacy series episode resolution uses playlist origin");
        System.out.println("PASS: real loopback 404 on video-origin artwork, 200 on playlist-origin artwork, signed queries preserved, grid/detail/horizon/prefetch/episodes consistent.");
    }
}
