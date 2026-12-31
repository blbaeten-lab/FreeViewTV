package com.freeview.tv.proprietary;
import java.util.*;
/** Bounded reference storage and block reconstruction from already decoded inter syntax. */
public final class OriginalHevcInterPicture {
 private final int width,height,depth,limit; private final LinkedHashMap<Integer,OriginalHevcMotion.Plane[]> refs=new LinkedHashMap<>();
 private final int[][] output; private final boolean[][] covered;
 public OriginalHevcInterPicture(int width,int height,int depth,int limit){
  if(width<2||height<2||(width&1)!=0||(height&1)!=0||(long)width*height>16_777_216L||(depth!=8&&depth!=10)||limit<1||limit>16)throw new IllegalArgumentException("picture configuration");
  this.width=width;this.height=height;this.depth=depth;this.limit=limit;output=new int[][]{new int[width*height],new int[width*height/4],new int[width*height/4]};covered=new boolean[][]{new boolean[output[0].length],new boolean[output[1].length],new boolean[output[2].length]};
 }
 boolean matches(int w,int h,int d){return width==w&&height==h&&depth==d;}
 public void store(int poc,int[][] planes){if(planes==null||planes.length!=3||(!refs.containsKey(poc)&&refs.size()==limit))throw new IllegalArgumentException("reference capacity or planes");OriginalHevcMotion.Plane[] p=new OriginalHevcMotion.Plane[3];for(int i=0;i<3;i++)p[i]=new OriginalHevcMotion.Plane(planes[i],i==0?width:width/2,i==0?height:height/2,depth);refs.put(poc,p);}
 /** Resolve the active lists against stored pictures, without mutating reference state. */
 public int[] referenceList(int poc,OriginalHevcShortTermRps rps,boolean list1,int count,int[] modification){
  if(rps==null)throw new IllegalArgumentException("missing RPS");return rps.list(poc,refs.keySet(),list1,count,modification);
 }
 public Set<Integer> referencePocs(){return Collections.unmodifiableSet(new LinkedHashSet<>(refs.keySet()));}
 /** Atomically apply short-term marking and optionally insert the completed picture.
  * Unused-but-retained RPS entries are preserved. Long-term references are unsupported. */
 public void commit(int poc,OriginalHevcShortTermRps rps,boolean reference,int[][] planes){commit(poc,rps,reference,planes,null);}
 // Caller is the display queue after it created a private immutable snapshot.
 void commitSharedSnapshot(int poc,OriginalHevcShortTermRps rps,OriginalHevcDisplayQueue.Frame frame){
  if(frame==null||frame.poc!=poc||!matches(frame.width,frame.height,frame.depth))throw new IllegalArgumentException("shared reference format");
  commit(poc,rps,true,null,frame);
 }
 private void commit(int poc,OriginalHevcShortTermRps rps,boolean reference,int[][] planes,OriginalHevcDisplayQueue.Frame shared){
  if(rps==null||refs.containsKey(poc))throw new IllegalArgumentException("RPS or duplicate POC");
  LinkedHashMap<Integer,OriginalHevcMotion.Plane[]> next=new LinkedHashMap<>();
  int[] deltas=rps.deltas();boolean[] used=rps.used();
  for(int i=0;i<deltas.length;i++){long k=(long)poc+deltas[i];if(k<Integer.MIN_VALUE||k>Integer.MAX_VALUE)throw new IllegalArgumentException("reference POC overflow");
   OriginalHevcMotion.Plane[] old=refs.get((int)k);if(old!=null)next.put((int)k,old);else if(used[i])throw new IllegalArgumentException("missing active reference");}
  if(reference){if(next.size()>=limit||shared==null&&(planes==null||planes.length!=3))throw new IllegalArgumentException("reference capacity or planes");
   OriginalHevcMotion.Plane[] p;
   if(shared!=null)p=shared.referencePlanes();
   else{p=new OriginalHevcMotion.Plane[3];for(int i=0;i<3;i++)p[i]=new OriginalHevcMotion.Plane(planes[i],i==0?width:width/2,i==0?height:height/2,depth);}
   next.put(poc,p);}
  refs.clear();refs.putAll(next);
 }
 public void release(int poc){refs.remove(poc);}
 public void reset(){refs.clear();begin();}
 /** A new picture invalidates every sample via the coverage mask. Old
  * backing pixels are never used by intra references and cannot be returned
  * until all samples have been overwritten and coverage has been checked. */
 public void begin(){for(boolean[] plane:covered)Arrays.fill(plane,false);}
 public void block(int plane,int x,int y,int w,int h,int pocA,int mvAx,int mvAy,Integer pocB,int mvBx,int mvBy,int[] residual){
  reconstruct(plane,x,y,w,h,pocA,mvAx,mvAy,pocB,mvBx,mvBy,residual,null);
 }
 /** Intra reconstruction uses only earlier decoded samples in this picture; no reference mutation. */
 void intraBlock(int plane,int x,int y,int n,int[] levels,int qp,int mode){
  intraBlockWithStrong(plane,x,y,n,levels,qp,mode,false);
 }
 int[] intraBlockWithStrong(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong){return intraBlockWithStrong(plane,x,y,n,levels,qp,mode,strong,false);}
 int[] intraBlockWithStrong(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong,boolean transformSkip){return intraBlockWithStrong(plane,x,y,n,levels,qp,mode,strong,transformSkip,null);}
 int[] intraBlockWithStrong(int plane,int x,int y,int n,int[] levels,int qp,int mode,boolean strong,boolean transformSkip,OriginalHevcScalingList scalingList){
  if(plane<0||plane>2)throw new IllegalArgumentException("intra plane");
  int w=plane==0?width:width/2,h=plane==0?height:height/2;
  var intra=new OriginalHevcIntraPicture(w,h,depth,output[plane],covered[plane]);intra.reconstruct(x,y,n,levels,qp,mode,plane==0,plane==0&&n==4,strong,transformSkip,scalingList,plane);return new int[]{intra.strongFiltered(),intra.strongChanged()};
 }
 public void weightedBlock(int plane,int x,int y,int w,int h,int pocA,int mvAx,int mvAy,Integer pocB,int mvBx,int mvBy,int[] residual,int denom,int weightA,int offsetA,int weightB,int offsetB){
  reconstruct(plane,x,y,w,h,pocA,mvAx,mvAy,pocB,mvBx,mvBy,residual,new int[]{denom,weightA,offsetA,weightB,offsetB});
 }
 private void reconstruct(int plane,int x,int y,int w,int h,int pocA,int mvAx,int mvAy,Integer pocB,int mvBx,int mvBy,int[] residual,int[] weights){
  if(plane<0||plane>2)throw new IllegalArgumentException("plane");int pw=plane==0?width:width/2,ph=plane==0?height:height/2;
  if(x<0||y<0||w<1||h<1||w>64||h>64||x>pw-w||y>ph-h||residual!=null&&residual.length!=w*h)throw new IllegalArgumentException("block bounds");
  OriginalHevcMotion.Plane[] a=refs.get(pocA),b=pocB==null?null:refs.get(pocB);if(a==null||(pocB!=null&&b==null))throw new IllegalArgumentException("missing reference");
  for(int j=0;j<h;j++)for(int i=0;i<w;i++)if(covered[plane][(y+j)*pw+x+i])throw new IllegalArgumentException("overlapping block");
  int[] p=weights!=null?a[plane].weighted(b==null?null:b[plane],x,y,mvAx,mvAy,mvBx,mvBy,w,h,plane!=0,weights[0],weights[1],weights[2],weights[3],weights[4]):b==null?a[plane].predict(x,y,mvAx,mvAy,w,h,plane!=0):a[plane].bipredict(b[plane],x,y,mvAx,mvAy,mvBx,mvBy,w,h,plane!=0);
  if(residual==null){
   // Motion prediction already clips to the legal sample range. Preserve
   // exact overlap checks above and copy only the validated complete block.
   for(int j=0;j<h;j++){int d=(y+j)*pw+x;System.arraycopy(p,j*w,output[plane],d,w);Arrays.fill(covered[plane],d,d+w,true);}
  }else for(int j=0;j<h;j++)for(int i=0;i<w;i++){int s=j*w+i,d=(y+j)*pw+x+i;long value=(long)p[s]+residual[s];output[plane][d]=(int)Math.max(0,Math.min((1<<depth)-1,value));covered[plane][d]=true;}
 }
 public int[][] finish(){int[][] p=new int[3][];for(int i=0;i<3;i++){for(boolean c:covered[i])if(!c)throw new IllegalStateException("incomplete picture");p[i]=output[i].clone();}return p;}
}
