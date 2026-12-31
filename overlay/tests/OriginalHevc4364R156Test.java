package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R156Test{
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static int rnd(long x,int s){return (int)Math.max(-32768,Math.min(32767,(x+(1L<<(s-1)))>>s));}
 static int[] reference(int[] c,int n,int depth,boolean dst)throws Exception{
  String field=dst?"DST":"T"+n;var f=OriginalHevcReconstruction.class.getDeclaredField(field);f.setAccessible(true);int[][] t=(int[][])f.get(null);
  int[] o=new int[n*n],a=new int[n*n];for(int y=0;y<n;y++)for(int x=0;x<n;x++){long sum=0;for(int k=0;k<n;k++)sum+=(long)t[k][y]*c[k*n+x];a[y*n+x]=rnd(sum,7);}
  for(int y=0;y<n;y++)for(int x=0;x<n;x++){long sum=0;for(int k=0;k<n;k++)sum+=(long)t[k][x]*a[y*n+k];o[y*n+x]=rnd(sum,20-depth);}return o;
 }
 public static void main(String[] args)throws Exception{
  Random rand=new Random(4364156L);long samples=0;int blocks=0;
  for(int n:new int[]{4,8,16,32})for(int depth:new int[]{8,10})for(boolean dst:new boolean[]{false,true}){
   if(dst&&n!=4)continue;
   for(int i=0;i<320;i++){int[] c=new int[n*n];switch(i%8){case 0:break;case 1:c[0]=rand.nextInt(65536)-32768;break;case 2:c[rand.nextInt(c.length)]=32767;break;case 3:for(int j=0;j<5;j++)c[rand.nextInt(c.length)]=rand.nextInt(65536)-32768;break;case 4:Arrays.fill(c,-32768);break;case 5:Arrays.fill(c,32767);break;case 6:for(int j=0;j<c.length;j++)c[j]=rand.nextInt(9)==0?rand.nextInt(65536)-32768:0;break;default:for(int j=0;j<c.length;j++)c[j]=rand.nextInt(65536)-32768;}
    check(Arrays.equals(reference(c,n,depth,dst),OriginalHevcReconstruction.inverse(c,n,depth,dst)),"scalar inverse differs "+n+"/"+depth+"/"+dst+"/"+i);samples+=c.length;blocks++;}
  }
  int[] invalid=new int[16];invalid[15]=32768;try{OriginalHevcReconstruction.inverse(invalid,4,8,false);throw new AssertionError("invalid coeff");}catch(IllegalArgumentException expected){}
  System.out.println("PASS R156: "+blocks+" deterministic zero, DC, sparse, dense and extreme blocks; "+samples+" exact scalar inverse samples across all Main/Main10 sizes and 4x4 DST.");
 }
}
