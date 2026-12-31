package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental inter prediction syntax; caller supplies list direction, context mapping and derived MVP candidates. */
public final class OriginalHevcInterSyntax {
 private OriginalHevcInterSyntax(){}
 public interface Bins {int reference(int context)throws IOException; int bypass()throws IOException; int predictor()throws IOException; OriginalHevcMotionSyntax.Bins difference();}
 private static int bit(int n)throws IOException{if(n!=0&&n!=1)throw new IOException("invalid inter bin");return n;}
 /** Truncated unary: first two decisions context coded, remainder bypass coded. */
 public static int referenceIndex(int count,Bins b)throws IOException{if(count<1||count>16||b==null)throw new IllegalArgumentException("reference count/bins");int i=0;while(i<count-1&&bit(i<2?b.reference(i):b.bypass())==1)i++;return i;}
 public interface Candidates {int[][] forReference(int index);}
 public static final class Motion {public final int index,x,y;private Motion(int i,int x,int y){index=i;this.x=x;this.y=y;}}
 /** Reference index, MVD, then MVP flag in bitstream order. Inferred zero MVD consumes no MVD bins. */
 public static Motion motion(int count,Bins b,Candidates candidates,boolean zero)throws IOException{if(candidates==null)throw new IllegalArgumentException("candidates");int i=referenceIndex(count,b);int[][] c=candidates.forReference(i);if(c==null||c.length!=2)throw new IllegalArgumentException("two MVP candidates required");for(int[] v:c)if(v==null||v.length!=2||v[0]<-32768||v[0]>32767||v[1]<-32768||v[1]>32767)throw new IllegalArgumentException("MVP range");int[] d=zero?new int[2]:OriginalHevcMotionSyntax.difference(b.difference());int[] p=c[bit(b.predictor())],v=OriginalHevcMotionSyntax.resolve(p[0],p[1],d);return new Motion(i,v[0],v[1]);}
 /** List direction for non-merge prediction units. Context mapping supplied by caller. */
 public enum Direction { L0,L1,BI }
 public interface DirectionBins { int bi(int depth)throws IOException; int list()throws IOException; }
 public static Direction direction(boolean bSlice,int width,int height,int depth,DirectionBins bins)throws IOException{
  if(width<4||height<4||width>64||height>64||width%4!=0||height%4!=0||depth<0||depth>3)throw new IllegalArgumentException("prediction geometry");
  if(!bSlice)return Direction.L0;
  if(bins==null)throw new IllegalArgumentException("direction bins");
  if(width+height!=12&&bit(bins.bi(depth))==1)return Direction.BI;
  return bit(bins.list())==0?Direction.L0:Direction.L1;
 }
 public interface MergeBins { int first()throws IOException; int bypass()throws IOException; }
 public static int mergeIndex(int count,MergeBins bins)throws IOException{
  if(count<1||count>5||bins==null)throw new IllegalArgumentException("merge count/bins");
  int i=0;while(i<count-1&&bit(i==0?bins.first():bins.bypass())==1)i++;return i;
 }
 /** A decoded motion candidate from an available same-slice neighbour. */
 public static Motion candidate(int index,int x,int y){if(index<0||index>15||x< -32768||x>32767||y< -32768||y>32767)throw new IllegalArgumentException("candidate motion range");return new Motion(index,x,y);}
 public static Prediction candidate(Motion l0,Motion l1){if(l0==null&&l1==null)throw new IllegalArgumentException("empty candidate");return new Prediction(l0,l1);}
 public static final class Prediction {public final Motion l0,l1;private Prediction(Motion a,Motion b){l0=a;l1=b;}
  public OriginalHevcInterSequence.Block block(int plane,int x,int y,int w,int h,int[] residual,int[] weights){return OriginalHevcInterSyntax.block(plane,x,y,w,h,l0,l1,residual,weights);}
  OriginalHevcInterSequence.Block decodedBlock(int plane,int x,int y,int w,int h,int[] residual,int[] weights){return OriginalHevcInterSequence.Block.decoded(plane,x,y,w,h,l0==null?-1:l0.index,l0==null?0:l0.x,l0==null?0:l0.y,l1==null?-1:l1.index,l1==null?0:l1.x,l1==null?0:l1.y,residual,weights);}}
 public static Prediction prediction(Direction direction,int count0,Bins bins0,Candidates candidates0,int count1,Bins bins1,Candidates candidates1,boolean mvdL1Zero)throws IOException{
  if(direction==null)throw new IllegalArgumentException("direction");
  boolean a=direction!=Direction.L1,b=direction!=Direction.L0;
  if(a&&(count0<1||count0>16||bins0==null||candidates0==null)||b&&(count1<1||count1>16||bins1==null||candidates1==null))throw new IllegalArgumentException("active reference lists");
  return new Prediction(a?motion(count0,bins0,candidates0,false):null,b?motion(count1,bins1,candidates1,mvdL1Zero&&a):null);
 }
 public static Bins cabac(OriginalHevcContextBank bank,int ref0,int ref1,int mvp,int mvd0,int mvd1){if(bank==null)throw new IllegalArgumentException("bank");return new Bins(){public int reference(int c)throws IOException{return bank.decision(c==0?ref0:ref1);}public int bypass()throws IOException{return bank.bypass();}public int predictor()throws IOException{return bank.decision(mvp);}public OriginalHevcMotionSyntax.Bins difference(){return OriginalHevcMotionSyntax.cabac(bank,mvd0,mvd1);}};}
 /** Connect a parsed prediction unit to the reconstruction sequence. A null list means inactive. */
 public static OriginalHevcInterSequence.Block block(int plane,int x,int y,int w,int h,Motion a,Motion b,int[] residual,int[] weights){return new OriginalHevcInterSequence.Block(plane,x,y,w,h,a==null?-1:a.index,a==null?0:a.x,a==null?0:a.y,b==null?-1:b.index,b==null?0:b.x,b==null?0:b.y,residual,weights);}
}
