package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalNativeIntraMediaProof{
 public static void main(String[] args)throws Exception{
  Random r=new Random(4364186L);long compared=0,blocks=0;
  for(int depth:new int[]{8,10})for(int n:new int[]{4,8,16,32})for(int mode=0;mode<35;mode++)for(boolean luma:new boolean[]{false,true})for(boolean strong:new boolean[]{false,true}){
   int size=4*n,px=n,py=n,max=(1<<depth)-1;int[] src=new int[size*size];boolean[] ready=new boolean[src.length];
   for(int i=0;i<src.length;i++){src[i]=r.nextInt(max+1);ready[i]=true;}
   for(int y=py;y<py+n;y++)Arrays.fill(ready,y*size+px,y*size+px+n,false);
   int[] a=src.clone(),b=src.clone();boolean[] ar=ready.clone(),br=ready.clone();
   var javaPicture=new OriginalHevcIntraPicture(size,size,depth,a,ar);javaPicture.reconstruct(px,py,n,new int[n*n],0,mode,luma,false,strong);
   if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableIntraForPrivateTest())throw new AssertionError("native intra");
   try{var nativePicture=new OriginalHevcIntraPicture(size,size,depth,b,br);nativePicture.reconstruct(px,py,n,new int[n*n],0,mode,luma,false,strong);
    if(!Arrays.equals(a,b)||!Arrays.equals(ar,br)||javaPicture.strongFiltered()!=nativePicture.strongFiltered()||javaPicture.strongChanged()!=nativePicture.strongChanged()||OriginalHevcNativeMath.intraCalls()!=1)throw new AssertionError("intra differs d="+depth+" n="+n+" mode="+mode);}
   finally{OriginalHevcNativeMath.disable();}
   compared+=n*n;blocks++;
  }
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableIntraForPrivateTest())throw new AssertionError("native intra opt-in");
  try{OriginalHevc4364R99Test.main(new String[0]); OriginalHevc4364R106Test.main(new String[0]);long prior=OriginalHevcNativeMath.intraCalls();OriginalHevc4364R154Test.main(new String[0]);
   System.out.println("R154 actual WPP native intra invocations "+(OriginalHevcNativeMath.intraCalls()-prior));
   if(OriginalHevcNativeMath.intraCalls()==0)throw new AssertionError("missing actual intra");
   System.out.println("PASS R186: "+blocks+" exact filtered prediction blocks/"+compared+" pixels, actual synthetic R99/R106/WPP native intra calls "+OriginalHevcNativeMath.intraCalls()+".");}
  finally{OriginalHevcNativeMath.disable();}
 }
}
