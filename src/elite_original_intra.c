/* Original R175 HEVC intra reference collection and prediction mathematics.
   Bounded C API; no decoder, residual reconstruction or OS integration. */
#include "elite_original_intra.h"
#include <string.h>

#define MAX_REF 65U
#define MAX_BLOCK 1024U
#define MAX_RING 129U
static const int32_t angles[9]={0,2,5,9,13,17,21,26,32};
static const int32_t inverse_angles[9]={0,4096,1638,910,630,482,390,315,256};

static int valid(uint32_t n,uint32_t d){
 return (n==4||n==8||n==16||n==32)&&(d==8||d==10);
}
static int32_t max_for(uint32_t d){return (int32_t)((1U<<d)-1);}
static int32_t abs32(int32_t v){return v<0?-v:v;}
static int32_t floor_shift(int32_t v,unsigned s){int32_t d=(int32_t)(1U<<s),q=v/d;return q-((v%d)<0?1:0);}
static uint16_t clip(int32_t v,int32_t hi){return (uint16_t)(v<0?0:v>hi?hi:v);}
static int overlaps(const void *a,size_t an,const void *b,size_t bn){
 if(!a||!b||!an||!bn)return 0;
 uintptr_t x=(uintptr_t)a,y=(uintptr_t)b;
 return x<=y?(y-x)<an:(x-y)<bn;
}
/* Only actual available neighbors are inspected. Unavailable sample sentinel
   follows the Java sample() behavior; malformed ready flags/ranges fail closed. */
static int32_t reference_sample(const uint16_t *pixels,const uint8_t *ready,uint32_t w,uint32_t h,
 int64_t x,int64_t y,int32_t max,int32_t *sample){
 if(x<0||y<0||x>=(int64_t)w||y>=(int64_t)h){*sample=-1;return ELITE_INTRA_OK;}
 size_t i=(size_t)y*w+(size_t)x;
 if(ready[i]==0){*sample=-1;return ELITE_INTRA_OK;}
 if(ready[i]!=1)return ELITE_INTRA_INVALID_ARGUMENT;
 if((int32_t)pixels[i]>max)return ELITE_INTRA_SAMPLE_RANGE;
 *sample=(int32_t)pixels[i];return ELITE_INTRA_OK;
}
int32_t elite_hevc_intra_references(const uint16_t *pixels,size_t pixel_count,const uint8_t *ready,size_t ready_count,
 uint32_t w,uint32_t h,int32_t x,int32_t y,uint32_t n,uint32_t d,uint16_t *top,size_t nt,uint16_t *left,size_t nl){
 if(!valid(n,d)||!pixels||!ready||!top||!left||!w||!h||x<0||y<0||(uint64_t)w*h>UINT64_C(16777216)||
    (uint64_t)x+n>w||(uint64_t)y+n>h)return ELITE_INTRA_INVALID_ARGUMENT;
 size_t count=(size_t)w*h,len=(size_t)(2*n+1),bytes=len*sizeof(uint16_t);
 if(pixel_count!=count||ready_count!=count||nt!=len||nl!=len||
    overlaps(top,bytes,left,bytes)||overlaps(top,bytes,ready,count)||overlaps(left,bytes,ready,count))return ELITE_INTRA_INVALID_ARGUMENT;
 int32_t ring[MAX_RING],max=max_for(d),st;
 for(uint32_t i=0;i<2*n;i++){
  st=reference_sample(pixels,ready,w,h,(int64_t)x-1,(int64_t)y+2*(int64_t)n-1-(int64_t)i,max,ring+i);
  if(st!=ELITE_INTRA_OK)return st;
 }
 st=reference_sample(pixels,ready,w,h,(int64_t)x-1,(int64_t)y-1,max,ring+2*n);
 if(st!=ELITE_INTRA_OK)return st;
 for(uint32_t i=1;i<=2*n;i++){
  st=reference_sample(pixels,ready,w,h,(int64_t)x+(int64_t)i-1,(int64_t)y-1,max,ring+2*n+i);
  if(st!=ELITE_INTRA_OK)return st;
 }
 uint32_t first=0,end=4*n+1;
 while(first<end&&ring[first]<0)first++;
 if(first==end)for(uint32_t i=0;i<end;i++)ring[i]=(int32_t)(1U<<(d-1));
 else{
  for(uint32_t i=0;i<first;i++)ring[i]=ring[first];
  for(uint32_t i=first+1;i<end;i++)if(ring[i]<0)ring[i]=ring[i-1];
 }
 uint16_t t[MAX_REF],l[MAX_REF];
 for(uint32_t i=0;i<=2*n;i++){t[i]=(uint16_t)ring[2*n+i];l[i]=(uint16_t)ring[2*n-i];}
 memcpy(top,t,bytes);memcpy(left,l,bytes);return ELITE_INTRA_OK;
}
static int32_t check_refs(const uint16_t *top,size_t nt,const uint16_t *left,size_t nl,
 uint32_t n,uint32_t d,uint32_t mode,const uint16_t *out,size_t no){
 if(!valid(n,d)||mode>34||!top||!left||!out||nt!=(size_t)2*n+1||nl!=nt||no!=(size_t)n*n)return ELITE_INTRA_INVALID_ARGUMENT;
 if(top[0]!=left[0])return ELITE_INTRA_REFERENCE_MISMATCH;
 uint16_t max=(uint16_t)max_for(d);
 for(size_t i=0;i<nt;i++)if(top[i]>max||left[i]>max)return ELITE_INTRA_SAMPLE_RANGE;
 return ELITE_INTRA_OK;
}
/* Original OriginalHevcReconstruction.predict, prepared reference samples. */
static void predict(const uint16_t *top,const uint16_t *left,int32_t n,uint32_t mode,uint16_t *out){
 if(mode==0){
  for(int32_t y=0;y<n;y++)for(int32_t x=0;x<n;x++)
   out[y*n+x]=(uint16_t)(((n-1-x)*(int32_t)left[y+1]+(x+1)*(int32_t)top[n+1]+(n-1-y)*(int32_t)top[x+1]+(y+1)*(int32_t)left[n+1]+n)/(2*n));
  return;
 }
 if(mode==1){
  int32_t sum=n;for(int32_t i=1;i<=n;i++)sum+=(int32_t)top[i]+(int32_t)left[i];
  uint16_t dc=(uint16_t)(sum/(2*n));for(int32_t i=0;i<n*n;i++)out[i]=dc;
  return;
 }
 int vertical=mode>=18;int32_t delta=vertical?(int32_t)mode-26:10-(int32_t)mode,abs=abs32(delta);
 int32_t angle=(delta<0?-1:delta>0?1:0)*angles[abs];
 const uint16_t *main=vertical?top:left,*side=vertical?left:top;
 uint16_t ref[97]={0};
 memcpy(ref+n,main,(size_t)(2*n+1)*sizeof(uint16_t));
 if(angle<0){
  int32_t acc=128;
  for(int32_t k=-1;k>floor_shift(n*angle,5);k--){acc+=inverse_angles[abs];ref[n+k]=side[acc>>8];}
 }
 for(int32_t y=0;y<n;y++)for(int32_t x=0;x<n;x++){
  int32_t d=((vertical?y:x)+1)*angle,quot=floor_shift(d,5),i=n+(vertical?x:y)+1+quot,f=d-quot*32;
  out[y*n+x]=f==0?ref[i]:(uint16_t)(((32-f)*(int32_t)ref[i]+f*(int32_t)ref[i+1]+16)>>5);
 }
}
int32_t elite_hevc_intra_predict(const uint16_t *top,size_t nt,const uint16_t *left,size_t nl,
 uint32_t n,uint32_t d,uint32_t mode,uint16_t *out,size_t no){
 int32_t st=check_refs(top,nt,left,nl,n,d,mode,out,no);if(st!=ELITE_INTRA_OK)return st;
 uint16_t result[MAX_BLOCK];predict(top,left,(int32_t)n,mode,result);memcpy(out,result,no*sizeof(uint16_t));return ELITE_INTRA_OK;
}
int32_t elite_hevc_intra_predict_filtered(const uint16_t *top,size_t nt,const uint16_t *left,size_t nl,
 uint32_t n,uint32_t d,uint32_t mode,uint32_t luma,uint32_t strong,uint16_t *out,size_t no,elite_intra_stats *stats){
 int32_t st=check_refs(top,nt,left,nl,n,d,mode,out,no);if(st!=ELITE_INTRA_OK)return st;
 if(luma>1||strong>1||overlaps(stats,sizeof(elite_intra_stats),top,nt*sizeof(uint16_t))||
    overlaps(stats,sizeof(elite_intra_stats),left,nl*sizeof(uint16_t))||overlaps(stats,sizeof(elite_intra_stats),out,no*sizeof(uint16_t)))return ELITE_INTRA_INVALID_ARGUMENT;
 uint16_t t[MAX_REF],l[MAX_REF],result[MAX_BLOCK];memcpy(t,top,nt*sizeof(uint16_t));memcpy(l,left,nl*sizeof(uint16_t));
 elite_intra_stats counters={0,0};
 int32_t a=abs32((int32_t)mode-10),b=abs32((int32_t)mode-26),distance=a<b?a:b;
 int32_t threshold=n==8?7:n==16?1:n==32?0:99;
 if(luma&&mode!=1&&distance>threshold){
  if(strong&&n==32&&abs32((int32_t)top[0]+top[64]-2*(int32_t)top[32])<(int32_t)(1U<<(d-5))&&
     abs32((int32_t)left[0]+left[64]-2*(int32_t)left[32])<(int32_t)(1U<<(d-5))){
   for(uint32_t i=1;i<64;i++){
    t[i]=(uint16_t)(((64-i)*(uint32_t)top[0]+i*(uint32_t)top[64]+32)>>6);
    l[i]=(uint16_t)(((64-i)*(uint32_t)left[0]+i*(uint32_t)left[64]+32)>>6);
    if(t[i]!=(uint16_t)(((uint32_t)top[i-1]+2U*top[i]+top[i+1]+2)>>2))counters.strong_changed++;
    if(l[i]!=(uint16_t)(((uint32_t)left[i-1]+2U*left[i]+left[i+1]+2)>>2))counters.strong_changed++;
   }counters.strong_filtered++;
  }else{
   t[0]=l[0]=(uint16_t)(((uint32_t)left[1]+2U*top[0]+top[1]+2)>>2);
   for(uint32_t i=1;i<2*n;i++){
    t[i]=(uint16_t)(((uint32_t)top[i-1]+2U*top[i]+top[i+1]+2)>>2);
    l[i]=(uint16_t)(((uint32_t)left[i-1]+2U*left[i]+left[i+1]+2)>>2);
   }
  }
 }
 predict(t,l,(int32_t)n,mode,result);
 if(luma&&n<32){
  int32_t max=max_for(d);
  if(mode==1){
   result[0]=(uint16_t)(((uint32_t)t[1]+2U*result[0]+l[1]+2)>>2);
   for(uint32_t i=1;i<n;i++){
    result[i]=(uint16_t)(((uint32_t)t[i+1]+3U*result[i]+2)>>2);
    result[i*n]=(uint16_t)(((uint32_t)l[i+1]+3U*result[i*n]+2)>>2);
   }
  }else if(mode==26){
   for(uint32_t j=0;j<n;j++)result[j*n]=clip((int32_t)t[1]+floor_shift((int32_t)l[j+1]-t[0],1),max);
  }else if(mode==10){
   for(uint32_t i=0;i<n;i++)result[i]=clip((int32_t)l[1]+floor_shift((int32_t)t[i+1]-t[0],1),max);
  }
 }
 memcpy(out,result,no*sizeof(uint16_t));if(stats)*stats=counters;return ELITE_INTRA_OK;
}
