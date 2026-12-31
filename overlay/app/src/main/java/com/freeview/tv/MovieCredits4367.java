package com.freeview.tv;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;

/** Small, bounded display-only projection of already-authorized movie metadata. */
final class MovieCredits4367 {
 static final MovieCredits4367 EMPTY=new MovieCredits4367("","");
 final String cast,director;
 private MovieCredits4367(String cast,String director){this.cast=cast;this.director=director;}
 interface Reader {Object field(Object object,String name);int count(Object array);Object item(Object array,int index);}
 static MovieCredits4367 parse(Reader reader,Object info,Object root,Object movieData,String requestedId){
  if(reader==null||requestedId==null||!requestedId.matches("[0-9]{1,18}"))return EMPTY;
  Object[] objects={info,movieData,root};
  for(Object o:objects)if(o!=null&&(!sameId(reader.field(o,"vod_id"),requestedId)||!sameId(reader.field(o,"stream_id"),requestedId)))return EMPTY;
  String cast=first(reader,objects,new String[]{"cast","actors","actor"});
  String director=first(reader,objects,new String[]{"director","directors"});
  return cast.isEmpty()&&director.isEmpty()?EMPTY:new MovieCredits4367(cast,director);
 }
 private static boolean sameId(Object value,String wanted){
  if(value==null)return true;
  if(!(value instanceof String)&&!(value instanceof Number))return false;
  String id=value.toString().trim();return id.isEmpty()||wanted.equals(id);
 }
 private static String first(Reader r,Object[] objects,String[] fields){
  for(Object o:objects)if(o!=null)for(String field:fields){
   Names names=new Names();collect(r,r.field(o,field),0,names);
   if(!names.list.isEmpty())return String.join(", ",names.list);
  }
  return "";
 }
 private static final class Names {
  final ArrayList<String> list=new ArrayList<>();
  final LinkedHashSet<String> seen=new LinkedHashSet<>();
  int chars;
  void add(String name){
   String safe=clean(name);
   if(safe.isEmpty()||list.size()>=12||chars+(list.isEmpty()?0:2)+safe.length()>600)return;
   if(seen.add(safe.toLowerCase(Locale.ROOT))){if(!list.isEmpty())chars+=2;chars+=safe.length();list.add(safe);}
  }
 }
 private static void collect(Reader r,Object v,int depth,Names names){
  if(v==null||depth>2||names.list.size()>=12)return;
  if(v instanceof String){
   String raw=(String)v;if(raw.length()>4096)return;
   for(String token:raw.split("[,;|\\r\\n]",32))names.add(token);
  }else{
   int n=r.count(v);
   if(n>=0){for(int i=0;i<Math.min(n,24)&&names.list.size()<12;i++)collect(r,r.item(v,i),depth+1,names);}
   else {Object name=r.field(v,"name");if(name instanceof String)names.add((String)name);}
  }
 }
 private static String clean(String raw){
  if(raw==null||raw.length()>192)return "";
  StringBuilder s=new StringBuilder();
  boolean gap=false,letter=false;
  for(int i=0;i<raw.length();){
   int ch=raw.codePointAt(i);i+=Character.charCount(ch);
   if(Character.isWhitespace(ch)||Character.isSpaceChar(ch)){gap=s.length()>0;continue;}
   if(Character.isISOControl(ch)||Character.getType(ch)==Character.FORMAT)return "";
   if(gap){s.append(' ');gap=false;}s.appendCodePoint(ch);letter|=Character.isLetter(ch);
  }
  String v=s.toString();if(v.length()>96||!letter||Description3481.choose(v).isEmpty())return "";
  String lower=v.toLowerCase(Locale.ROOT);
  if(lower.contains("://")||lower.contains("www.")||lower.contains("password=")||lower.contains("username=")||lower.contains("<")||lower.contains(">")||lower.contains("@")||lower.contains("/")||lower.contains("\\")||lower.contains("=")||lower.equals("n.a.")||lower.equals("unavailable")||lower.equals("not provided")||lower.equals("unknown cast")||lower.equals("unknown director")||lower.startsWith("no cast")||lower.startsWith("no director"))return "";
  return v;
 }
 static MovieCredits4367 merge(MovieCredits4367 previous,MovieCredits4367 incoming){
  if(previous==null)previous=EMPTY;if(incoming==null)incoming=EMPTY;
  String cast=incoming.cast.isEmpty()?previous.cast:incoming.cast;
  String director=incoming.director.isEmpty()?previous.director:incoming.director;
  return cast.isEmpty()&&director.isEmpty()?EMPTY:new MovieCredits4367(cast,director);
 }
 String display(){return cast.isEmpty()?(director.isEmpty()?"":"Director: "+director):"Cast: "+cast+(director.isEmpty()?"":"\nDirector: "+director);}
}
