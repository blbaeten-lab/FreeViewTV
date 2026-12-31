package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R173Test{
 public static void main(String[] args)throws Exception{
  if(OriginalHevcNativeMath.active())throw new AssertionError("native activated by default");
  if(args.length==0){System.out.println("PASS R173: original Java path remains default; native proof requires explicit isolated build.");return;}
  if(!args[0].equals("native")||!OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("native kernel self-test failed");
  Random r=new Random(4364173L);long samples=0;int cases=0;
  try{
   for(int n:new int[]{4,8,16,32})for(int d:new int[]{8,10})for(boolean dst:new boolean[]{false,true}){if(dst&&n!=4)continue;
    for(int k=0;k<320;k++){int[] c=new int[n*n];switch(k%8){case 0:break;case 1:c[0]=r.nextInt(65536)-32768;break;case 2:c[r.nextInt(c.length)]=32767;break;case 3:for(int j=0;j<8;j++)c[r.nextInt(c.length)]=r.nextInt(65536)-32768;break;case 4:Arrays.fill(c,-32768);break;case 5:Arrays.fill(c,32767);break;case 6:for(int j=0;j<c.length;j++)if(r.nextInt(8)==0)c[j]=r.nextInt(65536)-32768;break;default:for(int j=0;j<c.length;j++)c[j]=r.nextInt(65536)-32768;}
     if(!Arrays.equals(OriginalHevcReconstruction.inverseJava(c,n,d,dst),OriginalHevcReconstruction.inverse(c,n,d,dst)))throw new AssertionError("native differs "+n+"/"+d+"/"+dst+"/"+k);
     samples+=c.length;cases++;
    }
   }
   try{OriginalHevcReconstruction.inverse(new int[15],4,8,false);throw new AssertionError("bad geometry");}catch(IllegalArgumentException expected){}
   int[] bad=new int[16];bad[15]=32768;try{OriginalHevcReconstruction.inverse(bad,4,8,false);throw new AssertionError("bad coefficient");}catch(IllegalArgumentException expected){}
   System.out.println("PASS R173 native: "+cases+" scalar Java/native exact blocks, "+samples+" exact samples, both Main depths/all TU sizes/DST; malformed inputs reject.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
