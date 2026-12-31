/* Portable original R175 OriginalHevcMotion.Plane arithmetic; no parser or player. */
#include "elite_original_motion.h"
#include <limits.h>
#include <string.h>

#define MAX_BLOCK 4096
static const int16_t L[4][8]={{0,0,0,64,0,0,0,0},{-1,4,-10,58,17,-5,1,0},{-1,4,-11,40,40,-11,4,-1},{0,1,-5,17,58,-10,4,-1}};
static const int16_t C[8][4]={{0,64,0,0},{-2,58,10,-2},{-4,54,16,-2},{-6,46,28,-4},{-4,36,36,-4},{-4,28,46,-6},{-2,16,54,-4},{-2,10,58,-2}};

/* Java floor division and arithmetic right shift without implementation-defined
   signed shifts or left-shifting negative signed values. Ranges below are
   bounded by 10-bit samples, 8 taps, and signed 8-bit-domain weights/offsets. */
static int32_t div_floor(int32_t v,int32_t d) {
 int32_t q=v/d;return q-((v%d)<0?1:0);
}
static unsigned mod_floor(int32_t v,int32_t d) {
 int32_t r=v%d;return (unsigned)(r<0?r+d:r);
}
static int64_t shift_floor(int64_t v,unsigned s) {
 int64_t d=INT64_C(1)<<s,q=v/d;return q-((v%d)<0?1:0);
}
static uint16_t clip(int64_t v,uint32_t d) {
 int64_t max=(INT64_C(1)<<d)-1;return (uint16_t)(v<0?0:v>max?max:v);
}
static const int16_t *tap(unsigned phase,uint32_t chroma) {return chroma?C[phase]:L[phase];}
static uint16_t at(const elite_motion_plane *p,int64_t x,int64_t y) {
 int64_t xx=x<0?0:x>=(int64_t)p->width?(int64_t)p->width-1:x;
 int64_t yy=y<0?0:y>=(int64_t)p->height?(int64_t)p->height-1:y;
 return p->samples[(size_t)yy*(size_t)p->width+(size_t)xx];
}
static int32_t horizontal(const elite_motion_plane *p,int64_t x,int64_t y,const int16_t *t,int n,int off) {
 int32_t v=0;
 for(int k=0;k<n;k++)v+=(int32_t)t[k]*(int32_t)at(p,x+k-off,y);
 return v;
}
static int32_t vertical(const elite_motion_plane *p,int64_t x,int64_t y,const int16_t *t,int n,int off) {
 int32_t v=0;
 for(int k=0;k<n;k++)v+=(int32_t)t[k]*(int32_t)at(p,x,y+k-off);
 return v;
}
static int32_t validate_plane(const elite_motion_plane *p) {
 if(!p||!p->samples||!p->width||!p->height||(p->depth!=8&&p->depth!=10))return ELITE_MOTION_INVALID_ARGUMENT;
 uint64_t count=(uint64_t)p->width*p->height;
 if(count>(uint64_t)INT32_MAX||p->sample_count!=(size_t)count)return ELITE_MOTION_INVALID_ARGUMENT;
 uint16_t max=(uint16_t)((1U<<p->depth)-1);
 for(size_t i=0;i<p->sample_count;i++)if(p->samples[i]>max)return ELITE_MOTION_SAMPLE_RANGE;
 return ELITE_MOTION_OK;
}
static int32_t validate(const elite_motion_plane *p,uint32_t w,uint32_t h,uint32_t c,uint16_t *out,size_t count) {
 if(!out||!w||!h||w>64||h>64||c>1||count!=(size_t)w*h)return ELITE_MOTION_INVALID_ARGUMENT;
 return validate_plane(p);
}
static int inside(const elite_motion_plane *p,int64_t sx,int64_t sy,uint32_t w,uint32_t h) {
 return sx>=0&&sy>=0&&sx+(int64_t)w<=(int64_t)p->width&&sy+(int64_t)h<=(int64_t)p->height;
}
/* Numerators at scale 2^(20-depth), exact original transposed/separable reuse. */
static void numerators(const elite_motion_plane *p,int32_t x,int32_t y,int32_t ax,int32_t ay,uint32_t w,uint32_t h,uint32_t chroma,int32_t *out) {
 int scale=chroma?8:4, off=chroma?1:3, n=chroma?4:8;
 int64_t sx=(int64_t)x+div_floor(ax,scale),sy=(int64_t)y+div_floor(ay,scale);
 unsigned fx=mod_floor(ax,scale),fy=mod_floor(ay,scale),shift=p->depth-8;
 if(fx==0&&fy==0) {
  int32_t factor=(int32_t)(1U<<(20-p->depth));
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)out[j*w+i]=(int32_t)at(p,sx+i,sy+j)*factor;
  return;
 }
 if(fy==0) {
  const int16_t *t=tap(fx,chroma);
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)out[j*w+i]=(int32_t)(shift_floor(horizontal(p,sx+i,sy+j,t,n,off),shift)*64);
  return;
 }
 if(fx==0) {
  const int16_t *t=tap(fy,chroma);
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)out[j*w+i]=(int32_t)(shift_floor(vertical(p,sx+i,sy+j,t,n,off),shift)*64);
  return;
 }
 const int16_t *hc=tap(fx,chroma),*vc=tap(fy,chroma);
 int32_t rows[64*(64+7)];
 for(uint32_t j=0;j<h+(uint32_t)n-1;j++)for(uint32_t i=0;i<w;i++)rows[j*w+i]=(int32_t)shift_floor(horizontal(p,sx+i,sy+j-off,hc,n,off),shift);
 for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++){
  int32_t v=0;
  for(int k=0;k<n;k++)v+=(int32_t)vc[k]*rows[(j+(uint32_t)k)*w+i];
  out[j*w+i]=v;
 }
}
int32_t elite_hevc_motion_predict(const elite_motion_plane *a,int32_t x,int32_t y,int32_t ax,int32_t ay,
 uint32_t w,uint32_t h,uint32_t chroma,uint16_t *out,size_t count) {
 int32_t st=validate(a,w,h,chroma,out,count);if(st!=ELITE_MOTION_OK)return st;
 uint16_t result[MAX_BLOCK];int scale=chroma?8:4,off=chroma?1:3,n=chroma?4:8;
 unsigned shift=20-a->depth,fx=mod_floor(ax,scale),fy=mod_floor(ay,scale);
 int64_t sx=(int64_t)x+div_floor(ax,scale),sy=(int64_t)y+div_floor(ay,scale);
 if(fx==0&&fy==0) {
  if(inside(a,sx,sy,w,h))for(uint32_t j=0;j<h;j++)memcpy(result+j*w,a->samples+((size_t)sy+j)*a->width+(size_t)sx,(size_t)w*sizeof(uint16_t));
  else for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)result[j*w+i]=at(a,sx+i,sy+j);
 } else if(fy==0) {
  const int16_t *t=tap(fx,chroma);
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)result[j*w+i]=clip(shift_floor((int64_t)horizontal(a,sx+i,sy+j,t,n,off)+32,6),a->depth);
 } else if(fx==0) {
  const int16_t *t=tap(fy,chroma);
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++)result[j*w+i]=clip(shift_floor((int64_t)vertical(a,sx+i,sy+j,t,n,off)+32,6),a->depth);
 } else {
  int32_t filtered[MAX_BLOCK];numerators(a,x,y,ax,ay,w,h,chroma,filtered);
  int64_t round=INT64_C(1)<<(shift-1);
  for(size_t i=0;i<count;i++)result[i]=clip(shift_floor((int64_t)filtered[i]+round,shift),a->depth);
 }
 memcpy(out,result,count*sizeof(uint16_t));return ELITE_MOTION_OK;
}
int32_t elite_hevc_motion_bipredict(const elite_motion_plane *a,const elite_motion_plane *b,int32_t x,int32_t y,int32_t ax,int32_t ay,int32_t bx,int32_t by,
 uint32_t w,uint32_t h,uint32_t chroma,uint16_t *out,size_t count) {
 int32_t st=validate(a,w,h,chroma,out,count);if(st!=ELITE_MOTION_OK)return st;
 st=validate_plane(b);if(st!=ELITE_MOTION_OK)return st;
 if(a->depth!=b->depth)return ELITE_MOTION_INVALID_ARGUMENT;
 uint16_t result[MAX_BLOCK];int scale=chroma?8:4;unsigned shift=15-a->depth;
 if(mod_floor(ax,scale)==0&&mod_floor(ay,scale)==0&&mod_floor(bx,scale)==0&&mod_floor(by,scale)==0) {
  int64_t sx=(int64_t)x+ax/scale,sy=(int64_t)y+ay/scale,tx=(int64_t)x+bx/scale,ty=(int64_t)y+by/scale;
  int full=inside(a,sx,sy,w,h)&&inside(b,tx,ty,w,h);
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++){
   uint32_t av=full?a->samples[((size_t)sy+j)*a->width+(size_t)sx+i]:at(a,sx+i,sy+j);
   uint32_t bv=full?b->samples[((size_t)ty+j)*b->width+(size_t)tx+i]:at(b,tx+i,ty+j);
   result[j*w+i]=(uint16_t)((av+bv+1)>>1);
  }
 }else{
  int32_t an[MAX_BLOCK],bn[MAX_BLOCK];numerators(a,x,y,ax,ay,w,h,chroma,an);numerators(b,x,y,bx,by,w,h,chroma,bn);
  int64_t round=INT64_C(1)<<(shift-1);
  for(size_t i=0;i<count;i++)result[i]=clip(shift_floor(shift_floor(an[i],6)+shift_floor(bn[i],6)+round,shift),a->depth);
 }
 memcpy(out,result,count*sizeof(uint16_t));return ELITE_MOTION_OK;
}
static int valid_weight(uint32_t denom,int32_t weight,int32_t offset) {
 if(denom>7)return 0;
 int32_t d=(int32_t)(1U<<denom);
 return weight>=d-128&&weight<=d+127&&offset>=-128&&offset<=127;
}
int32_t elite_hevc_motion_weighted(const elite_motion_plane *a,const elite_motion_plane *b,int32_t x,int32_t y,int32_t ax,int32_t ay,int32_t bx,int32_t by,
 uint32_t w,uint32_t h,uint32_t chroma,uint32_t denom,int32_t wa,int32_t oa,int32_t wb,int32_t ob,uint16_t *out,size_t count) {
 int32_t st=validate(a,w,h,chroma,out,count);if(st!=ELITE_MOTION_OK)return st;
 if(b){st=validate_plane(b);if(st!=ELITE_MOTION_OK)return st;if(a->depth!=b->depth||a->width!=b->width||a->height!=b->height)return ELITE_MOTION_INVALID_ARGUMENT;}
 if(!valid_weight(denom,wa,oa)||(b&&!valid_weight(denom,wb,ob)))return ELITE_MOTION_WEIGHT_RANGE;
 uint16_t result[MAX_BLOCK];int scale=chroma?8:4;unsigned shift=14-a->depth+denom+(b?1U:0U);
 int64_t offsetA=(int64_t)oa*(INT64_C(1)<<(a->depth-8));
 int64_t offsetB=b?(int64_t)ob*(INT64_C(1)<<(a->depth-8)):0,round=INT64_C(1)<<(shift-1);
 if(mod_floor(ax,scale)==0&&mod_floor(ay,scale)==0&&(!b||(mod_floor(bx,scale)==0&&mod_floor(by,scale)==0))) {
  int64_t sx=(int64_t)x+ax/scale,sy=(int64_t)y+ay/scale,tx=(int64_t)x+bx/scale,ty=(int64_t)y+by/scale;
  int64_t precision=INT64_C(1)<<(14-a->depth);
  int full=inside(a,sx,sy,w,h)&&(!b||inside(b,tx,ty,w,h));
  for(uint32_t j=0;j<h;j++)for(uint32_t i=0;i<w;i++){
   uint16_t sa=full?a->samples[((size_t)sy+j)*a->width+(size_t)sx+i]:at(a,sx+i,sy+j);
   int64_t av=(int64_t)sa*precision*wa,v;
   if(!b)v=shift_floor(av+round,shift)+offsetA;
   else {
    uint16_t sb=full?b->samples[((size_t)ty+j)*b->width+(size_t)tx+i]:at(b,tx+i,ty+j);
    v=shift_floor(av+(int64_t)sb*precision*wb+(offsetA+offsetB+1)*round,shift);
   }result[j*w+i]=clip(v,a->depth);
  }
 } else {
  int32_t an[MAX_BLOCK],bn[MAX_BLOCK];numerators(a,x,y,ax,ay,w,h,chroma,an);if(b)numerators(b,x,y,bx,by,w,h,chroma,bn);
  for(size_t i=0;i<count;i++){
   int64_t av=shift_floor(an[i],6)*wa;
   int64_t v=!b?shift_floor(av+round,shift)+offsetA:shift_floor(av+shift_floor(bn[i],6)*wb+(offsetA+offsetB+1)*round,shift);
   result[i]=clip(v,a->depth);
  }
 }
 memcpy(out,result,count*sizeof(uint16_t));return ELITE_MOTION_OK;
}
