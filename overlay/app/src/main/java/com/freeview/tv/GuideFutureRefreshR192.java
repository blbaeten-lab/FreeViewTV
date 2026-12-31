package com.freeview.tv;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;
/** Preserve a still-usable same-source schedule; do not block a fresh matched future-only feed with expired cache rows. */
final class GuideFutureRefreshR192 {
 static <T> long latestEnd(Map<String,? extends List<T>> rows,ToLongFunction<T> start,ToLongFunction<T> end){
  long latest=Long.MIN_VALUE;
  for(List<T> channel:rows.values())for(T entry:channel){long a=start.applyAsLong(entry),b=end.applyAsLong(entry);if(b>a&&b!=Long.MAX_VALUE)latest=Math.max(latest,b);}
  return latest;
 }
 static boolean hasUsable(long latestEnd,long now){return latestEnd>now;}
 static boolean saveAcceptedFuture(int total,int matched,int matchedCurrent){return total>0&&matched>0&&matchedCurrent==0;}
 private GuideFutureRefreshR192(){}
}
