package com.freeview.tv.proprietary;
import java.nio.file.*;
import java.util.*;
/** Exact unchanged R175 prediction and picture oracle. Integer samples only. */
public final class GenerateIntraVectors {
 static final Random RANDOM=new Random(4364175004L);
 static int clip(int v,int max){return Math.max(0,Math.min(max,v));}
 static int[][] neighbors(int n,int d,int k){
  int max=(1<<d)-1,mid=1<<(d-1),len=2*n+1;
  int[] top=new int[len],left=new int[len];
  for(int i=0;i<len;i++)switch(k){
   case 0:top[i]=left[i]=mid;break;
   case 1:top[i]=(i&1)==0?0:max;left[i]=(i&1)==0?max:0;break;
   case 2:top[i]=RANDOM.nextInt(max+1);left[i]=RANDOM.nextInt(max+1);break;
   case 3:top[i]=clip(mid+i,max);left[i]=clip(mid-i,max);break;
   case 4:
   case 5:
    int perturb=(i==0||i==n||i==2*n)?0:(i%3)-1;
    top[i]=clip(mid+i+perturb,max);left[i]=clip(mid-i+perturb,max);
    if(k==5&&i==n)top[i]+=1<<(d-6); // exactly the strong-threshold equality on top for n=32.
    break;
   case 6:top[i]=i<n?max:0;left[i]=i<n?0:max;break;
   default:top[i]=clip(mid+((i%4)-2)*3,max);left[i]=clip(mid+((i%5)-2)*7,max);
  }
  left[0]=top[0];return new int[][]{top,left};
 }
 static final class Picture{
  final int w,h,x,y,n,d;final int[] samples,ring;final boolean[] ready;final OriginalHevcIntraPicture picture;
  Picture(int w,int h,int x,int y,int n,int d,int[] requestedRing){
   this.w=w;this.h=h;this.x=x;this.y=y;this.n=n;this.d=d;
   samples=new int[w*h];Arrays.fill(samples,65535);ready=new boolean[w*h];ring=new int[4*n+1];Arrays.fill(ring,-1);
   for(int i=0;i<ring.length;i++){
    int rx=i<=2*n?x-1:x+(i-2*n)-1,ry=i<2*n?y+2*n-1-i:y-1;
    if(rx>=0&&ry>=0&&rx<w&&ry<h&&requestedRing[i]>=0){
     samples[ry*w+rx]=requestedRing[i];ready[ry*w+rx]=true;ring[i]=requestedRing[i];
    }
   }
   picture=new OriginalHevcIntraPicture(w,h,d,samples,ready);
  }
  int[] prediction(int mode,boolean luma,boolean strong){
   picture.reconstruct(x,y,n,new int[n*n],0,mode,luma,false,strong);
   int[] pred=new int[n*n];for(int j=0;j<n;j++)System.arraycopy(samples,(y+j)*w+x,pred,j*n,n);return pred;
  }
 }
 static int[] ringFromNeighbors(int n,int[][] r){
  int[] ring=new int[4*n+1];for(int i=0;i<2*n;i++)ring[i]=r[1][2*n-i];ring[2*n]=r[0][0];for(int i=1;i<=2*n;i++)ring[2*n+i]=r[0][i];return ring;
 }
 static void emitPrepared(IntraFixture out,int n,int d,int mode,int[][] r,int k)throws Exception{
  int[] raw=OriginalHevcReconstruction.predict(r[0],r[1],n,d,mode);
  out.emit(0,n,d,mode,false,false,0,0,0,0,new int[0],r[0],r[1],raw,0,0);
  for(boolean luma:new boolean[]{false,true})for(boolean strong:new boolean[]{false,true}){
   Picture p=new Picture(3*n+2,3*n+2,1,1,n,d,ringFromNeighbors(n,r));
   int[][] prepared=p.picture.references(p.x,p.y,n);
   if(!Arrays.deepEquals(prepared,r))throw new AssertionError("reference assembly");
   int[] pred=p.prediction(mode,luma,strong);
   if(!luma&&!Arrays.equals(raw,pred))throw new AssertionError("chroma no luma filters");
   out.emit(1,n,d,mode,luma,strong,0,0,0,0,new int[0],r[0],r[1],pred,p.picture.strongFiltered(),p.picture.strongChanged());
  }
 }
 static void emitRing(IntraFixture out,int n,int d,int mode,int k)throws Exception{
  int w=3*n+2,h=2*n+3,x,y;
  switch(k){case 0:x=0;y=0;break;case 1:x=1;y=1;break;case 2:x=w-n;y=h-n;break;case 3:x=0;y=n;break;case 4:x=n;y=0;break;default:x=1;y=1;}
  int[] ring=ringFromNeighbors(n,neighbors(n,d,k+1));for(int i=0;i<ring.length;i++){
   boolean available=switch(k){case 0->false;case 1->i==ring.length-1;case 2->i%3!=0;case 3->i>2*n&&i%2==0;case 4->i<2*n&&i%2==1;default->i!=2*n&&RANDOM.nextBoolean();};
   if(!available)ring[i]=-1;
  }
  Picture p=new Picture(w,h,x,y,n,d,ring);
  int[][] prepared=p.picture.references(x,y,n);
  boolean luma=k%2==0||k==5,strong=k>=2;
  int[] pred=p.prediction(mode,luma,strong);
  out.emit(2,n,d,mode,luma,strong,w,h,x,y,p.ring,prepared[0],prepared[1],pred,p.picture.strongFiltered(),p.picture.strongChanged());
 }
 public static void main(String[] args)throws Exception{
  if(args.length!=1)throw new IllegalArgumentException("fixture path");
  try(IntraFixture out=new IntraFixture(Path.of(args[0]))){
   for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32})for(int mode=0;mode<35;mode++){
    for(int k=0;k<8;k++)emitPrepared(out,n,d,mode,neighbors(n,d,k),k);
    for(int k=0;k<6;k++)emitRing(out,n,d,mode,k);
   }
   if(out.records!=12880)throw new AssertionError("count");
   System.out.println("PASS unchanged R175 Java raw/filtered/picture reference oracle: "+out.records+" records, "+out.samples+" exact prediction samples (integer-only).");
  }
 }
}
