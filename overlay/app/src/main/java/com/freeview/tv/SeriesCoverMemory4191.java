package com.freeview.tv;
import java.util.LinkedHashMap;
/** Remember a resolved same-series cover across finite browse/search pages.
 * In-memory only, bounded; caller clears on playlist change. Current page wins. */
final class SeriesCoverMemory4191 {
 private final LinkedHashMap<String,String> covers=new LinkedHashMap<>(32,0.75f,true);
 private final int limit;
 SeriesCoverMemory4191(int limit){if(limit<1)throw new IllegalArgumentException("cover limit");this.limit=limit;}
 synchronized void remember(String key,String url){
  if(key==null||key.isEmpty()||!PosterUrl4092.allowed(url))return;
  covers.put(key,url);
  while(covers.size()>limit)covers.remove(covers.keySet().iterator().next());
 }
 synchronized String fallback(String key){String url=key==null?null:covers.get(key);return url==null?"":url;}
 synchronized void clear(){covers.clear();}
}
