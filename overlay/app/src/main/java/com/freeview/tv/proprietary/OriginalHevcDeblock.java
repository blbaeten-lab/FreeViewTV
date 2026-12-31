package com.freeview.tv.proprietary;

/** Restricted whole-picture HEVC deblocking for flat 16x16 all-intra blocks,
 * 4:2:0 Main/Main10, no bypass or PCM. Vertical edges before horizontal.
 * Thresholds and arithmetic from ITU-T H.265 section 8.7.2.5 and Table 8-11.
 * Flat P blocks supported with one active reference and decoded motion/CBF flags; no subpartitions. */
final class OriginalHevcDeblock {
 private OriginalHevcDeblock(){}
 private static final int[] BETA={0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,6,7,8,9,10,11,12,13,14,15,16,17,18,20,22,24,26,28,30,32,34,36,38,40,42,44,46,48,50,52,54,56,58,60,62,64};
 private static final int[] TC={0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,1,1,1,1,1,2,2,2,2,3,3,3,3,4,4,4,5,5,6,6,7,8,9,10,11,13,14,16,18,20,22,24};
 private static final int[] CHROMA={29,30,31,32,33,33,34,34,35,35,36,36,37,37};
 static int clip(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
 private static int chromaQp(int q){return q<30?q:q>43?q-6:CHROMA[q-30];}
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
 private static void chromaEdge(int[] a,int origin,int stride,int along,int tc,int max){
  if(tc==0)return;
  for(int k=0;k<4;k++){int at=origin+k*along,p0=a[at-stride],p1=a[at-2*stride],q0=a[at],q1=a[at+stride];
   int delta=clip((((q0-p0)<<2)+p1-q1+4)>>3,-tc,tc);a[at-stride]=clip(p0+delta,0,max);a[at]=clip(q0-delta,0,max);}
 }
 record Cell(boolean intra,boolean lumaResidual,int mvX,int mvY){}
 private static int strength(Cell p,Cell q){
  if(p.intra||q.intra)return 2;
  if(p.lumaResidual||q.lumaResidual)return 1;
  return Math.abs((long)p.mvX-q.mvX)>=4||Math.abs((long)p.mvY-q.mvY)>=4?1:0;
 }
 /** All-intra variable CU/TU boundary map in luma 4x4 units.
  * Deblocking is only performed at aligned 8-sample luma/chroma edges.
  * Caller establishes true TU/PU boundaries, disallowing fabricated grid edges. */
 static int[][] intraMapped(int[][] source,int w,int h,int depth,int[] qps,int betaOffset,int tcOffset,int cbOffset,int crOffset,boolean[] verticalEdges,boolean[] horizontalEdges){
  return mapped(source,w,h,depth,qps,betaOffset,tcOffset,cbOffset,crOffset,verticalEdges,horizontalEdges,null);
 }
 private static int[][] mapped(int[][] source,int w,int h,int depth,int[] qps,int betaOffset,int tcOffset,int cbOffset,int crOffset,boolean[] verticalEdges,boolean[] horizontalEdges,MotionMap map){
  if(source==null||source.length!=3||w<16||h<16||w%8!=0||h%8!=0||(long)w*h>2100000||(depth!=8&&depth!=10)||qps==null||qps.length!=(w/4)*(h/4)||verticalEdges==null||horizontalEdges==null||verticalEdges.length!=qps.length||horizontalEdges.length!=qps.length||Math.abs(betaOffset)>6||Math.abs(tcOffset)>6||Math.abs(cbOffset)>12||Math.abs(crOffset)>12)throw new IllegalArgumentException("mapped deblock geometry");
  int cols=w/4,max=(1<<depth)-1,scale=1<<(depth-8);
  for(int q:qps)if(q< -6*(depth-8)||q>51)throw new IllegalArgumentException("mapped QP");
  int[][] out=new int[3][];
  for(int plane=0;plane<3;plane++){
   int subsample=plane==0?1:2,pw=w/subsample,ph=h/subsample;
   if(source[plane]==null||source[plane].length!=pw*ph)throw new IllegalArgumentException("mapped deblock plane");out[plane]=source[plane].clone();
   for(int value:out[plane])if(value<0||value>max)throw new IllegalArgumentException("deblock sample");
   for(int dir=0;dir<2;dir++){
    boolean vertical=dir==0;boolean[] edges=vertical?verticalEdges:horizontalEdges;
    for(int edge=8;edge<(vertical?pw:ph);edge+=8)for(int pos=0;pos+4<=(vertical?ph:pw);pos+=4){
     int x=vertical?edge:pos,y=vertical?pos:edge,lx=x*subsample,ly=y*subsample;
     int qi=(ly/4)*cols+lx/4,pi=vertical?qi-1:qi-cols;
     int bs=map==null?(edges[qi]?2:0):map.strength(qi,pi,vertical);
     if(bs==0||plane!=0&&bs!=2)continue;
     if(plane==0&&map!=null){if(bs==1)map.strengthOne++;else map.strengthTwo++;}
     int avg=(qps[qi]+qps[pi]+1)>>1,at=y*pw+x,stride=vertical?1:pw,along=vertical?pw:1;
     if(plane==0){int beta=BETA[clip(avg+2*betaOffset,0,51)]*scale,tc=TC[clip(avg+2*(bs-1)+2*tcOffset,0,53)]*scale;lumaEdge(out[plane],at,stride,along,beta,tc,max);}
     else{int cq=chromaQp(avg+(plane==1?cbOffset:crOffset)),tc=TC[clip(cq+2+2*tcOffset,0,53)]*scale;chromaEdge(out[plane],at,stride,along,tc,max);}
    }
   }
  }
  return out;
 }
 static final class MotionMap {
  final int w,h,cols;final boolean[] intra,assigned,residual,tuV,tuH,puV,puH;
  final int[] ref,mvx,mvy,refB,mvxB,mvyB,qps;final boolean[] bi;int strengthOne,strengthTwo;
  MotionMap(int w,int h,int qp){
   if(w<16||h<16||w%8!=0||h%8!=0||(long)w*h>2100000)throw new IllegalArgumentException("mapped P geometry");
   this.w=w;this.h=h;cols=w/4;int n=cols*(h/4);
   intra=new boolean[n];assigned=new boolean[n];residual=new boolean[n];tuV=new boolean[n];tuH=new boolean[n];puV=new boolean[n];puH=new boolean[n];
   ref=new int[n];mvx=new int[n];mvy=new int[n];refB=new int[n];mvxB=new int[n];mvyB=new int[n];bi=new boolean[n];qps=new int[n];java.util.Arrays.fill(qps,qp);
  }
  void boundary(int x,int y,int width,int height,boolean[] v,boolean[] hmap){
   if(x>0)for(int j=y;j<y+height;j+=4)v[(j/4)*cols+x/4]=true;
   if(y>0)for(int i=x;i<x+width;i+=4)hmap[(y/4)*cols+i/4]=true;
  }
  void prediction(int x,int y,int width,int height,boolean isIntra,int reference,int mx,int my){
   predictionBi(x,y,width,height,isIntra,reference,mx,my,false,0,0,0);
  }
  void predictionBi(int x,int y,int width,int height,boolean isIntra,int reference,int mx,int my,boolean second,int other,int ox,int oy){
   if(x<0||y<0||width<4||height<4||x+width>w||y+height>h||(x|y|width|height)%4!=0)throw new IllegalArgumentException("prediction geometry");
   boundary(x,y,width,height,puV,puH);
   for(int j=y/4;j<(y+height)/4;j++)for(int i=x/4;i<(x+width)/4;i++){
    int k=j*cols+i;if(assigned[k])throw new IllegalArgumentException("overlapping P prediction");assigned[k]=true;intra[k]=isIntra;ref[k]=reference;mvx[k]=mx;mvy[k]=my;bi[k]=second;refB[k]=other;mvxB[k]=ox;mvyB[k]=oy;
   }
  }
  void quantization(int x,int y,int width,int height,int qp){
   if(x<0||y<0||width<4||height<4||x+width>w||y+height>h||(x|y|width|height)%4!=0||qp< -12||qp>51)throw new IllegalArgumentException("QP map bounds");
   for(int j=y/4;j<(y+height)/4;j++)java.util.Arrays.fill(qps,j*cols+x/4,j*cols+(x+width)/4,qp);
  }
  void transform(int x,int y,int size,boolean luma){
   boundary(x,y,size,size,tuV,tuH);
   if(luma)for(int j=y/4;j<(y+size)/4;j++)for(int i=x/4;i<(x+size)/4;i++)residual[j*cols+i]=true;
  }
  int strength(int q,int p,boolean v){
   boolean tu=(v?tuV:tuH)[q],pu=(v?puV:puH)[q];
   if(!tu&&!pu)return 0;
   if(intra[q]||intra[p])return 2;
   if(tu&&(residual[q]||residual[p]))return 1;
   if(!pu)return 0;
   if(bi[p]!=bi[q])return 1;
   boolean direct=match(ref[p],mvx[p],mvy[p],ref[q],mvx[q],mvy[q]);
   if(!bi[p])return direct?0:1;
   direct=direct&&match(refB[p],mvxB[p],mvyB[p],refB[q],mvxB[q],mvyB[q]);
   boolean swap=match(ref[p],mvx[p],mvy[p],refB[q],mvxB[q],mvyB[q])&&match(refB[p],mvxB[p],mvyB[p],ref[q],mvx[q],mvy[q]);
   return direct||swap?0:1;
  }
  private static boolean match(int ar,int ax,int ay,int br,int bx,int by){return ar==br&&Math.abs((long)ax-bx)<4&&Math.abs((long)ay-by)<4;}
  int[][] filter(int[][] picture,int depth,int beta,int tc,int cb,int cr){
   for(boolean a:assigned)if(!a)throw new IllegalArgumentException("incomplete P prediction map");strengthOne=strengthTwo=0;
   return mapped(picture,w,h,depth,qps,beta,tc,cb,cr,tuV,tuH,this);
  }
 }
 static int[][] intra16(int[][] source,int w,int h,int depth,int[] qps,int betaOffset,int tcOffset,int cbOffset,int crOffset){
  return flat16(source,w,h,depth,qps,betaOffset,tcOffset,cbOffset,crOffset,null);
 }
 static int[][] flat16(int[][] source,int w,int h,int depth,int[] qps,int betaOffset,int tcOffset,int cbOffset,int crOffset,Cell[] cells){
  if(source==null||source.length!=3||w<16||h<16||w%16!=0||h%16!=0||(long)w*h>2100000||(depth!=8&&depth!=10)||qps==null||qps.length!=(w/16)*(h/16)||Math.abs(betaOffset)>6||Math.abs(tcOffset)>6||Math.abs(cbOffset)>12||Math.abs(crOffset)>12)throw new IllegalArgumentException("deblock geometry");
  int cols=w/16,scale=1<<(depth-8),max=(1<<depth)-1;
  if(cells!=null){if(cells.length!=qps.length)throw new IllegalArgumentException("deblock cells");for(Cell cell:cells)if(cell==null)throw new IllegalArgumentException("missing deblock cell");}
  for(int qp:qps)if(qp< -6*(depth-8)||qp>51)throw new IllegalArgumentException("deblock QP");
  int[][] out=new int[3][];
  for(int p=0;p<3;p++){int s=p==0?1:2,pw=w/s,ph=h/s,block=16/s;if(source[p]==null||source[p].length!=pw*ph)throw new IllegalArgumentException("deblock plane");out[p]=source[p].clone();for(int value:out[p])if(value<0||value>max)throw new IllegalArgumentException("deblock sample");
   for(int direction=0;direction<2;direction++){
    boolean vertical=direction==0;
    for(int edge=block;edge<(vertical?pw:ph);edge+=block)for(int pos=0;pos<(vertical?ph:pw);pos+=4){
     int x=vertical?edge:pos,y=vertical?pos:edge,c=x/block,r=y/block;
     int qi=r*cols+c,pi=vertical?r*cols+c-1:(r-1)*cols+c;
     int bs=cells==null?2:strength(cells[pi],cells[qi]);if(bs==0||p!=0&&bs!=2)continue;
     int q=qps[qi],prev=qps[pi],avg=(q+prev+1)>>1;
     int at=y*pw+x,stride=vertical?1:pw,along=vertical?pw:1;
     if(p==0){int beta=BETA[clip(avg+2*betaOffset,0,51)]*scale,tc=TC[clip(avg+2*(bs-1)+2*tcOffset,0,53)]*scale;lumaEdge(out[p],at,stride,along,beta,tc,max);}
     else{int cq=chromaQp(avg+(p==1?cbOffset:crOffset)),tc=TC[clip(cq+2+2*tcOffset,0,53)]*scale;chromaEdge(out[p],at,stride,along,tc,max);}
    }
   }
  }
  return out;
 }
}
