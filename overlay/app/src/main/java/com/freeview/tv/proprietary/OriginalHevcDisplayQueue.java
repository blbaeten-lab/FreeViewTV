package com.freeview.tv.proprietary;
import java.util.*;
/** Bounded output ordering for an already reconstructed progressive picture sequence.
 * Reorder depth is supplied by the caller from stream constraints. Not a slice decoder. */
public final class OriginalHevcDisplayQueue {
 public static final class Frame {
  public final int poc,width,height,depth; private final int[][] planes;
  private Frame(int poc,int width,int height,int depth,int[][] planes){this.poc=poc;this.width=width;this.height=height;this.depth=depth;this.planes=planes;}
  public int[][] planes(){return copy(planes);}
  /** The frame can create read-only motion planes without exposing its arrays.
   * Its private snapshot was validated before publication. */
  OriginalHevcMotion.Plane[] referencePlanes(){
   OriginalHevcMotion.Plane[] p=new OriginalHevcMotion.Plane[3];
   for(int i=0;i<3;i++)p[i]=OriginalHevcMotion.Plane.sharedValidatedSnapshot(planes[i],i==0?width:width/2,i==0?height:height/2,depth);
   return p;
  }
  /** Internal presentation only: immutable private snapshots are read directly;
   * callers receive a newly allocated ARGB array, never the reference planes. */
  OriginalMjpeg.Frame displayArgb(boolean bt709){return new OriginalMjpeg.Frame(width,height,OriginalVideoDecoder.i420IntPlanes(planes,width,height,depth,bt709));}
  /** Convert the requested conformance window without creating cropped YUV arrays.
   * The explicitly opted-in native color experiment keeps its exact packed-input path. */
  OriginalMjpeg.Frame displayArgbCropped(int x,int y,int w,int h,boolean bt709){
   checkCrop(x,y,w,h);
   if(x==0&&y==0&&w==width&&h==height)return displayArgb(bt709);
   if(OriginalHevcNativeMath.colorActive())return cropped(x,y,w,h).displayArgb(bt709);
   return new OriginalMjpeg.Frame(w,h,OriginalVideoDecoder.i420CropArgb(planes,width,height,x,y,w,h,depth,bt709));
  }
  private void checkCrop(int x,int y,int w,int h){if(x<0||y<0||w<=0||h<=0||(x&1)!=0||(y&1)!=0||(w&1)!=0||(h&1)!=0||x>width-w||y>height-h)throw new IllegalArgumentException("conformance crop");}
  /** Presentation crop only; original coded reference planes remain untouched. */
  public Frame cropped(int x,int y,int w,int h){
   checkCrop(x,y,w,h);
   if(x==0&&y==0&&w==width&&h==height)return this;
   int[][] out=new int[3][];
   for(int p=0;p<3;p++){int scale=p==0?1:2,pw=w/scale,ph=h/scale,stride=width/scale;out[p]=new int[pw*ph];for(int row=0;row<ph;row++)System.arraycopy(planes[p],(y/scale+row)*stride+x/scale,out[p],row*pw,pw);}
   return new Frame(poc,w,h,depth,out);
  }
 }
 private final int reorder, width,height,depth; private final TreeMap<Integer,Frame> pending=new TreeMap<>();
 private Integer last; private boolean ended;
 public OriginalHevcDisplayQueue(int width,int height,int depth,int reorder,long byteLimit){
  if(width<2||height<2||(width&1)!=0||(height&1)!=0||(long)width*height>16777216L||(depth!=8&&depth!=10)||reorder<0||reorder>15||byteLimit<6L*width*height*(reorder+1))throw new IllegalArgumentException("display limits");
  this.width=width;this.height=height;this.depth=depth;this.reorder=reorder;
 }
 private static int[][] copy(int[][] src){int[][] out=new int[src.length][];for(int i=0;i<src.length;i++)out[i]=src[i].clone();return out;}
 private void validateShape(int[][] planes){
  if(planes==null||planes.length!=3)throw new IllegalArgumentException("planes");
  for(int i=0;i<3;i++)if(planes[i]==null||planes[i].length!=(i==0?width*height:width*height/4))throw new IllegalArgumentException("plane dimensions");
 }
 private void validatePlanes(int[][] planes){
  validateShape(planes);
  for(int[] plane:planes)for(int s:plane)if(s<0||s>=(1<<depth))throw new IllegalArgumentException("sample range");
 }
 private Frame validate(int poc,int[][] planes){
  if(ended||pending.containsKey(poc)||(last!=null&&poc<=last)||planes==null||planes.length!=3)throw new IllegalArgumentException("display order or planes");
  validateShape(planes);
  int[][] privateSnapshot=copy(planes);validatePlanes(privateSnapshot);
  return new Frame(poc,width,height,depth,privateSnapshot);
 }
 private Frame pop(){Frame f=pending.pollFirstEntry().getValue();last=f.poc;return f;}
 public List<Frame> offer(int poc,int[][] planes){Frame f=validate(poc,planes);pending.put(poc,f);return pending.size()>reorder?List.of(pop()):List.of();}
 /** Commit an already reconstructed picture to reference storage and queue output atomically on validation failure. */
 public List<Frame> commit(OriginalHevcInterPicture refs,int poc,OriginalHevcShortTermRps rps,boolean reference,boolean output,int[][] planes){
  if(refs==null||ended||!refs.matches(width,height,depth))throw new IllegalArgumentException("display state or reference configuration");
  if(!output)validatePlanes(planes);
  Frame f=output?validate(poc,planes):null;
  // A displayed reference picture already owns a validated private copy.
  // Both readers may share it without exposing mutable caller-owned planes.
  if(f!=null&&reference)refs.commitSharedSnapshot(poc,rps,f);
  else refs.commit(poc,rps,reference,planes);
  if(f==null)return List.of();pending.put(poc,f);return pending.size()>reorder?List.of(pop()):List.of();
 }
 public List<Frame> finish(){if(ended)throw new IllegalStateException("already finished");List<Frame> frames=new ArrayList<>();while(!pending.isEmpty())frames.add(pop());ended=true;return Collections.unmodifiableList(frames);}
 public int pending(){return pending.size();}
 public void reset(){pending.clear();last=null;ended=false;}
 /** Discard both output and reference state at a caller-verified discontinuity. */
 public void reset(OriginalHevcInterPicture refs){if(refs==null||!refs.matches(width,height,depth))throw new IllegalArgumentException("reference configuration");refs.reset();reset();}
}
