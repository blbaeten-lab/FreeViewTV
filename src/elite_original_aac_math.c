#include "elite_original_aac_math.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>
#define ARG ELITE_AAC_MATH_ARGUMENT
#define CAP ELITE_AAC_MATH_CAPACITY
#define N 1024u
#define S 128u
#define P 448u
static const double PI=3.14159265358979323846264338327950288;
typedef struct {uint32_t size;uint32_t *reverse;double *cosines,*sines;} plan;
struct elite_aac_synthesis {double overlap[N],long_window[2][N],short_window[2][S];uint32_t seq,shape;plan long_plan,short_plan;};
static void plan_free(plan *p){free(p->reverse);free(p->cosines);free(p->sines);memset(p,0,sizeof(*p));}
static int plan_make(plan *p,uint32_t size){
 memset(p,0,sizeof(*p));p->size=size;p->reverse=malloc(size*sizeof(uint32_t));p->cosines=malloc((size/2u)*sizeof(double));p->sines=malloc((size/2u)*sizeof(double));
 if(!p->reverse||!p->cosines||!p->sines){plan_free(p);return CAP;}
 unsigned bits=0;for(uint32_t x=size;x>1u;x>>=1)bits++;
 for(uint32_t i=0;i<size;i++){uint32_t x=i,r=0;for(unsigned j=0;j<bits;j++){r=(r<<1)|(x&1u);x>>=1;}p->reverse[i]=r;}
 for(uint32_t i=0;i<size/2u;i++){double a=2.0*PI*(double)i/(double)size;p->cosines[i]=cos(a);p->sines[i]=sin(a);}
 return 0;
}
static int transform(const plan *p,const double *a,uint32_t n,double *out){
 int nonzero=0;for(uint32_t k=0;k<n;k++)if(a[k]!=0.0){nonzero=1;break;}
 if(!nonzero){memset(out,0,2u*n*sizeof(double));return 0;}
 uint32_t size=p->size;double *mem=calloc(2u*size,sizeof(double));if(!mem)return CAP;
 double *re=mem,*im=mem+size;
 for(uint32_t k=0;k<n;k++)re[p->reverse[2u*k+1u]]=a[k];
 for(uint32_t len=2;len<=size;len*=2u){uint32_t half=len/2u,step=size/len;
  for(uint32_t base=0;base<size;base+=len)for(uint32_t j=0;j<half;j++){
   uint32_t u=base+j,v=u+half,w=j*step;
   double r=re[v]*p->cosines[w]-im[v]*p->sines[w],i=re[v]*p->sines[w]+im[v]*p->cosines[w];
   re[v]=re[u]-r;im[v]=im[u]-i;re[u]+=r;im[u]+=i;
  }
 }
 for(uint32_t t=0;t<2u*n;t++)out[t]=re[2u*t+1u+n]*2.0/(double)n;
 free(mem);return 0;
}
int elite_aac_inverse_quantize(int32_t q,int32_t scale,double *out){
 if(!out||q< -8191||q>8191||scale<0||scale>255)return ARG;
 *out=copysign(pow((double)(q<0?-q:q),4.0/3.0)*pow(2.0,((double)scale-100.0)/4.0),(double)q);return 0;
}
static int finite_spectrum(const double *a,size_t n){if(!a)return 0;for(size_t j=0;j<n;j++)if(!isfinite(a[j])||fabs(a[j])>1e15)return 0;return 1;}
int elite_aac_imdct(const double *input,size_t count,size_t off,uint32_t n,double *out,size_t cap){
 if(!input||!out||(n!=N&&n!=S)||off>count||n>count-off||!finite_spectrum(input+off,n))return ARG;
 if(cap<2u*n)return CAP;
 plan p;int r=plan_make(&p,8u*n);if(r)return r;r=transform(&p,input+off,n,out);plan_free(&p);return r;
}
static double i0(double x){double sum=1.0,t=1.0;for(uint32_t k=1;k<=40u;k++){t*=x*x/(4.0*(double)k*(double)k);sum+=t;if(t<sum*1e-16)break;}return sum;}
static void windows(double *sine,double *kbd,uint32_t n,double alpha){
 for(uint32_t i=0;i<n;i++)sine[i]=sin(PI*((double)i+0.5)/(2.0*(double)n));
 double sum=0.0;for(uint32_t i=0;i<=n;i++){double r=2.0*(double)i/(double)n-1.0,x=1.0-r*r;sum+=i0(PI*alpha*sqrt(x>0.0?x:0.0));if(i<n)kbd[i]=sum;}
 for(uint32_t i=0;i<n;i++)kbd[i]=sqrt(kbd[i]/sum);
}
int elite_aac_synthesis_create(elite_aac_synthesis **out){
 if(!out)return ARG;
 *out=NULL;elite_aac_synthesis *s=calloc(1,sizeof(*s));if(!s)return CAP;
 int r=plan_make(&s->long_plan,8u*N);if(!r)r=plan_make(&s->short_plan,8u*S);
 if(r){elite_aac_synthesis_destroy(s);return r;}
 windows(s->long_window[0],s->long_window[1],N,4.0);windows(s->short_window[0],s->short_window[1],S,6.0);*out=s;return 0;
}
void elite_aac_synthesis_destroy(elite_aac_synthesis *s){if(s){plan_free(&s->long_plan);plan_free(&s->short_plan);free(s);}}
int elite_aac_synthesis_reset(elite_aac_synthesis *s){if(!s)return ARG;memset(s->overlap,0,sizeof(s->overlap));s->seq=0;s->shape=0;return 0;}
static int legal(uint32_t a,uint32_t b){return a==0u||a==3u?(b==0u||b==1u):b==2u||(a==2u&&b==3u);}
int elite_aac_synthesize(elite_aac_synthesis *s,const double *a,size_t count,uint32_t seq,uint32_t shape,double *out,size_t cap){
 if(!s||!out||count!=N||seq>3u||shape>1u||!legal(s->seq,seq)||!finite_spectrum(a,N))return ARG;
 if(cap<N)return CAP;
 double frame[2u*N]={0},x[2u*N];
 const double *lp=s->long_window[s->shape],*lc=s->long_window[shape],*sp=s->short_window[s->shape],*sc=s->short_window[shape];
 if(seq==2u){
  for(uint32_t b=0;b<8u;b++){int r=transform(&s->short_plan,a+b*S,S,x);if(r)return r;
   uint32_t start=P+b*S;const double *left=b==0u?sp:sc;
   for(uint32_t i=0;i<S;i++){frame[start+i]+=x[i]*left[i];frame[start+S+i]+=x[S+i]*sc[S-1u-i];}
  }
 }else{
  int r=transform(&s->long_plan,a,N,x);if(r)return r;
  for(uint32_t i=0;i<N;i++){
   double left=seq==3u?(i<P?0.0:i<P+S?sp[i-P]:1.0):lp[i];
   double right=seq==1u?(i<P?1.0:i<P+S?sc[S-1u-(i-P)]:0.0):lc[N-1u-i];
   frame[i]=x[i]*left;frame[N+i]=x[N+i]*right;
  }
 }
 for(uint32_t i=0;i<N;i++){out[i]=frame[i]+s->overlap[i];s->overlap[i]=frame[N+i];}
 s->seq=seq;s->shape=shape;return 0;
}
int elite_aac_pulses(const int32_t *in,size_t count,const elite_aac_pulse *p,size_t pn,int32_t *out,size_t cap){
 if(!in||!out||count!=N||(!p&&pn)||pn>1024u)return ARG;
 if(cap<N)return CAP;
 int32_t temp[N];for(size_t i=0;i<N;i++){if(in[i]< -8191||in[i]>8191)return ARG;temp[i]=in[i];}
 for(size_t j=0;j<pn;j++){int32_t i=p[j].position,a=p[j].amplitude;if(i<0||i>=1024||a<0||a>15)return ARG;int32_t x=temp[i];x=x>0?x+a:x-a;if(x< -8191||x>8191)return ARG;temp[i]=x;}
 memcpy(out,temp,sizeof(temp));return 0;
}
int elite_aac_dequantize(const int32_t *a,size_t count,const int32_t *offsets,size_t on,const int32_t *scales,size_t sn,double *out,size_t cap){
 if(!a||!offsets||(!scales&&sn)||!out||(count!=N&&count!=S)||sn>count||on!=sn+1u||offsets[0]!=0||offsets[on-1u]>(int32_t)count)return ARG;
 if(cap<count)return CAP;
 double temp[N]={0};
 for(size_t b=0;b<sn;b++){if(offsets[b+1u]<=offsets[b]||offsets[b+1u]>(int32_t)count)return ARG;
  for(int32_t i=offsets[b];i<offsets[b+1u];i++){int r=elite_aac_inverse_quantize(a[i],scales[b],&temp[i]);if(r)return r;}}
 memcpy(out,temp,count*sizeof(*out));return 0;
}
int elite_aac_lpc(uint32_t res,const int32_t *indices,size_t order,double *out,size_t cap){
 if((!indices&&order)||(!out&&order)||res<3u||res>4u||order>12u)return ARG;
 if(cap<order)return CAP;
 double a[12]={0};int32_t half=1<<(res-1u);
 for(size_t m=0;m<order;m++){int32_t v=indices[m];if(v< -half||v>=half)return ARG;
  double k=-sin(PI*(double)v/(2.0*(double)half+(v<0?1.0:-1.0)));double old[12];memcpy(old,a,sizeof(a));
  for(size_t i=0;i<m;i++)a[i]=old[i]+k*old[m-1u-i];
  a[m]=k;}
 if(order)memcpy(out,a,order*sizeof(*out));
 return 0;
}
int elite_aac_tns(const double *input,size_t n,size_t start,size_t end,uint32_t reverse,uint32_t res,const int32_t *indices,size_t order,double *out,size_t cap){
 if((!input&&n)||(!out&&n)||n>N||start>end||end>n||reverse>1u)return ARG;
 if(cap<n)return CAP;
 double a[12],temp[N];int c=elite_aac_lpc(res,indices,order,a,12);if(c)return c;
 for(size_t i=0;i<n;i++){if(!isfinite(input[i]))return ARG;temp[i]=input[i];}
 for(size_t j=0;j<end-start;j++){size_t i=reverse?end-1u-j:start+j;double y=temp[i];
  for(size_t k=0;k<j&&k<order;k++){size_t at=reverse?i+k+1u:i-k-1u;y-=a[k]*temp[at];}
  if(!isfinite(y)||fabs(y)>1e15)return ARG;
  temp[i]=y;
 }
 if(n)memcpy(out,temp,n*sizeof(*out));
 return 0;
}
int elite_aac_mid_side(const double *mid,const double *side,const uint8_t *mask,size_t n,double *left,double *right,size_t cap){
 if(n>N||(n&&(!mid||!side||!mask||!left||!right)))return ARG;
 if(cap<n)return CAP;
 double l[N],r[N];for(size_t j=0;j<n;j++){if(mask[j]>1u)return ARG;l[j]=mask[j]?mid[j]+side[j]:mid[j];r[j]=mask[j]?mid[j]-side[j]:side[j];if(!isfinite(l[j])||!isfinite(r[j]))return ARG;}
 if(n){memcpy(left,l,n*sizeof(*left));memcpy(right,r,n*sizeof(*right));}return 0;
}
