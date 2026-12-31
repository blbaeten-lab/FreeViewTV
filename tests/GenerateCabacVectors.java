package com.freeview.tv.proprietary;
import java.io.*;
import java.lang.reflect.Field;
import java.util.Random;
public final class GenerateCabacVectors {
 static final Field range=field("range"),offset=field("offset"),ended=field("ended"),failed=field("failed");
 static Field field(String n){try{Field f=OriginalAvcCabacCore.class.getDeclaredField(n);f.setAccessible(true);return f;}catch(Exception e){throw new AssertionError(e);}}
 static int metric(Field f,Object core)throws Exception {return f.getType()==boolean.class?(f.getBoolean(core)?1:0):f.getInt(core);}
 static int sequences,ops,lps,mps,closed,trunc,term;
 static void write(DataOutput out,int... a)throws IOException{for(int i:a)out.writeInt(i);}
 static void sequence(DataOutput out,byte[] p,int state,int polarity,int[] operations)throws Exception{
  sequences++;write(out,p.length);out.write(p);write(out,state,polarity);
  OriginalAvcCabacCore core;
  try{core=new OriginalAvcCabacCore(p);}catch(IOException e){write(out,p.length<2?-1:-4,0);return;}
  write(out,0,operations.length);
  OriginalAvcCabacCore.Context c=new OriginalAvcCabacCore.Context(state,polarity);
  for(int op:operations){
   int result=-99,code=0,prior=c.mps();
   try {result=op==0?core.decision(c):op==1?core.bypass():core.terminate();}
   catch(IOException e){code=e.getMessage().contains("closed")?-3:-2;}
   ops++;if(code==-3)closed++;if(code==-2)trunc++;
   if(code==0&&op==0){if(result==prior)mps++;else lps++;}
   if(code==0&&op==2&&result==1)term++;
   write(out,op,code,result,core.bitsRead(),metric(range,core),metric(offset,core),metric(ended,core),metric(failed,core),c.state(),c.mps());
  }
 }
 public static void main(String[] args)throws Exception{
  Random random=new Random(1750612L);
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
   write(out,0x454c4331,66562);
   for(int state=0;state<64;state++)for(int m=0;m<2;m++)for(int o=0;o<512;o++){
    byte[] p={(byte)(o>>1),(byte)((o&1)<<7|random.nextInt(128)),(byte)random.nextInt(256)};
    sequence(out,p,state,m,new int[]{0,1,0,2,0,1,2});
   }
   for(int i=0;i<1024;i++){byte[] p=new byte[2+i%67];random.nextBytes(p);p[0]&=0x7f;int[] operations=new int[128];for(int j=0;j<operations.length;j++)operations[j]=j%31==30?2:random.nextInt(2);sequence(out,p,i%64,i%2,operations);}
   sequence(out,new byte[0],0,0,new int[]{0});sequence(out,new byte[1],0,0,new int[]{0}); 
   int[] qps={Integer.MIN_VALUE,-12,-1,0,1,15,16,26,50,51,52,99,Integer.MAX_VALUE};
   int count=0;write(out,256*256*qps.length);
   for(int m=-128;m<=127;m++)for(int n=-128;n<=127;n++)for(int qp:qps){OriginalAvcCabacCore.Context c=OriginalAvcCabacCore.Context.initialize(m,n,qp);write(out,m,n,qp,c.state(),c.mps());count++;}
   if(sequences!=66562)throw new AssertionError("sequence count");
   System.out.printf("sequences=%d operations=%d mps=%d lps=%d term=%d truncation=%d closed=%d mn=%d%n",sequences,ops,mps,lps,term,trunc,closed,count);
  }
 }
}
