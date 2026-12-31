#include "elite_original_cabac.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <string.h>
static uint64_t digest=UINT64_C(14695981039346656037);
static int32_t read_i(FILE *f){unsigned char b[4];if(fread(b,1,4,f)!=4){fprintf(stderr,"truncated vector\n");exit(1);}uint32_t u=((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];return u<=INT32_MAX?(int32_t)u:-(int32_t)(~u)-1;}
static void mix(int32_t i){uint32_t u=(uint32_t)i;for(unsigned k=0;k<4;k++){digest^=(u>>(24u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static void eq(int32_t actual,int32_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRId32 " expected %" PRId32 "\n",actual,expected);exit(1);}mix(actual);}
#define REQUIRE(x) do {if(!(x)){fprintf(stderr,"invalid vector/gate line %d\n",__LINE__);return 1;}}while(0)
int main(int argc,char **argv){
 if(argc!=2)return 1;
 FILE *f=NULL;
#ifdef _MSC_VER
 if(fopen_s(&f,argv[1],"rb")!=0)return 1;
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f);REQUIRE(read_i(f)==0x454c4331);int32_t sequences=read_i(f),operations=0;
 REQUIRE(sequences==66562);
 elite_cabac s={0};elite_cabac_context c={0,0};uint8_t p[128];
 for(int32_t i=0;i<sequences;i++){
  int32_t len=read_i(f);REQUIRE(len>=0&&len<=128);REQUIRE(fread(p,1,(size_t)len,f)==(size_t)len);
  int32_t state=read_i(f),mps=read_i(f),expected=read_i(f),count=read_i(f);
  REQUIRE(elite_cabac_init_context(&c,state,mps)==0);
  int reset=elite_cabac_reset(&s,p,(size_t)len);eq(reset,expected);
  if(reset!=0){REQUIRE(count==0);continue;}
  REQUIRE(s.pos==9&&s.range==510&&s.offset==((uint32_t)p[0]*2u+(p[1]>>7))&&!s.ended&&!s.failed);
  REQUIRE(count>=0&&count<=128);
  for(int32_t j=0;j<count;j++){
   int32_t op=read_i(f),out=-99;REQUIRE(op>=0&&op<=2);
   int code=op==0?elite_cabac_decision(&s,&c,&out):op==1?elite_cabac_bypass(&s,&out):elite_cabac_terminate(&s,&out);
   eq(code,read_i(f));eq(out,read_i(f));eq((int32_t)s.pos,read_i(f));eq((int32_t)s.range,read_i(f));eq((int32_t)s.offset,read_i(f));eq(s.ended,read_i(f));eq(s.failed,read_i(f));eq(c.state,read_i(f));eq(c.mps,read_i(f));operations++;
  }
 }
 int32_t mn=read_i(f);REQUIRE(mn==851968);
 for(int32_t j=0;j<mn;j++){int32_t m=read_i(f),n=read_i(f),q=read_i(f);REQUIRE(elite_cabac_init_mn(&c,m,n,q)==0);eq(c.state,read_i(f));eq(c.mps,read_i(f));}
 REQUIRE(fgetc(f)==EOF);fclose(f);
 /* Invalid calls must not change valid state, context or output. */
 uint8_t zero[2]={0,0};REQUIRE(elite_cabac_reset(&s,zero,2)==0);elite_cabac before=s;
 REQUIRE(elite_cabac_reset(&s,NULL,2)==-1);REQUIRE(s.data==before.data&&s.pos==before.pos&&s.range==before.range&&s.offset==before.offset);
 REQUIRE(elite_cabac_reset(&s,zero,8u*1024u*1024u+1u)==-1);REQUIRE(elite_cabac_reset(NULL,zero,2)==-1);
 REQUIRE(elite_cabac_init_context(&c,64,0)==-1);REQUIRE(elite_cabac_init_context(&c,0,2)==-1);REQUIRE(elite_cabac_init_mn(&c,-129,0,0)==-1);
 int32_t out=-99;REQUIRE(elite_cabac_decision(&s,NULL,&out)==-1&&out==-99);REQUIRE(elite_cabac_bypass(&s,NULL)==-1);REQUIRE(elite_cabac_terminate(NULL,&out)==-1);
 printf("sequences=%" PRId32 " operations=%" PRId32 " mn=%" PRId32 " output FNV1a64=%016" PRIx64 "\n",sequences,operations,mn,digest);
 return 0;
}
