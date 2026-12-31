package com.freeview.tv.proprietary;
import java.io.IOException;
/** Restricted short-term QG: depth 0 per CTU; bounded smaller groups.
 * One independent slice, no tiles or wavefront. Smaller-group neighbors inside
 * the CTU supply actual previously decoded QP; other neighbors use prior QG. */
final class OriginalHevcQuantGroup {
 private final boolean enabled;private final int depth,context,qgDepth,ctu,min,w,h,cols,sliceQp;private final int[] map;
 private int qp,previous,coded,changed,activeX=-1,activeY=-1;private boolean done;private boolean anyCoded;
 OriginalHevcQuantGroup(boolean enabled,int sliceQp,int depth,int context){this(enabled,sliceQp,depth,context,0,0,0,0,0);}
 OriginalHevcQuantGroup(boolean enabled,int sliceQp,int depth,int context,int qgDepth,int ctu,int min,int w,int h){
  this.enabled=enabled;this.qp=this.previous=this.sliceQp=sliceQp;this.depth=depth;this.context=context;this.qgDepth=qgDepth;this.ctu=ctu;this.min=min;this.w=w;this.h=h;this.cols=min>0?w/min:0;
  if(enabled&&qgDepth!=0&&!supported(qgDepth,ctu,min))throw new IllegalArgumentException("unsupported QG depth");
  map=enabled&&qgDepth>0?new int[cols*(h/min)]:null;if(map!=null)java.util.Arrays.fill(map,Integer.MIN_VALUE);
 }
 static boolean supported(int qgDepth,int ctu,int min){return qgDepth==0||qgDepth>0&&qgDepth<=3&&(ctu==16||ctu==32||ctu==64)&&(min==8)&&(ctu>>qgDepth)>=min;}
 boolean enabled(){return enabled;}int qp(){return qp;}int coded(){return coded;}int changed(){return changed;}
 void resetWavefrontRow(){qp=previous=sliceQp;done=false;anyCoded=false;activeX=activeY=-1;}
 void begin(){if(qgDepth==0)done=false;}
 void beginCu(int x,int y,int n)throws IOException{
  if(map==null)return;
  if(x<0||y<0||n<min||x+n>w||y+n>h||(x|min|y|n)%min!=0)throw new IOException("invalid QG CU geometry");
  int group=ctu>>qgDepth,gx=x&-group,gy=y&-group;
  if(gx==activeX&&gy==activeY&&n<group)return;
  activeX=gx;activeY=gy;
  int pred=anyCoded?previous:sliceQp,idx=gy/min*cols+gx/min;
  int a=gx%ctu==0?pred:map[idx-1],b=gy%ctu==0?pred:map[idx-cols];
  if(a==Integer.MIN_VALUE||b==Integer.MIN_VALUE)throw new IOException("unavailable interior QG neighbor");
  qp=(a+b+1)>>1;done=false;
 }
 void endCu(int x,int y,int n){
  if(map==null)return;
  for(int row=y/min;row<(y+n)/min;row++)java.util.Arrays.fill(map,row*cols+x/min,row*cols+(x+n)/min,qp);
  previous=qp;
 }
 void resolve(OriginalHevcContextBank bank,boolean residual)throws IOException{
  if(enabled&&residual&&!done){int old=qp;qp=OriginalHevcIdrResidual.deltaQp(bank,qp,depth,context);coded++;if(qp!=old)changed++;done=true;anyCoded=true;}
 }
}
