/* Exact R175 OriginalHevcSao filter arithmetic and OriginalHevcDeblock
 * four-line luma/chroma edge arithmetic, with portable bounded C API.
 * No parsing, full deblocking map/threshold derivation, decoder or player.
 */
#include "elite_original_loopfilter.h"
#include <stdint.h>
#include <string.h>

#define MAX_PLANE UINT64_C(2100000)
#define EDGE_SAMPLES 32U
static int overlaps(const void *a,size_t an,const void *b,size_t bn){
 if(!a||!b||!an||!bn)return 0;
 uintptr_t x=(uintptr_t)a,y=(uintptr_t)b;
 return x<=y?(y-x)<an:(x-y)<bn;
}
static int32_t max_for(uint32_t depth){return (int32_t)((1U<<depth)-1);}
static int valid_depth(uint32_t depth){return depth==8||depth==10;}
static int32_t clip32(int32_t v,int32_t lo,int32_t hi){return v<lo?lo:v>hi?hi:v;}
static int32_t abs32(int32_t v){return v<0?-v:v;}
static int32_t floor_shift(int32_t v,unsigned shift){
 int32_t d=(int32_t)(1U<<shift),q=v/d;return q-((v%d)<0?1:0);
}
static int32_t signcompare(uint16_t a,uint16_t b){return (a>b)-(a<b);}
static int32_t offset(const elite_sao_params *p,unsigned index){
 switch(index){case 0:return p->offset0;case 1:return p->offset1;case 2:return p->offset2;default:return p->offset3;}
}
static int valid_param(const elite_sao_params *p,uint32_t depth){
 if(p->type==ELITE_SAO_OFF)return 1;
 if(p->type!=ELITE_SAO_BAND&&p->type!=ELITE_SAO_EDGE)return 0;
 if(p->position>(p->type==ELITE_SAO_BAND?31U:3U))return 0;
 int32_t limit=(int32_t)((1U<<(depth-5))-1);
 for(unsigned i=0;i<4;i++){
  int32_t v=offset(p,i);
  if(v< -limit||v>limit)return 0;
  if(p->type==ELITE_SAO_EDGE&&(i<2?v<0:v>0))return 0;
 }
 return 1;
}
static uint32_t filter_rect(const uint16_t *src,uint16_t *out,uint32_t w,uint32_t h,uint32_t depth,
 uint32_t x0,uint32_t y0,uint32_t x1,uint32_t y1,const elite_sao_params *p){
 if(p->type==ELITE_SAO_OFF)return 0;
 int32_t max=max_for(depth);uint32_t changed=0;
 if(p->type==ELITE_SAO_BAND){
  unsigned shift=depth-5;
  for(uint32_t y=y0;y<y1;y++)for(uint32_t x=x0;x<x1;x++){
   size_t i=(size_t)y*w+x;uint16_t v=src[i];
   unsigned band=(((unsigned)v>>shift)+32U-p->position)&31U;
   if(band<4){uint16_t value=(uint16_t)clip32((int32_t)v+offset(p,band),0,max);out[i]=value;changed+=value!=v;}
  }return changed;
 }
 int32_t dx=p->position==1?0:1,dy=p->position==0?0:p->position==3?-1:1;
 uint32_t ax=(uint32_t)abs32(dx),ay=(uint32_t)abs32(dy);
 int64_t delta=(int64_t)dy*(int64_t)w+dx;
 if(x0<ax)x0=ax;
 if(y0<ay)y0=ay;
 if(x1>w-ax)x1=w-ax;
 if(y1>h-ay)y1=h-ay;
 for(uint32_t y=y0;y<y1;y++)for(uint32_t x=x0;x<x1;x++){
  size_t i=(size_t)y*w+x;uint16_t v=src[i];
  int32_t c=signcompare(v,src[(size_t)((int64_t)i-delta)])+signcompare(v,src[(size_t)((int64_t)i+delta)]);
  if(c!=0){uint16_t value=(uint16_t)clip32((int32_t)v+offset(p,(unsigned)(c<0?c+2:c+1)),0,max);out[i]=value;changed+=value!=v;}
 }return changed;
}
static int32_t sao_common(const uint16_t *in,size_t in_count,uint16_t *out,size_t out_count,
 uint32_t w,uint32_t h,uint32_t depth,uint32_t block,const elite_sao_params *params,size_t param_count,
 uint16_t *scratch,size_t scratch_count,uint32_t *changed,int grid){
 if(!in||!out||!params||!w||!h||!valid_depth(depth))return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 uint64_t n64=(uint64_t)w*h;if(n64>MAX_PLANE)return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 size_t n=(size_t)n64,bytes=n*sizeof(uint16_t);
 if(in_count!=n||out_count!=n)return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 uint32_t cols=1,rows=1;
 if(grid){
  if(block<4||block>64||(block&(block-1))!=0)return ELITE_LOOPFILTER_INVALID_ARGUMENT;
  cols=(w-1)/block+1;rows=(h-1)/block+1;
 }
 size_t pc=(size_t)cols*rows;
 if(param_count!=pc)return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 size_t pb=pc*sizeof(elite_sao_params);
 if(overlaps(params,pb,out,bytes)||overlaps(changed,sizeof(uint32_t),out,bytes)||overlaps(changed,sizeof(uint32_t),in,bytes)||overlaps(changed,sizeof(uint32_t),params,pb))return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 int needs=overlaps(in,bytes,out,bytes);
 if(needs&&(!scratch||scratch_count!=n))return ELITE_LOOPFILTER_SCRATCH_REQUIRED;
 if(scratch){
  if(scratch_count!=n||overlaps(scratch,bytes,in,bytes)||overlaps(scratch,bytes,out,bytes)||overlaps(scratch,bytes,params,pb)||overlaps(scratch,bytes,changed,sizeof(uint32_t)))return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 }else if(scratch_count!=0)return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 int32_t max=max_for(depth);
 for(size_t i=0;i<n;i++)if((int32_t)in[i]>max)return ELITE_LOOPFILTER_SAMPLE_RANGE;
 for(size_t i=0;i<pc;i++)if(!valid_param(params+i,depth))return ELITE_LOOPFILTER_PARAMETER_RANGE;
 const uint16_t *src=in;
 if(needs){memcpy(scratch,in,bytes);src=scratch;}
 memcpy(out,src,bytes);
 uint32_t c=0;
 if(!grid)c=filter_rect(src,out,w,h,depth,0,0,w,h,params);
 else for(uint32_t cy=0;cy<rows;cy++)for(uint32_t cx=0;cx<cols;cx++){
  uint32_t x=cx*block,y=cy*block,x1=x+block,y1=y+block;
  if(x1>w)x1=w;
  if(y1>h)y1=h;
  c+=filter_rect(src,out,w,h,depth,x,y,x1,y1,params+(size_t)cy*cols+cx);
 }
 if(changed)*changed=c;
 return ELITE_LOOPFILTER_OK;
}
int32_t elite_hevc_sao_plane(const uint16_t *in,size_t ni,uint16_t *out,size_t no,uint32_t w,uint32_t h,uint32_t depth,
 const elite_sao_params *param,uint16_t *scratch,size_t scratch_count,uint32_t *changed){
 return sao_common(in,ni,out,no,w,h,depth,0,param,1,scratch,scratch_count,changed,0);
}
int32_t elite_hevc_sao_grid(const uint16_t *in,size_t ni,uint16_t *out,size_t no,uint32_t w,uint32_t h,uint32_t depth,uint32_t block,
 const elite_sao_params *params,size_t param_count,uint16_t *scratch,size_t scratch_count,uint32_t *changed){
 return sao_common(in,ni,out,no,w,h,depth,block,params,param_count,scratch,scratch_count,changed,1);
}
/* Four independent lines, packed p3..q3. Origin q0 at index 4 in each row. */
static int32_t diff_at(const int32_t *a,int p){
 return p?abs32(a[1]-2*a[2]+a[3]):abs32(a[6]-2*a[5]+a[4]);
}
static int strong_at(const int32_t *a,int32_t dpq,int32_t beta,int32_t tc){
 return 2*dpq<(beta>>2)&&abs32(a[0]-a[3])+abs32(a[4]-a[7])<(beta>>3)&&abs32(a[3]-a[4])<((5*tc+1)>>1);
}
static void luma_edge(int32_t *a,int32_t beta,int32_t tc,int32_t max){
 if(!beta||!tc)return;
 int32_t dp0=diff_at(a,1),dp3=diff_at(a+24,1),dq0=diff_at(a,0),dq3=diff_at(a+24,0);
 int32_t dp=dp0+dp3,dq=dq0+dq3;if(dp+dq>=beta)return;
 int strong=strong_at(a,dp0+dq0,beta,tc)&&strong_at(a+24,dp3+dq3,beta,tc);
 int32_t side=(beta+(beta>>1))>>3;int fp=dp<side,fq=dq<side;
 for(unsigned k=0;k<4;k++){
  int32_t *b=a+k*8,p0=b[3],p1=b[2],p2=b[1],q0=b[4],q1=b[5],q2=b[6];
  if(strong){
   int32_t p3=b[0],q3=b[7],lim=2*tc;
   b[3]=clip32((p2+2*p1+2*p0+2*q0+q1+4)>>3,p0-lim,p0+lim);
   b[2]=clip32((p2+p1+p0+q0+2)>>2,p1-lim,p1+lim);
   b[1]=clip32((2*p3+3*p2+p1+p0+q0+4)>>3,p2-lim,p2+lim);
   b[4]=clip32((p1+2*p0+2*q0+2*q1+q2+4)>>3,q0-lim,q0+lim);
   b[5]=clip32((p0+q0+q1+q2+2)>>2,q1-lim,q1+lim);
   b[6]=clip32((p0+q0+q1+3*q2+2*q3+4)>>3,q2-lim,q2+lim);
  }else{
   int32_t delta=floor_shift(9*(q0-p0)-3*(q1-p1)+8,4);
   if(abs32(delta)>=10*tc)continue;
   delta=clip32(delta,-tc,tc);b[3]=clip32(p0+delta,0,max);b[4]=clip32(q0-delta,0,max);
   int32_t half=tc>>1;
   if(fp){int32_t change=clip32(floor_shift(((p2+p0+1)>>1)-p1+delta,1),-half,half);b[2]=clip32(p1+change,0,max);}
   if(fq){int32_t change=clip32(floor_shift(((q2+q0+1)>>1)-q1-delta,1),-half,half);b[5]=clip32(q1+change,0,max);}
  }
 }
}
static void chroma_edge(int32_t *a,int32_t tc,int32_t max){
 if(!tc)return;
 for(unsigned k=0;k<4;k++){
  int32_t *b=a+k*8,p0=b[3],p1=b[2],q0=b[4],q1=b[5];
  int32_t delta=clip32(floor_shift(4*(q0-p0)+p1-q1+4,3),-tc,tc);
  b[3]=clip32(p0+delta,0,max);b[4]=clip32(q0-delta,0,max);
 }
}
static int32_t deblock_common(const uint16_t *in,size_t ni,uint16_t *out,size_t no,uint32_t depth,uint32_t beta,uint32_t tc,uint32_t *changed,int luma){
 if(!in||!out||ni!=EDGE_SAMPLES||no!=EDGE_SAMPLES||!valid_depth(depth))return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 size_t bytes=EDGE_SAMPLES*sizeof(uint16_t);
 if(overlaps(changed,sizeof(uint32_t),in,bytes)||overlaps(changed,sizeof(uint32_t),out,bytes))return ELITE_LOOPFILTER_INVALID_ARGUMENT;
 uint32_t scale=1U<<(depth-8);
 if(beta>64U*scale||tc>24U*scale)return ELITE_LOOPFILTER_PARAMETER_RANGE;
 int32_t a[EDGE_SAMPLES],max=max_for(depth);uint16_t result[EDGE_SAMPLES];uint32_t c=0;
 for(unsigned i=0;i<EDGE_SAMPLES;i++){if((int32_t)in[i]>max)return ELITE_LOOPFILTER_SAMPLE_RANGE;a[i]=in[i];}
 if(luma)luma_edge(a,(int32_t)beta,(int32_t)tc,max);else chroma_edge(a,(int32_t)tc,max);
 for(unsigned i=0;i<EDGE_SAMPLES;i++){result[i]=(uint16_t)a[i];c+=result[i]!=in[i];}
 memcpy(out,result,bytes);if(changed)*changed=c;return ELITE_LOOPFILTER_OK;
}
int32_t elite_hevc_deblock_luma_edge(const uint16_t *in,size_t ni,uint16_t *out,size_t no,uint32_t depth,uint32_t beta,uint32_t tc,uint32_t *changed){
 return deblock_common(in,ni,out,no,depth,beta,tc,changed,1);
}
int32_t elite_hevc_deblock_chroma_edge(const uint16_t *in,size_t ni,uint16_t *out,size_t no,uint32_t depth,uint32_t tc,uint32_t *changed){
 return deblock_common(in,ni,out,no,depth,0,tc,changed,0);
}
