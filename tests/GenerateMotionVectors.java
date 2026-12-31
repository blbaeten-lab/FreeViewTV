package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Exact unchanged R175 OriginalHevcMotion is oracle; synthetic integer planes only. */
public final class GenerateMotionVectors {
 static final int RECORDS=80064;
 static final int[] WIDTH={21,21,1,23,73,73},HEIGHT={19,19,1,17,71,71};
 final OriginalHevcMotion.Plane[] planes=new OriginalHevcMotion.Plane[12];
 int records=0;long samples=0;
 static int clampDepth(int v,int d){return v&((1<<d)-1);}
 static int coord(int k,int axis){switch(Math.floorMod(k+axis,12)){case 0:return Integer.MIN_VALUE;case 1:return Integer.MAX_VALUE;case 2:return -17;case 3:return 24;case 4:return 0;default:return 5+Math.floorMod(k,5);}}
 static int motion(int phase,int scale,int k){switch(Math.floorMod(k,12)){case 0:return Integer.MIN_VALUE+phase;case 1:return Integer.MAX_VALUE-Math.floorMod(Integer.MAX_VALUE-phase,scale);case 2:return -8*scale+phase;case 3:return 8*scale+phase;case 4:return -scale+phase;default:return phase;}}
 static int weight(int denom,int k){int unit=1<<denom;switch(Math.floorMod(k,6)){case 0:return unit-128;case 1:return unit+127;case 2:return 0;case 3:return unit;case 4:return unit-37;default:return unit+53;}}
 static int offset(int k){switch(Math.floorMod(k,6)){case 0:return -128;case 1:return 127;case 2:return 0;case 3:return -1;case 4:return 1;default:return 57;}}
 void makePlanes(DataOutputStream out)throws IOException{
  out.writeInt(planes.length);Random random=new Random(4364175002L);
  for(int di=0;di<2;di++)for(int p=0;p<6;p++){
   int depth=8+2*di,w=WIDTH[p],h=HEIGHT[p],max=(1<<depth)-1;int[] v=new int[w*h];
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){int k=j*w+i;switch(p){case 0:case 4:v[k]=random.nextInt(max+1);break;case 1:v[k]=clampDepth(i*53+j*29+(i*j*7),depth);break;case 2:v[k]=di==0?max:0;break;case 3:v[k]=clampDepth(i*23+j*71,depth);break;default:v[k]=((i+j)&1)==0?max:0;}}
   planes[di*6+p]=new OriginalHevcMotion.Plane(v,w,h,depth);
   out.writeInt(depth);out.writeInt(w);out.writeInt(h);out.writeInt(v.length);for(int s:v)out.writeShort(s);
  }
 }
 void emit(DataOutputStream out,int op,int chroma,int a,int b,int w,int h,int denom,int x,int y,int ax,int ay,int bx,int by,int wa,int oa,int wb,int ob)throws IOException{
  boolean c=chroma==1;OriginalHevcMotion.Plane pa=planes[a],pb=b==255?null:planes[b];
  int[] ref;
  if(op==0)ref=pa.predict(x,y,ax,ay,w,h,c);
  else if(op==1)ref=pa.bipredict(pb,x,y,ax,ay,bx,by,w,h,c);
  else ref=pa.weighted(pb,x,y,ax,ay,bx,by,w,h,c,denom,wa,oa,wb,ob);
  if(ref.length!=w*h)throw new AssertionError("length");
  out.writeByte(op);out.writeByte(chroma);out.writeByte(a);out.writeByte(b);out.writeByte(w);out.writeByte(h);out.writeByte(denom);out.writeByte(0);
  for(int n:new int[]{x,y,ax,ay,bx,by,wa,oa,wb,ob})out.writeInt(n);
  out.writeInt(ref.length);for(int n:ref){if(n<0||n>1023)throw new AssertionError("range");out.writeShort(n);}
  records++;samples+=ref.length;
 }
 void run(Path target)throws IOException{
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(target)))){
   out.write(new byte[]{'E','L','M','2'});makePlanes(out);out.writeInt(RECORDS);
   for(int di=0;di<2;di++)for(int c=0;c<2;c++){
    int p=di*6,scale=c==0?4:8,phases=scale*scale;
    // Every unweighted single-reference phase twice, one interior, one signed/edge.
    for(int a=0;a<phases;a++)for(int variant=0;variant<2;variant++){
     int fx=a%scale,fy=a/scale,k=a*7+di*11+c*17;
     int w=1+(a%8),h=1+((a/3)%7);
     emit(out,0,c,p,255,w,h,0,variant==0?5:coord(k,0),variant==0?4:coord(k,3),variant==0?fx:motion(fx,scale,k),variant==0?fy:motion(fy,scale,k+3),0,0,0,0,0,0);
    }
    // Every paired-reference phase combination, including different plane geometry.
    for(int a=0;a<phases;a++)for(int b=0;b<phases;b++){
     int k=a*phases+b+di*7+c*13;
     emit(out,1,c,p,p+(k%4==0?3:1),1+k%3,1+(k/3)%3,0,coord(k,0),coord(k,3),motion(a%scale,scale,k),motion(a/scale,scale,k+1),motion(b%scale,scale,k+2),motion(b/scale,scale,k+3),0,0,0,0);
    }
    // Every single phase/denominator with signed weights and final offset limits.
    for(int d=0;d<8;d++)for(int a=0;a<phases;a++){
     int k=a+d*phases+di*5+c*9;
     emit(out,2,c,p+(k%7==0?2:0),255,1+k%4,1+(k/4)%4,d,coord(k,0),coord(k,3),motion(a%scale,scale,k),motion(a/scale,scale,k+2),Integer.MIN_VALUE,Integer.MAX_VALUE,weight(d,k),offset(k),Integer.MIN_VALUE,Integer.MAX_VALUE);
    }
    // Full Cartesian phase pairs and denominator 0..7, both depths.
    for(int d=0;d<8;d++)for(int a=0;a<phases;a++)for(int b=0;b<phases;b++){
     int k=a*phases+b+d*7+di*3+c*5;
     emit(out,3,c,p,p+1,1+k%2,1+(k/2)%2,d,coord(k,0),coord(k,3),motion(a%scale,scale,k),motion(a/scale,scale,k+1),motion(b%scale,scale,k+2),motion(b/scale,scale,k+3),weight(d,k),offset(k),weight(d,k+3),offset(k+4));
    }
    // Wider and non-square blocks, including 64x64, interior fast path,
    // phase-rich two-axis filtering, corner/edge extension and extreme signed MVs.
    for(int op=0;op<4;op++)for(int k=0;k<8;k++){
     int[] widths={64,64,1,17,64,7,32,63},heights={64,1,64,63,64,19,32,2};
     int d=k,ax=k==0?0:motion((k*3)%scale,scale,k),ay=k==0?0:motion((k*5)%scale,scale,k+2);
     int bx=k==0?0:motion((k*7)%scale,scale,k+4),by=k==0?0:motion((k*11)%scale,scale,k+6);
     emit(out,op,c,p+4,(op==0||op==2)?255:p+5,widths[k],heights[k],op>=2?d:0,k==0?2:coord(k,0),k==0?2:coord(k,3),ax,ay,bx,by,op>=2?weight(d,k):0,op>=2?offset(k):0,op>=2?weight(d,k+2):0,op>=2?offset(k+4):0);
    }
   }
  }
  if(records!=RECORDS)throw new AssertionError("records "+records);
  System.out.println("PASS unchanged original Java motion oracle: "+records+" blocks, "+samples+" exact samples. Synthetic integer reference planes only.");
 }
 public static void main(String[] args)throws Exception{if(args.length!=1)throw new IllegalArgumentException("fixture path");new GenerateMotionVectors().run(Path.of(args[0]));}
}
