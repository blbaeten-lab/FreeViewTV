package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R142Test{
 static final int[][] L={{0,0,0,64,0,0,0,0},{-1,4,-10,58,17,-5,1,0},{-1,4,-11,40,40,-11,4,-1},{0,1,-5,17,58,-10,4,-1}};
 static final int[][] C={{0,64,0,0},{-2,58,10,-2},{-4,54,16,-2},{-6,46,28,-4},{-4,36,36,-4},{-4,28,46,-6},{-2,16,54,-4},{-2,10,58,-2}};
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int at(int[] p,int w,int h,long x,long y){return p[(int)Math.max(0,Math.min(h-1L,y))*w+(int)Math.max(0,Math.min(w-1L,x))];}
 static int horiz(int[] p,int w,int h,long x,long y,int[] t,int off){int v=0;for(int k=0;k<t.length;k++)v+=t[k]*at(p,w,h,x+k-off,y);return v;}
 static int vert(int[] p,int w,int h,long x,long y,int[] t,int off){int v=0;for(int k=0;k<t.length;k++)v+=t[k]*at(p,w,h,x,y+k-off);return v;}
 static int num(int[] p,int w,int h,long qx,long qy,int depth,boolean c){
  int s=c?8:4,off=c?1:3;int[][] taps=c?C:L;long x=Math.floorDiv(qx,s),y=Math.floorDiv(qy,s);int fx=Math.floorMod(qx,s),fy=Math.floorMod(qy,s),shift=depth-8;
  if(fx==0&&fy==0)return at(p,w,h,x,y)<<(20-depth);
  if(fy==0)return (horiz(p,w,h,x,y,taps[fx],off)>>shift)<<6;
  if(fx==0)return (vert(p,w,h,x,y,taps[fy],off)>>shift)<<6;
  int result=0;for(int k=0;k<taps[fy].length;k++)result+=taps[fy][k]*(horiz(p,w,h,x,y+k-off,taps[fx],off)>>shift);return result;
 }
 static int clip(long v,int depth){return (int)Math.max(0,Math.min((1<<depth)-1,v));}
 static int uni(int[] p,int w,int h,long qx,long qy,int depth,boolean c){
  int s=c?8:4,off=c?1:3,fx=Math.floorMod(qx,s),fy=Math.floorMod(qy,s);int[][] t=c?C:L;long x=Math.floorDiv(qx,s),y=Math.floorDiv(qy,s);
  if(fy==0&&fx!=0)return clip((horiz(p,w,h,x,y,t[fx],off)+32)>>6,depth);
  if(fx==0&&fy!=0)return clip((vert(p,w,h,x,y,t[fy],off)+32)>>6,depth);
  int shift=20-depth;return clip((num(p,w,h,qx,qy,depth,c)+(1<<(shift-1)))>>shift,depth);
 }
 static int v(int[] a,int[] b,int w,int h,long qx,long qy,int ax,int ay,int bx,int by,int depth,boolean c,int denom,int wa,int oa,int wb,int ob,boolean bi){
  long an=(num(a,w,h,qx+ax,qy+ay,depth,c)>>6)*(long)wa;
  int shift=14-depth+denom+(bi?1:0);long round=1L<<(shift-1),offa=(long)oa<<(depth-8),offb=(long)ob<<(depth-8);
  return clip(bi?(an+(num(b,w,h,qx+bx,qy+by,depth,c)>>6)*(long)wb+(offa+offb+1)*round)>>shift:((an+round)>>shift)+offa,depth);
 }
 public static void main(String[] args){
  Random r=new Random(4364142L);int count=0;for(int d:new int[]{8,10}){int w=29,h=31;int[] a=new int[w*h],b=new int[w*h];for(int i=0;i<a.length;i++){a[i]=r.nextInt(1<<d);b[i]=r.nextInt(1<<d);}var p=new OriginalHevcMotion.Plane(a,w,h,d);var q=new OriginalHevcMotion.Plane(b,w,h,d);
   for(boolean c:new boolean[]{false,true}){int s=c?8:4;for(int fx=0;fx<s;fx++)for(int fy=0;fy<s;fy++)for(int n=0;n<5;n++){
    int x=n==0?Integer.MIN_VALUE:n==1?Integer.MAX_VALUE:r.nextInt(37)-5,y=n==0?Integer.MAX_VALUE:n==1?Integer.MIN_VALUE:r.nextInt(40)-5,bw=1+r.nextInt(16),bh=1+r.nextInt(16);
    int ax=n==4?Integer.MIN_VALUE+fx:(r.nextInt(11)-5)*s+fx,ay=n==3?Integer.MAX_VALUE-(s-1)+fy:(r.nextInt(11)-5)*s+fy,bx=(r.nextInt(11)-5)*s+r.nextInt(s),by=(r.nextInt(11)-5)*s+r.nextInt(s);
    int denom=r.nextInt(8),wa=(1<<denom)+r.nextInt(256)-128,wb=(1<<denom)+r.nextInt(256)-128,oa=r.nextInt(256)-128,ob=r.nextInt(256)-128;
    int[] u=p.predict(x,y,ax,ay,bw,bh,c),bi=p.bipredict(q,x,y,ax,ay,bx,by,bw,bh,c),wu=p.weighted(null,x,y,ax,ay,bx,by,bw,bh,c,denom,wa,oa,wb,ob),wboth=p.weighted(q,x,y,ax,ay,bx,by,bw,bh,c,denom,wa,oa,wb,ob);
    for(int j=0;j<bh;j++)for(int i=0;i<bw;i++){long qx=((long)x+i)*s,qy=((long)y+j)*s;int k=j*bw+i,shift=15-d;
     check(u[k]==uni(a,w,h,qx+ax,qy+ay,d,c),"independent fractional uni");
     int an=num(a,w,h,qx+ax,qy+ay,d,c)>>6,bn=num(b,w,h,qx+bx,qy+by,d,c)>>6;
     check(bi[k]==clip((an+bn+(1<<(shift-1)))>>shift,d),"independent fractional bi");
     check(wu[k]==v(a,b,w,h,qx,qy,ax,ay,bx,by,d,c,denom,wa,oa,wb,ob,false),"independent fractional weighted uni");
     check(wboth[k]==v(a,b,w,h,qx,qy,ax,ay,bx,by,d,c,denom,wa,oa,wb,ob,true),"independent fractional weighted bi");count+=4;}
   }}
  }
  System.out.println("PASS R142: "+count+" independent fractional/interpolation/weighted/bi scalar comparisons across all phases, Main/Main10 luma/chroma and extreme coordinates; separable block reuse remains exact.");
 }
}
