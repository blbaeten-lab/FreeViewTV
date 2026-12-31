package com.freeview.tv;
import java.util.*;
public final class MovieCredits4367Test {
 static final MovieCredits4367.Reader R=new MovieCredits4367.Reader(){
  public Object field(Object o,String k){return o instanceof Map?((Map<?,?>)o).get(k):null;}
  public int count(Object o){return o instanceof List?((List<?>)o).size():-1;}
  public Object item(Object o,int i){return ((List<?>)o).get(i);}
 };
 static Map<String,Object> data(Object... values){Map<String,Object> out=new HashMap<>();for(int i=0;i<values.length;i+=2)out.put((String)values[i],values[i+1]);return out;}
 static MovieCredits4367 credits(Object info,Object root,Object movie){return MovieCredits4367.parse(R,info,root,movie,"42");}
 public static void main(String[] args){
  MovieCredits4367 a=credits(data("cast","Alex Sample, Blair Example; alex sample","director","Casey Example"),data(),data("stream_id",42));
  assert a.display().equals("Cast: Alex Sample, Blair Example\nDirector: Casey Example"):a.display();
  MovieCredits4367 b=credits(data("actors",Arrays.asList(data("name","Élodie Sample"),"Mina Test",data("url","https://invalid.example/"))),data("directors",Arrays.asList("Ira Example","Jules Sample")),data("vod_id","42"));
  assert b.display().equals("Cast: Élodie Sample, Mina Test\nDirector: Ira Example, Jules Sample"):b.display();
  assert credits(data("cast","N/A"),data("actors","Root Example"),data("cast","Movie Example")).display().equals("Cast: Movie Example");
  assert credits(data("cast","Valid Example"),data("vod_id","43"),null).display().isEmpty();
  assert credits(data("actor","Valid Example"),null,data("stream_id",43)).display().isEmpty();
  assert credits(data("cast","null","director","unknown"),null,null).display().isEmpty();
  assert credits(data("cast","<script>alert</script>,http://example.invalid,unknown cast,123,username=secret,Valid Example"),null,null).display().equals("Cast: Valid Example");
  assert credits(data("director","Director Example"),null,null).display().equals("Director: Director Example");
  assert credits(data("cast","Actor Example"),null,null).display().equals("Cast: Actor Example");
  assert credits(data("cast", "X".repeat(5000),"director", "A".repeat(97)),null,null).display().isEmpty();
  List<String> large=new ArrayList<>();for(int i=0;i<40;i++)large.add("Actor "+i);
  assert credits(data("cast",large),null,null).cast.split(", ").length==12;
  assert credits(data("cast",Arrays.asList(Arrays.asList(Arrays.asList("Deep actor")))),null,null).display().isEmpty();
  assert credits(data("cast","Control\u202EName"),null,null).display().isEmpty();
  MovieCredits4367 partial=credits(data("director","New Director"),null,null);
  assert MovieCredits4367.merge(a,partial).display().equals("Cast: Alex Sample, Blair Example\nDirector: New Director");
  assert MovieCredits4367.merge(a,MovieCredits4367.EMPTY).display().equals(a.display());
  assert MovieCredits4367.merge(MovieCredits4367.EMPTY,b).display().equals(b.display());
  assert MovieCredits4367.parse(R,data("cast","Actor"),null,null,null).display().isEmpty();
  System.out.println("17 movie credit parsing, identity, limits, missing-data, cache merge and display cases passed");
 }
}
