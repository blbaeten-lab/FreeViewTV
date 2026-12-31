package com.freeview.tv.proprietary;
import java.util.*;
/** Experimental reconstruction of complete pictures from parsed inter blocks, not compressed slice syntax. */
public final class OriginalHevcInterSequence {
 private final OriginalHevcInterPicture refs;
 private final OriginalHevcDisplayQueue display; private final Map<Integer,OriginalHevcMotionGrid.Snapshot> motion=new HashMap<>(); private final Set<Integer> intraPocs=new HashSet<>(); private int strongFiltered,strongChanged;
 public OriginalHevcInterSequence(int w,int h,int depth,int capacity,int reorder,long displayBytes){refs=new OriginalHevcInterPicture(w,h,depth,capacity);display=new OriginalHevcDisplayQueue(w,h,depth,reorder,displayBytes);}
 public static final class Block {
  final int plane,x,y,w,h,a,ax,ay,b,bx,by,intraMode,intraQp; final int[] residual,weights; final boolean strong,transformSkip;final OriginalHevcScalingList scalingList;
  /** A or B may be -1 for single-list prediction; weights are denom,w0,o0,w1,o1. */
  public Block(int plane,int x,int y,int w,int h,int a,int ax,int ay,int b,int bx,int by,int[] residual,int[] weights){
   this(plane,x,y,w,h,a,ax,ay,b,bx,by,residual,weights,false);
  }
  // Only the entropy decoder may transfer freshly allocated residuals.
  // Public block construction still copies caller-owned arrays.
  static Block decoded(int plane,int x,int y,int w,int h,int a,int ax,int ay,int b,int bx,int by,int[] residual,int[] weights){
   return new Block(plane,x,y,w,h,a,ax,ay,b,bx,by,residual,weights,true);
  }
  private Block(int plane,int x,int y,int w,int h,int a,int ax,int ay,int b,int bx,int by,int[] residual,int[] weights,boolean ownedResidual){
   if(a< -1||b< -1||a==-1&&b==-1||weights!=null&&weights.length!=5)throw new IllegalArgumentException("block syntax");
   this.intraMode=-1;this.intraQp=0;this.strong=false;this.transformSkip=false;this.scalingList=null;this.plane=plane;this.x=x;this.y=y;this.w=w;this.h=h;this.a=a;this.ax=ax;this.ay=ay;this.b=b;this.bx=bx;this.by=by;this.residual=residual==null||ownedResidual?residual:residual.clone();this.weights=weights==null?null:weights.clone();
  }
  private Block(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong,boolean transformSkip,OriginalHevcScalingList scalingList){
   if(plane<0||plane>2||n<4||n>32||levels==null||levels.length!=n*n||mode<0||mode>34)throw new IllegalArgumentException("intra block syntax");
   this.plane=plane;this.x=x;this.y=y;this.w=n;this.h=n;a=b=-1;ax=ay=bx=by=0;residual=levels.clone();weights=null;intraMode=mode;intraQp=qp;this.strong=strong;this.transformSkip=transformSkip;this.scalingList=scalingList;
  }
  static Block intra(int plane,int x,int y,int n,int[] levels,int qp,int mode){return new Block(plane,x,y,n,levels,qp,mode,false,false,null);}
  static Block intra(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong){return new Block(plane,x,y,n,levels,qp,mode,strong,false,null);}
  static Block intra(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong,boolean skip){return new Block(plane,x,y,n,levels,qp,mode,strong,skip,null);}
  static Block intra(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong,boolean skip,OriginalHevcScalingList scalingList){return new Block(plane,x,y,n,levels,qp,mode,strong,skip,scalingList);}
 }
 /** Construct a prediction block from decoded MVD bins and caller-derived MVPs.
  * A null bin source denotes an explicitly inferred zero difference for an active list. */
 public static Block motionBlock(int plane,int x,int y,int w,int h,int a,int ax,int ay,OriginalHevcMotionSyntax.Bins da,int b,int bx,int by,OriginalHevcMotionSyntax.Bins db,int[] residual,int[] weights)throws java.io.IOException{
  if(a< -1||b< -1||(a==-1&&b==-1)||(a==-1&&da!=null)||(b==-1&&db!=null))throw new IllegalArgumentException("motion lists");
  int[] va=a<0?new int[2]:OriginalHevcMotionSyntax.resolve(ax,ay,da==null?new int[2]:OriginalHevcMotionSyntax.difference(da));
  int[] vb=b<0?new int[2]:OriginalHevcMotionSyntax.resolve(bx,by,db==null?new int[2]:OriginalHevcMotionSyntax.difference(db));
  return new Block(plane,x,y,w,h,a,va[0],va[1],b,vb[0],vb[1],residual,weights);
 }
 public List<OriginalHevcDisplayQueue.Frame> intra(int poc,OriginalHevcShortTermRps rps,boolean reference,boolean output,int[][] planes){var result=display.commit(refs,poc,rps,reference,output,planes);pruneMotion();if(reference)intraPocs.add(poc);return result;}
 public List<OriginalHevcDisplayQueue.Frame> inter(int poc,OriginalHevcShortTermRps rps,boolean reference,boolean output,int count0,int[] mod0,int count1,int[] mod1,List<Block> blocks){
  return inter(poc,rps,reference,output,count0,mod0,count1,mod1,blocks,null);
 }
 interface PictureFilter {int[][] filter(int[][] pixels);}
 List<OriginalHevcDisplayQueue.Frame> inter(int poc,OriginalHevcShortTermRps rps,boolean reference,boolean output,int count0,int[] mod0,int count1,int[] mod1,List<Block> blocks,PictureFilter filter){
  if(blocks==null||blocks.isEmpty()||count0<0||count0>16||count1<0||count1>16||count0+count1==0||count0==0&&mod0!=null||count1==0&&mod1!=null)throw new IllegalArgumentException("inter configuration");
  int[] l0=count0==0?new int[0]:refs.referenceList(poc,rps,false,count0,mod0),l1=count1==0?new int[0]:refs.referenceList(poc,rps,true,count1,mod1);
  refs.begin();strongFiltered=strongChanged=0;try{
   for(Block t:blocks){if(t==null||t.a>=l0.length||t.b>=l1.length)throw new IllegalArgumentException("reference index");
    if(t.intraMode>=0){int[] filterStats=refs.intraBlockWithStrong(t.plane,t.x,t.y,t.w,t.residual,t.intraQp,t.intraMode,t.strong,t.transformSkip,t.scalingList);strongFiltered+=filterStats[0];strongChanged+=filterStats[1];continue;}
    boolean left=t.a>=0;int a=left?l0[t.a]:l1[t.b],ax=left?t.ax:t.bx,ay=left?t.ay:t.by;Integer b=left&&t.b>=0?l1[t.b]:null;
    if(t.weights==null)refs.block(t.plane,t.x,t.y,t.w,t.h,a,ax,ay,b,t.bx,t.by,t.residual);
    else {int[] v=t.weights;refs.weightedBlock(t.plane,t.x,t.y,t.w,t.h,a,ax,ay,b,t.bx,t.by,t.residual,v[0],v[left?1:3],v[left?2:4],v[3],v[4]);}
   }
   int[][] picture=refs.finish();var result=display.commit(refs,poc,rps,reference,output,filter==null?picture:filter.filter(picture));pruneMotion();return result;
  }finally{refs.begin();}
 }
 private void pruneMotion(){motion.keySet().retainAll(refs.referencePocs());intraPocs.retainAll(refs.referencePocs());}
 void recordMotion(int poc,OriginalHevcMotionGrid.Snapshot snapshot){if(refs.referencePocs().contains(poc))motion.put(poc,snapshot);}
 OriginalHevcMotionGrid.Snapshot collocated(int poc)throws java.io.IOException{if(intraPocs.contains(poc))return null;var result=motion.get(poc);if(result==null)throw new java.io.IOException("collocated motion not available");return result;}
 int strongFiltered(){return strongFiltered;} int strongChanged(){return strongChanged;}
 public Set<Integer> references(){return refs.referencePocs();}
 public List<OriginalHevcDisplayQueue.Frame> finish(){return display.finish();}
 public void reset(){display.reset(refs);motion.clear();intraPocs.clear();}
}
