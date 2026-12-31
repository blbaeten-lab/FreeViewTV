package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R157Test{
 static int clip(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
 private static int diff(int[] a){return Math.abs(a[2]-2*a[1]+a[0]);}
 private static boolean strong(int[] p,int[] q,int dpq,int beta,int tc){return 2*dpq<(beta>>2)&&Math.abs(p[3]-p[0])+Math.abs(q[0]-q[3])<(beta>>3)&&Math.abs(p[0]-q[0])<((5*tc+1)>>1);}
 private static int[] side(int[] a,int origin,int stride,boolean p){int[] out=new int[4];for(int i=0;i<4;i++)out[i]=a[origin+(p?-(i+1):i)*stride];return out;}
 private static void put(int[] a,int origin,int stride,boolean p,int i,int value){a[origin+(p?-(i+1):i)*stride]=value;}
 private static void lumaEdge(int[] a,int origin,int stride,int along,int beta,int tc,int max){
  if(beta==0||tc==0)return;
  int[][] ps=new int[4][],qs=new int[4][];
  for(int k=0;k<4;k++){ps[k]=side(a,origin+k*along,stride,true);qs[k]=side(a,origin+k*along,stride,false);}
  int dp0=diff(ps[0]),dp3=diff(ps[3]),dq0=diff(qs[0]),dq3=diff(qs[3]);
  int dp=dp0+dp3,dq=dq0+dq3;if(dp+dq>=beta)return;
  boolean useStrong=strong(ps[0],qs[0],dp0+dq0,beta,tc)&&strong(ps[3],qs[3],dp3+dq3,beta,tc);
  int sideLimit=(beta+(beta>>1))>>3;boolean fp=dp<sideLimit,fq=dq<sideLimit;
  for(int k=0;k<4;k++){
   int[] p=ps[k],q=qs[k];int at=origin+k*along;
   if(useStrong){
    int[] v={(p[2]+2*p[1]+2*p[0]+2*q[0]+q[1]+4)>>3,(p[2]+p[1]+p[0]+q[0]+2)>>2,(2*p[3]+3*p[2]+p[1]+p[0]+q[0]+4)>>3};
    int[] u={(p[1]+2*p[0]+2*q[0]+2*q[1]+q[2]+4)>>3,(p[0]+q[0]+q[1]+q[2]+2)>>2,(p[0]+q[0]+q[1]+3*q[2]+2*q[3]+4)>>3};
    for(int i=0;i<3;i++){put(a,at,stride,true,i,clip(v[i],p[i]-2*tc,p[i]+2*tc));put(a,at,stride,false,i,clip(u[i],q[i]-2*tc,q[i]+2*tc));}
   }else{
    int delta=(9*(q[0]-p[0])-3*(q[1]-p[1])+8)>>4;
    if(Math.abs(delta)>=10*tc)continue;
    delta=clip(delta,-tc,tc);put(a,at,stride,true,0,clip(p[0]+delta,0,max));put(a,at,stride,false,0,clip(q[0]-delta,0,max));
    int half=tc>>1;
    if(fp){int change=clip((((p[2]+p[0]+1)>>1)-p[1]+delta)>>1,-half,half);put(a,at,stride,true,1,clip(p[1]+change,0,max));}
    if(fq){int change=clip((((q[2]+q[0]+1)>>1)-q[1]-delta)>>1,-half,half);put(a,at,stride,false,1,clip(q[1]+change,0,max));}
   }
  }
 }

 public static void main(String[] args)throws Exception{
  var method=OriginalHevcDeblock.class.getDeclaredMethod("lumaEdge",int[].class,int.class,int.class,int.class,int.class,int.class,int.class);method.setAccessible(true);
  Random r=new Random(4364157L);int tried=0,changed=0,strongLikely=0;long samples=0;
  for(int depth:new int[]{8,10})for(boolean vertical:new boolean[]{false,true})for(int i=0;i<25000;i++){
   int max=(1<<depth)-1,scale=1<<(depth-8),stride=vertical?1:16,along=vertical?16:1,origin=vertical?8:8*16;int[] input=new int[256];int base=r.nextInt(max+1),span=(i%4==0?max:i%4==1?2:i%4==2?12:50)*scale;
   for(int j=0;j<input.length;j++)input[j]=clip(base+r.nextInt(span+1)-span/2,0,max);
   int beta=r.nextInt(65)*scale,tc=r.nextInt(25)*scale;int[] expected=input.clone(),actual=input.clone();
   lumaEdge(expected,origin,stride,along,beta,tc,max);method.invoke(null,actual,origin,stride,along,beta,tc,max);
   if(!Arrays.equals(expected,actual))throw new AssertionError("deblock sample "+depth+"/"+vertical+"/"+i);
   if(!Arrays.equals(input,actual)){changed++;if(i%4==1)strongLikely++;}tried++;samples+=actual.length;
  }
  if(changed<1000||strongLikely<500)throw new AssertionError("filter coverage");
  System.out.println("PASS R157: "+tried+" exact allocation-free luma edge comparisons; "+changed+" changed edges, "+samples+" checked Main/Main10 samples and both orientations.");
 }
}
