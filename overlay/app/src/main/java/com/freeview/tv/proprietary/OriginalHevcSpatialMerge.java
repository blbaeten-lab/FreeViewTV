package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.*;
/** Restricted HEVC merge-list construction. Caller establishes neighbour availability,
 * partition/merge-region exclusion and shared short-term reference lists. The prefix
 * method remains spatial-only; full-list methods optionally accept a derived temporal
 * prediction before combined and zero-padding candidates. */
public final class OriginalHevcSpatialMerge {
 private OriginalHevcSpatialMerge(){}
 private static boolean same(OriginalHevcInterSyntax.Motion a,OriginalHevcInterSyntax.Motion b){return a==b||a!=null&&b!=null&&a.index==b.index&&a.x==b.x&&a.y==b.y;}
 private static boolean same(OriginalHevcInterSyntax.Prediction a,OriginalHevcInterSyntax.Prediction b){return a==b||a!=null&&b!=null&&same(a.l0,b.l0)&&same(a.l1,b.l1);}
 private static void validate(OriginalHevcInterSyntax.Prediction p,int n0,int n1){if(p!=null&&((p.l0!=null&&p.l0.index>=n0)||(p.l1!=null&&p.l1.index>=n1)))throw new IllegalArgumentException("neighbour reference outside active list");}
 public static List<OriginalHevcInterSyntax.Prediction> prefix(int max,int n0,int n1,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2){
  if(max<1||max>5||n0<1||n0>16||n1<0||n1>16)throw new IllegalArgumentException("merge configuration");
  for(var p:new OriginalHevcInterSyntax.Prediction[]{a1,b1,b0,a0,b2})validate(p,n0,n1);
  var out=new ArrayList<OriginalHevcInterSyntax.Prediction>(5);
  if(a1!=null)out.add(a1);
  if(out.size()<max&&b1!=null&&!same(b1,a1))out.add(b1);
  if(out.size()<max&&b0!=null&&!same(b0,b1))out.add(b0);
  if(out.size()<max&&a0!=null&&!same(a0,a1))out.add(a0);
  if(out.size()<max&&out.size()<4&&b2!=null&&!same(b2,a1)&&!same(b2,b1))out.add(b2);
  return List.copyOf(out);
 }
 /** Complete P-slice candidate list when temporal prediction is disabled. The caller
  * must establish spatial availability and shared reference-list identity as for prefix(). */
 public static List<OriginalHevcInterSyntax.Prediction> pWithoutTemporal(int max,int n0,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2){
  return pWithTemporal(max,n0,null,a1,b1,b0,a0,b2);
 }
 /** P-slice list, temporal prediction (if available) targets reference index zero. */
 public static List<OriginalHevcInterSyntax.Prediction> pWithTemporal(int max,int n0,OriginalHevcInterSyntax.Prediction temporal,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2){
  var out=new ArrayList<>(prefix(max,n0,0,a1,b1,b0,a0,b2));
  appendTemporal(out,max,n0,0,temporal);
  int index=0;while(out.size()<max){out.add(OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(index<n0?index:0,0,0),null));index++;}
  return List.copyOf(out);
 }
 /** B-slice merge list with temporal prediction disabled. Reference POCs must identify
  * distinct short-term pictures in the same sequence; long-term references are unsupported. */
 public static List<OriginalHevcInterSyntax.Prediction> bWithoutTemporal(int max,int[] l0,int[] l1,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2){
  return bWithTemporal(max,l0,l1,null,a1,b1,b0,a0,b2);
 }
 /** B-slice list, with optional caller-derived short-term temporal prediction. */
 public static List<OriginalHevcInterSyntax.Prediction> bWithTemporal(int max,int[] l0,int[] l1,OriginalHevcInterSyntax.Prediction temporal,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2){
  if(l0==null||l1==null||l1.length==0)throw new IllegalArgumentException("B reference lists");
  var out=new ArrayList<>(prefix(max,l0.length,l1.length,a1,b1,b0,a0,b2));
  appendTemporal(out,max,l0.length,l1.length,temporal);
  int initial=out.size();
  int[][] pairs={{0,1},{1,0},{0,2},{2,0},{1,2},{2,1},{0,3},{3,0},{1,3},{3,1},{2,3},{3,2}};
  for(int[] pair:pairs){if(out.size()==max)break;if(pair[0]>=initial||pair[1]>=initial)continue;
   var a=out.get(pair[0]).l0;var b=out.get(pair[1]).l1;
   if(a==null||b==null||l0[a.index]==l1[b.index]&&a.x==b.x&&a.y==b.y)continue;
   out.add(OriginalHevcInterSyntax.candidate(a,b));
  }
  int count=Math.min(l0.length,l1.length),index=0;
  while(out.size()<max){int r=index<count?index:0;out.add(OriginalHevcInterSyntax.candidate(OriginalHevcInterSyntax.candidate(r,0,0),OriginalHevcInterSyntax.candidate(r,0,0)));index++;}
  return List.copyOf(out);
 }
 private static void appendTemporal(List<OriginalHevcInterSyntax.Prediction> out,int max,int n0,int n1,OriginalHevcInterSyntax.Prediction temporal){
  if(temporal==null)return;
  validate(temporal,n0,n1);
  if(temporal.l0!=null&&temporal.l0.index!=0||temporal.l1!=null&&temporal.l1.index!=0)throw new IllegalArgumentException("temporal merge reference must be zero");
  if(out.size()<max)out.add(temporal);
 }
 public static OriginalHevcInterSyntax.Prediction decodePWithTemporal(int max,int n0,OriginalHevcInterSyntax.MergeBins bins,OriginalHevcInterSyntax.Prediction temporal,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2)throws IOException{
  return pWithTemporal(max,n0,temporal,a1,b1,b0,a0,b2).get(OriginalHevcInterSyntax.mergeIndex(max,bins));
 }
 public static OriginalHevcInterSyntax.Prediction decodeBWithTemporal(int max,int[] l0,int[] l1,OriginalHevcInterSyntax.MergeBins bins,OriginalHevcInterSyntax.Prediction temporal,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2)throws IOException{
  return bWithTemporal(max,l0,l1,temporal,a1,b1,b0,a0,b2).get(OriginalHevcInterSyntax.mergeIndex(max,bins));
 }
 public static OriginalHevcInterSyntax.Prediction decodeBWithoutTemporal(int max,int[] l0,int[] l1,OriginalHevcInterSyntax.MergeBins bins,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2)throws IOException{
  return bWithoutTemporal(max,l0,l1,a1,b1,b0,a0,b2).get(OriginalHevcInterSyntax.mergeIndex(max,bins));
 }
 public static OriginalHevcInterSyntax.Prediction decodePWithoutTemporal(int max,int n0,OriginalHevcInterSyntax.MergeBins bins,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2)throws IOException{
  var candidates=pWithoutTemporal(max,n0,a1,b1,b0,a0,b2);return candidates.get(OriginalHevcInterSyntax.mergeIndex(max,bins));
 }
 public static OriginalHevcInterSyntax.Prediction decode(int max,int n0,int n1,OriginalHevcInterSyntax.MergeBins bins,OriginalHevcInterSyntax.Prediction a1,OriginalHevcInterSyntax.Prediction b1,OriginalHevcInterSyntax.Prediction b0,OriginalHevcInterSyntax.Prediction a0,OriginalHevcInterSyntax.Prediction b2)throws IOException{
  var candidates=prefix(max,n0,n1,a1,b1,b0,a0,b2);int index=OriginalHevcInterSyntax.mergeIndex(max,bins);
  if(index>=candidates.size())throw new IOException("merge candidate outside supported spatial prefix");return candidates.get(index);
 }
}
