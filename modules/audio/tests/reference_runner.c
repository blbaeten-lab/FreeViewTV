#include "elite_original_audio.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
static uint64_t digest=UINT64_C(14695981039346656037);
static uint32_t record;
static void fail(const char *why){fprintf(stderr,"FAIL record %" PRIu32 ": %s\n",record,why);exit(1);}
#define REQUIRE(x) do{if(!(x))fail(#x);}while(0)
static uint32_t u32(FILE *f){uint8_t b[4];REQUIRE(fread(b,1,4,f)==4);return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static uint32_t u16(FILE *f){uint8_t b[2];REQUIRE(fread(b,1,2,f)==2);return ((uint32_t)b[0]<<8)|b[1];}
static int32_t i32(uint32_t x){return x<=INT32_MAX?(int32_t)x:-(int32_t)(~x)-1;}
static void eq(uint32_t actual,uint32_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRIu32 " expected %" PRIu32 "\n",actual,expected);fail("numeric comparison");}for(unsigned k=0;k<4;k++){digest^=(actual>>(24u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static uint8_t *blob(FILE *f,uint32_t *n){*n=u32(f);REQUIRE(*n<=4u*1024u*1024u+1u);uint8_t *b=malloc(*n?*n:1u);REQUIRE(b&&fread(b,1,*n,f)==*n);return b;}
typedef struct {uint32_t op,a,b,bits,pn,n,rows;uint8_t *p,*data;int32_t coeff[512];} fixture;
static int decode(const fixture *x,int16_t *out,size_t cap,size_t *count){
 switch(x->op){
 case 0:return elite_audio_pcm(x->data,x->n,x->a,x->b,out,cap,count);
 case 1:return elite_audio_g711(x->data,x->n,x->a,out,cap,count);
 case 2:return elite_audio_ima(x->data,x->n,x->a,x->b,out,cap,count);
 case 3:return elite_audio_ms(x->data,x->n,x->a,x->coeff,x->rows,out,cap,count);
 case 4:return elite_audio_float(x->data,x->n,x->bits,x->b,out,cap,count);
 default:return elite_audio_acm_packet(x->p,x->pn,x->a,x->b,x->bits,x->data,x->n,out,cap,count);
 }
}
int main(int argc,char **argv){
 REQUIRE(argc==2);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d39u);uint32_t valid=0,bad=0,total=0,capacity=0,counts[6]={0};
 for(;;){
  uint32_t op=u32(f);if(op==UINT32_MAX)break;record++;REQUIRE(op<6u);counts[op]++;
  fixture x={0,0,0,0,0,0,0,NULL,NULL,{0}};x.op=op;x.a=u32(f);x.b=u32(f);
  if(op==3u){x.rows=u32(f);REQUIRE(x.rows<=256u);for(uint32_t i=0;i<x.rows*2u;i++)x.coeff[i]=i32(u32(f));}
  if(op>=4u){x.bits=u32(f);x.p=blob(f,&x.pn);}
  x.data=blob(f,&x.n);
  if(op==5u){elite_audio_acm_format format;int c=elite_audio_acm_parse(x.p,x.pn,x.a,x.b,x.bits,&format);eq((uint32_t)c,u32(f));}
  uint32_t expected=u32(f),n=expected?8u*1024u*1024u:u32(f);REQUIRE(n<=8u*1024u*1024u);
  int16_t *output=malloc(((size_t)n+2u)*sizeof(*output));REQUIRE(output);output[0]=12345;output[1]=-12345;output[n+1u]=12345;
  size_t count=99;int code=decode(&x,output+1,n,&count);eq((uint32_t)code,expected);REQUIRE(output[0]==12345&&output[n+1u]==12345);
  if(code){REQUIRE(count==0&&code==ELITE_AUDIO_MALFORMED);if(op!=5u)REQUIRE(output[1]==-12345);bad++;}
  else{valid++;eq((uint32_t)count,n);total+=n;for(uint32_t i=0;i<n;i++)eq((uint16_t)output[i+1u],u16(f));
   if(n){count=99;output[1]=-12345;REQUIRE(decode(&x,output+1,n-1u,&count)==ELITE_AUDIO_CAPACITY&&count==0&&output[1]==-12345);capacity++;}
  }
  free(output);free(x.p);free(x.data);
 }
 REQUIRE(fgetc(f)==EOF);fclose(f);
 printf("records=%" PRIu32 " valid=%" PRIu32 " malformed=%" PRIu32 " PCM=%" PRIu32 " G711=%" PRIu32 " IMA=%" PRIu32 " MS=%" PRIu32 " float=%" PRIu32 " ACM=%" PRIu32 " samples=%" PRIu32 " capacity=%" PRIu32 " output FNV1a64=%016" PRIx64 "\n",record,valid,bad,counts[0],counts[1],counts[2],counts[3],counts[4],counts[5],total,capacity,digest);
 return 0;
}
