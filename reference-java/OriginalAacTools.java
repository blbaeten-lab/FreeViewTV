package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
/** AAC-LC pulse and TNS syntax following scalefactor_data; no spectral filtering yet. */
public final class OriginalAacTools {
 private OriginalAacTools() {}
 public record Pulse(int position,int amplitude) {}
 public record Filter(int window,int length,boolean reverse,int resolution,int[] coefficients) {
  public Filter { coefficients=coefficients.clone(); }
  @Override public int[] coefficients(){return coefficients.clone();}
 }
 public record Data(List<Pulse> pulses,List<Filter> filters) {
  public Data {pulses=List.copyOf(pulses);filters=List.copyOf(filters);}
 }
 public static Data read(OriginalAacSections.Bits b,OriginalAacSections.Geometry g,int[] swb)throws IOException {
  if(b==null||g==null||swb==null||swb.length<2||swb[0]!=0||swb[swb.length-1]!=(g.shortWindows()?128:1024)||g.maxSfb>=swb.length)throw new IllegalArgumentException("AAC band table");
  for(int i=1;i<swb.length;i++)if(swb[i]<=swb[i-1])throw new IllegalArgumentException("AAC band ordering");
  List<Pulse> pulses=new ArrayList<>();List<Filter> filters=new ArrayList<>();
  boolean sh=g.shortWindows();
  if(b.read(1)!=0){if(sh)throw new IOException("AAC pulse forbidden in short windows");int count=b.read(2)+1,start=b.read(6);if(start>=swb.length-1)throw new IOException("AAC pulse band");int pos=swb[start];for(int i=0;i<count;i++){pos+=b.read(5);int amp=b.read(4);if(pos>=1024)throw new IOException("AAC pulse position");pulses.add(new Pulse(pos,amp));}}
  if(b.read(1)!=0){for(int w=0;w<(sh?8:1);w++){int n=b.read(sh?1:2);if(n==0)continue;int resolution=b.read(1)+3;for(int f=0;f<n;f++){int len=b.read(sh?4:6),order=b.read(sh?3:5);if(order>(sh?7:12))throw new IOException("AAC-LC TNS order");boolean reverse=false;int[] coef=new int[order];if(order>0){reverse=b.read(1)!=0;int width=resolution-b.read(1);for(int i=0;i<order;i++){int v=b.read(width);coef[i]=(v&(1<<(width-1)))==0?v:v-(1<<width);}}filters.add(new Filter(w,len,reverse,resolution,coef));}}}
  if(b.read(1)!=0)throw new IOException("AAC-LC gain control unsupported");return new Data(pulses,filters);
 }
}
