package com.freeview.tv.proprietary;
import java.io.IOException;
/** Sample adaptive offset syntax for a first CTU (no merge neighbors), and isolated block filtering.
 * Main/Main10, no range extension offset scaling. Filtering across CTU boundaries is not implemented. */
public final class OriginalHevcSao {
 private OriginalHevcSao(){}
 public enum Type { OFF, BAND, EDGE }
 public static final class Params {
  public final Type type; public final int position; private final int[] offsets;
  private Params(Type t,int p,int[] o){type=t;position=p;offsets=o.clone();}
  public int[] offsets(){return offsets.clone();}
 }
 public interface Bins { int type() throws IOException; int bypass() throws IOException; }
 private static int bit(int n)throws IOException{if(n!=0&&n!=1)throw new IOException("invalid SAO bin");return n;}
 private static int bits(Bins b,int n)throws IOException{int v=0;while(n-->0)v=2*v+bit(b.bypass());return v;}
 private static Type type(Bins b)throws IOException{return bit(b.type())==0?Type.OFF:bit(b.bypass())==0?Type.BAND:Type.EDGE;}
 private static Params component(Bins b,Type t,int depth,int inheritedEdge)throws IOException{
  int[] o=new int[4];if(t==Type.OFF)return new Params(t,0,o);
  int max=(1<<(depth-5))-1;for(int i=0;i<4;i++)while(o[i]<max&&bit(b.bypass())==1)o[i]++;
  if(t==Type.BAND){for(int i=0;i<4;i++)if(o[i]!=0&&bit(b.bypass())==1)o[i]=-o[i];return new Params(t,bits(b,5),o);}
  o[2]=-o[2];o[3]=-o[3];return new Params(t,inheritedEdge>=0?inheritedEdge:bits(b,2),o);
 }
 public static Params[] first(Bins b,int depth,boolean luma,boolean chroma)throws IOException{
  if(b==null||(depth!=8&&depth!=10))throw new IllegalArgumentException("SAO format");
  Params y=component(b,luma?type(b):Type.OFF,depth,-1);
  Type c=chroma?type(b):Type.OFF;Params u=component(b,c,depth,-1),v=component(b,c,depth,c==Type.EDGE?u.position:-1);
  return new Params[]{y,u,v};
 }
 /** Merge flags are read left first, then above only if left was not selected. */
 public interface MergeBins extends Bins { int merge() throws IOException; }
 public static Params[] ctu(MergeBins b,int depth,boolean luma,boolean chroma,Params[] left,Params[] above)throws IOException{
  if(b==null||(depth!=8&&depth!=10))throw new IllegalArgumentException("SAO format");
  for(Params[] n:new Params[][]{left,above})if(n!=null&&(n.length!=3||n[0]==null||n[1]==null||n[2]==null))throw new IllegalArgumentException("SAO neighbor");
  if(luma||chroma){if(left!=null&&bit(b.merge())==1)return left.clone();if(above!=null&&bit(b.merge())==1)return above.clone();}
  return first(b,depth,luma,chroma);
 }
 /** Single-slice, single-tile plane filtering; all edge comparisons use original samples. */
 public static int[] filterGrid(int[] src,int w,int h,int depth,int block,Params[] grid){return filterGridInternal(src,w,h,depth,block,grid,false).samples;}
 record FilterResult(int[] samples,int changed){}
 static FilterResult filterOwnedGrid(int[] src,int w,int h,int depth,int block,Params[] grid){return filterGridInternal(src,w,h,depth,block,grid,true);}
 private static FilterResult filterGridInternal(int[] src,int w,int h,int depth,int block,Params[] grid,boolean owned){
  if(src==null||w<=0||h<=0||(long)w*h!=src.length||(depth!=8&&depth!=10)||block<4||block>64||(block&(block-1))!=0)throw new IllegalArgumentException("SAO grid");
  int cols=(w-1)/block+1,rows=(h-1)/block+1,max=(1<<depth)-1;
  if(grid==null||(long)cols*rows!=grid.length)throw new IllegalArgumentException("SAO grid size");
  boolean active=false;for(Params p:grid){if(p==null)throw new IllegalArgumentException("missing SAO CTU");if(p.type!=Type.OFF){for(int o:p.offsets)if(o!=0){active=true;break;}}}
  for(int v:src)if(v<0||v>max)throw new IllegalArgumentException("sample range");
  // Internal picture owner may retain an untouched plane; public calls
  // always return a defensive copy even if all offsets are zero.
  if(!active)return new FilterResult(owned?src:src.clone(),0);
  if(OriginalHevcNativeMath.saoActive()&&src.length<=2100000){
   int[] flat=new int[grid.length*6];for(int i=0;i<grid.length;i++){Params p=grid[i];int j=i*6;flat[j]=p.type.ordinal();flat[j+1]=p.position;System.arraycopy(p.offsets,0,flat,j+2,4);}
   return OriginalHevcNativeMath.saoGrid(src,w,h,depth,block,flat);
  }
  int[] out=src.clone();int changed=0;
  for(int cy=0;cy<rows;cy++)for(int cx=0;cx<cols;cx++){
   int x=cx*block,y=cy*block;changed+=filterRect(src,out,w,h,depth,x,y,Math.min(w,x+block),Math.min(h,y+block),grid[cy*cols+cx]);
  }
  return new FilterResult(out,changed);
 }
 private static int filterRect(int[] src,int[] out,int w,int h,int depth,int x0,int y0,int x1,int y1,Params p){
  if(p.type==Type.OFF)return 0;int max=(1<<depth)-1,changed=0;
  if(p.type==Type.BAND){
   int shift=depth-5,position=p.position;
   for(int y=y0;y<y1;y++){int end=y*w+x1;for(int i=y*w+x0;i<end;i++){int v=src[i],band=((v>>shift)-position)&31;if(band<4){int value=Math.max(0,Math.min(max,v+p.offsets[band]));out[i]=value;if(value!=v)changed++;}}}
   return changed;
  }
  int dx=p.position==1?0:1,dy=p.position==0?0:p.position==3?-1:1;
  int ax=Math.abs(dx),ay=Math.abs(dy),delta=dy*w+dx;
  x0=Math.max(x0,ax);x1=Math.min(x1,w-ax);y0=Math.max(y0,ay);y1=Math.min(y1,h-ay);
  for(int y=y0;y<y1;y++){int end=y*w+x1;for(int i=y*w+x0;i<end;i++){int v=src[i];int c=Integer.compare(v,src[i-delta])+Integer.compare(v,src[i+delta]);if(c!=0){int value=Math.max(0,Math.min(max,v+p.offsets[c<0?c+2:c+1]));out[i]=value;if(value!=v)changed++;}}}
  return changed;
 }
 /** I-slice SAO type context initialization; same arithmetic core continues after SAO. */
 public static Params[] firstIdr(OriginalAvcCabacCore core,int qp,int depth,boolean luma,boolean chroma)throws IOException{
  OriginalHevcContextBank bank=new OriginalHevcContextBank(core,new int[]{200},qp);
  return first(new Bins(){public int type()throws IOException{return bank.decision(0);} public int bypass()throws IOException{return bank.bypass();}},depth,luma,chroma);
 }
 /** Applies SAO to a standalone plane. Edge samples without both neighbors stay unchanged. */
 public static int[] filter(int[] src,int w,int h,int depth,Params p){
  if(src==null||p==null||w<=0||h<=0||(long)w*h!=src.length||(depth!=8&&depth!=10))throw new IllegalArgumentException("SAO plane");
  int max=(1<<depth)-1;for(int v:src)if(v<0||v>max)throw new IllegalArgumentException("sample range");
  int[] out=src.clone();filterRect(src,out,w,h,depth,0,0,w,h,p);return out;
 }
}
