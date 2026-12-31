#include "elite_original_aac_math.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <string.h>
#include <math.h>
#include <float.h>
static uint32_t record,valid,bad,steps,values,exact,integer_values;
static double max_abs,max_scaled;
static uint64_t digest=UINT64_C(14695981039346656037);
static void fail(const char *why){fprintf(stderr,"FAIL record %" PRIu32 ": %s\n",record,why);exit(1);}
#define REQUIRE(x) do{if(!(x))fail(#x);}while(0)
static uint32_t u32(FILE *f){uint8_t b[4];REQUIRE(fread(b,1,4,f)==4);return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static uint64_t u64(FILE *f){uint64_t a=u32(f);return (a<<32)|u32(f);}
static int32_t i32(FILE *f){uint32_t x=u32(f);return x<=INT32_MAX?(int32_t)x:-(int32_t)(~x)-1;}
static double d64(FILE *f){uint64_t u=u64(f);double x;memcpy(&x,&u,8);return x;}
static void mix(uint32_t x){for(unsigned k=0;k<4;k++){digest^=(x>>(24u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static size_t doubles(FILE *f,double *a,size_t cap){uint32_t n=u32(f);REQUIRE(n<=cap);for(uint32_t i=0;i<n;i++)a[i]=d64(f);return n;}
static size_t ints(FILE *f,int32_t *a,size_t cap){uint32_t n=u32(f);REQUIRE(n<=cap);for(uint32_t i=0;i<n;i++)a[i]=i32(f);return n;}
static void near(double a,double b){
 REQUIRE(isfinite(a)&&isfinite(b));double error=fabs(a-b),scale=fmax(fabs(a),fabs(b)),limit=2e-10+2e-11*scale;
 if(error>limit){fprintf(stderr,"%.17g vs %.17g error %.17g limit %.17g\n",a,b,error,limit);fail("floating tolerance");}
 if(error>max_abs)max_abs=error;
 if(error/limit>max_scaled)max_scaled=error/limit;
 uint64_t x,y;memcpy(&x,&a,8);memcpy(&y,&b,8);if(x==y)exact++;values++;
}
static void result(FILE *f,int code,const double *out,size_t n){
 uint32_t e=u32(f);REQUIRE((uint32_t)code==e);mix(e);if(code){bad++;return;}
 valid++;REQUIRE(u32(f)==n);mix((uint32_t)n);for(size_t i=0;i<n;i++)near(out[i],d64(f));
}
static void pulse_result(FILE *f,int code,const int32_t *out,size_t n){
 uint32_t e=u32(f);REQUIRE((uint32_t)code==e);mix(e);if(code){bad++;return;}
 valid++;REQUIRE(u32(f)==n);mix((uint32_t)n);for(size_t i=0;i<n;i++){int32_t x=i32(f);REQUIRE(out[i]==x);mix((uint32_t)x);integer_values++;}
}
int main(int argc,char **argv){
 REQUIRE(argc==2&&sizeof(double)==8&&DBL_MANT_DIG==53);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d40u);
 double a[2050],b[2050],out[2050],other[1024];int32_t q[1024],offsets[1025],scales[1024],iq[1024];uint8_t mask[1024];
 
 for(;;){uint32_t op=u32(f);if(op==UINT32_MAX)break;record++;REQUIRE(op<8u);mix(op);
  if(op==0){int32_t x=i32(f),s=i32(f);int c=elite_aac_inverse_quantize(x,s,out);result(f,c,out,1);}
  else if(op==1){size_t n=doubles(f,a,2050);uint32_t off=u32(f),width=u32(f);int c=elite_aac_imdct(a,n,off,width,out,2050);result(f,c,out,2u*width);}
  else if(op==2){uint32_t num=u32(f);elite_aac_synthesis *state=NULL;REQUIRE(elite_aac_synthesis_create(&state)==0);
   for(uint32_t j=0;j<num;j++){int32_t seq=i32(f);if(seq==-1){REQUIRE(elite_aac_synthesis_reset(state)==0);continue;}uint32_t shape=u32(f);size_t n=doubles(f,a,2050);steps++;int c=elite_aac_synthesize(state,a,n,(uint32_t)seq,shape,out,2050);result(f,c,out,1024);}
   elite_aac_synthesis_destroy(state);
  }
  else if(op==3){size_t n=ints(f,q,1024);uint32_t pn=u32(f);REQUIRE(pn<=1024u);elite_aac_pulse p[1024];for(uint32_t j=0;j<pn;j++){p[j].position=i32(f);p[j].amplitude=i32(f);}int c=elite_aac_pulses(q,n,p,pn,iq,1024);pulse_result(f,c,iq,1024);}
  else if(op==4){size_t n=ints(f,q,1024),on=ints(f,offsets,1025),sn=ints(f,scales,1024);int c=elite_aac_dequantize(q,n,offsets,on,scales,sn,out,2050);result(f,c,out,n);}
  else if(op==5){uint32_t res=u32(f);size_t order=ints(f,q,1024);int c=elite_aac_lpc(res,q,order,out,2050);result(f,c,out,order);}
  else if(op==6){size_t n=doubles(f,a,2050);uint32_t start=u32(f),end=u32(f),reverse=u32(f),res=u32(f);size_t order=ints(f,q,1024);int c=elite_aac_tns(a,n,start,end,reverse,res,q,order,out,2050);result(f,c,out,n);}
  else{size_t n=doubles(f,a,2050),m=doubles(f,b,2050);uint32_t mn=u32(f);REQUIRE(mn<=1024);for(uint32_t j=0;j<mn;j++)mask[j]=(uint8_t)u32(f);int c;
   if(n!=m||n!=mn)c=ELITE_AAC_MATH_ARGUMENT;
   else c=elite_aac_mid_side(a,b,mask,n,out,other,2050);
   if(!c)memcpy(out+n,other,n*sizeof(double));
   result(f,c,out,2u*n);
  }
 }
 REQUIRE(fgetc(f)==EOF);fclose(f);
 /* Explicit C-only capacity and finite-range/state guards. */
 double x[1024]={0},y[2048];y[0]=123;REQUIRE(elite_aac_imdct(x,1024,0,1024,y,2047)==ELITE_AAC_MATH_CAPACITY&&y[0]==123);
 x[0]=INFINITY;REQUIRE(elite_aac_imdct(x,1024,0,1024,y,2048)==ELITE_AAC_MATH_ARGUMENT&&y[0]==123);x[0]=0;
 elite_aac_synthesis *state=NULL;REQUIRE(elite_aac_synthesis_create(&state)==0);
 REQUIRE(elite_aac_synthesize(state,x,1024,1,0,y,1023)==ELITE_AAC_MATH_CAPACITY&&y[0]==123);
 REQUIRE(elite_aac_synthesize(state,x,1024,0,0,y,1024)==0);elite_aac_synthesis_destroy(state);
 printf("records=%" PRIu32 " synthesis_steps=%" PRIu32 " valid=%" PRIu32 " malformed=%" PRIu32 " float_values=%" PRIu32 " bit_exact=%" PRIu32 " integer_values=%" PRIu32 " max_abs=%.17g max_tolerance_fraction=%.17g structural_FNV=%016" PRIx64 "\n",record,steps,valid,bad,values,exact,integer_values,max_abs,max_scaled,digest);
 return 0;
}
