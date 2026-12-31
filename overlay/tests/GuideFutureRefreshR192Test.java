package com.freeview.tv;
import java.util.*;
public class GuideFutureRefreshR192Test {
 public static void main(String[] args){
  Map<String,List<long[]>> rows=new HashMap<>();
  assert GuideFutureRefreshR192.latestEnd(rows,a->a[0],a->a[1])==Long.MIN_VALUE;
  rows.put("a",Arrays.asList(new long[]{1,99},new long[]{30,40},new long[]{80,Long.MAX_VALUE},new long[]{100,50}));
  rows.put("b",Arrays.asList(new long[]{10,101},new long[]{100,100}));
  long end=GuideFutureRefreshR192.latestEnd(rows,a->a[0],a->a[1]);assert end==101;
  assert GuideFutureRefreshR192.hasUsable(end,100);assert !GuideFutureRefreshR192.hasUsable(end,101);
  rows.put("c",Arrays.asList(new long[]{200,250}));assert GuideFutureRefreshR192.latestEnd(rows,a->a[0],a->a[1])==250;
  for(int total=0;total<2;total++)for(int matched=0;matched<2;matched++)for(int current=0;current<2;current++)
   assert GuideFutureRefreshR192.saveAcceptedFuture(total,matched,current)==(total>0&&matched>0&&current==0);
  System.out.println("13 expiry, future cache and invalid-listing policy checks passed");
 }
}
