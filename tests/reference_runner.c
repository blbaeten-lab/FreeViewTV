#include "elite_original_flac.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <string.h>
static uint64_t digest=UINT64_C(14695981039346656037);
static uint32_t record;
static void fail(const char *why){fprintf(stderr,"FAIL record %" PRIu32 ": %s\n",record,why);exit(1);}
#define REQUIRE(x) do{if(!(x))fail(#x);}while(0)
static uint32_t u32(FILE *f){uint8_t b[4];REQUIRE(fread(b,1,4,f)==4);return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static void eq(uint32_t actual,uint32_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRIu32 " expected %" PRIu32 "\n",actual,expected);fail("numeric comparison");}for(unsigned k=0;k<4;k++){digest^=(actual>>(24u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static uint8_t *read_bytes(FILE *f,uint32_t n){uint8_t *b=malloc(n?n:1u);REQUIRE(b&&fread(b,1,n,f)==n);return b;}
int main(int argc,char **argv){
 REQUIRE(argc==2);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d37u);
 uint32_t valid=0,bad=0,total=0,capacity=0;
 for(;;){
  uint32_t priv_len=u32(f);if(priv_len==UINT32_MAX)break;record++;
  REQUIRE(priv_len<=4u*1024u*1024u);
  uint8_t *priv=read_bytes(f,priv_len);
  uint32_t frame_len=u32(f);REQUIRE(frame_len<=4u*1024u*1024u+1u);
  uint8_t *frame=read_bytes(f,frame_len);
  uint32_t expected=u32(f),rate=0,channels=0,depth=0,n=65535u*8u;
  if(!expected){rate=u32(f);channels=u32(f);depth=u32(f);n=u32(f);REQUIRE(n>0u&&n<=65535u*8u);}
  int32_t *output=malloc(((size_t)n+2u)*sizeof(*output));REQUIRE(output);
  output[0]=INT32_C(123456789);output[1]=INT32_C(987654321);output[n]=INT32_C(123456789);output[n+1u]=INT32_C(987654321);
  elite_flac_info info={99,99,99,99};size_t count=99;
  int code=elite_flac_decode_frame(priv,priv_len,frame,frame_len,output+1,n,&info,&count);eq((uint32_t)code,expected);
  REQUIRE(output[0]==INT32_C(123456789)&&output[n+1u]==INT32_C(987654321));
  if(code){REQUIRE(code==ELITE_FLAC_MALFORMED&&count==0&&info.sample_rate==99&&output[1]==INT32_C(987654321));bad++;}
  else{
   valid++;eq(info.sample_rate,rate);eq(info.channels,channels);eq(info.bits,depth);eq((uint32_t)count,n);REQUIRE(count==(size_t)info.channels*info.block_samples);total+=n;
   for(uint32_t i=0;i<n;i++)eq((uint32_t)output[i+1u],u32(f));
   count=99;info.sample_rate=99;output[1]=INT32_C(987654321);
   REQUIRE(elite_flac_decode_frame(priv,priv_len,frame,frame_len,output+1,n-1u,&info,&count)==ELITE_FLAC_CAPACITY&&count==0&&info.sample_rate==99&&output[1]==INT32_C(987654321));capacity++;
  }
  free(priv);free(frame);free(output);
 }
 REQUIRE(fgetc(f)==EOF);fclose(f);
 size_t count=99;elite_flac_info info={0,0,0,0};REQUIRE(elite_flac_decode_frame(NULL,0,NULL,0,NULL,0,&info,&count)==ELITE_FLAC_ARGUMENT&&count==0);
 printf("records=%" PRIu32 " valid=%" PRIu32 " malformed=%" PRIu32 " samples=%" PRIu32 " capacity=%" PRIu32 " output FNV1a64=%016" PRIx64 "\n",record,valid,bad,total,capacity,digest);
 return 0;
}
