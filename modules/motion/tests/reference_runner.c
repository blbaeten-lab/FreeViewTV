#include "elite_original_motion.h"
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>
#include <inttypes.h>

static void fail(const char *why,uint32_t block,size_t sample){
 fprintf(stderr,"FAIL %s block=%" PRIu32 " sample=%zu\n",why,block,sample);exit(1);
}
static uint8_t u8(FILE *f){int v=fgetc(f);if(v==EOF)fail("truncated fixture",0,0);return (uint8_t)v;}
static uint32_t u32(FILE *f){uint32_t v=0;for(unsigned i=0;i<4;i++)v=(v<<8)|u8(f);return v;}
static uint16_t u16(FILE *f){uint16_t v=(uint16_t)((uint16_t)u8(f)<<8);return (uint16_t)(v|u8(f));}
static int32_t i32(FILE *f){uint32_t v=u32(f);return v<=(uint32_t)INT32_MAX?(int32_t)v:(int32_t)((int64_t)v-INT64_C(4294967296));}
static unsigned phase(int32_t v,unsigned scale){int32_t r=v%(int32_t)scale;return (unsigned)(r<0?r+(int32_t)scale:r);}
static uint64_t digest_step(uint64_t hash,uint16_t v){
 hash=(hash^(uint8_t)(v>>8))*UINT64_C(1099511628211);
 return (hash^(uint8_t)v)*UINT64_C(1099511628211);
}
static int32_t apply(uint32_t op,const elite_motion_plane *a,const elite_motion_plane *b,uint32_t w,uint32_t h,uint32_t c,uint32_t denom,
 const int32_t *v,uint16_t *out,size_t count) {
 if(op==0)return elite_hevc_motion_predict(a,v[0],v[1],v[2],v[3],w,h,c,out,count);
 if(op==1)return elite_hevc_motion_bipredict(a,b,v[0],v[1],v[2],v[3],v[4],v[5],w,h,c,out,count);
 return elite_hevc_motion_weighted(a,b,v[0],v[1],v[2],v[3],v[4],v[5],w,h,c,denom,v[6],v[7],v[8],v[9],out,count);
}
static void invalid_checks(void){
 uint16_t in[16]={0},out[16];for(size_t i=0;i<16;i++)out[i]=65535;
 elite_motion_plane a={in,16,4,4,8},b=a;
 if(elite_hevc_motion_predict(NULL,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("null plane",0,0);
 if(elite_hevc_motion_predict(&a,0,0,0,0,4,4,0,NULL,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("null output",0,0);
 if(elite_hevc_motion_predict(&a,0,0,0,0,65,1,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("block overflow",0,0);
 if(elite_hevc_motion_predict(&a,0,0,0,0,4,4,2,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("chroma flag",0,0);
 if(elite_hevc_motion_predict(&a,0,0,0,0,4,4,0,out,15)!=ELITE_MOTION_INVALID_ARGUMENT)fail("output length",0,0);
 b.sample_count=15;if(elite_hevc_motion_predict(&b,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("plane count",0,0);
 b=a;b.width=UINT32_MAX;b.height=UINT32_MAX;if(elite_hevc_motion_predict(&b,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("plane overflow",0,0);
 b=a;b.depth=9;if(elite_hevc_motion_predict(&b,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("depth",0,0);
 b=a;b.depth=10;if(elite_hevc_motion_bipredict(&a,&b,0,0,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("bi depth",0,0);
 b=a;b.width=2;b.height=8;if(elite_hevc_motion_weighted(&a,&b,0,0,0,0,0,0,4,4,0,0,1,0,1,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("weighted geometry",0,0);
 if(elite_hevc_motion_bipredict(&a,NULL,0,0,0,0,0,0,4,4,0,out,16)!=ELITE_MOTION_INVALID_ARGUMENT)fail("null B",0,0);
 if(elite_hevc_motion_weighted(&a,NULL,0,0,0,0,0,0,4,4,0,8,1,0,1,0,out,16)!=ELITE_MOTION_WEIGHT_RANGE)fail("denom",0,0);
 if(elite_hevc_motion_weighted(&a,NULL,0,0,0,0,0,0,4,4,0,0,-128,0,1,0,out,16)!=ELITE_MOTION_WEIGHT_RANGE)fail("weight A",0,0);
 if(elite_hevc_motion_weighted(&a,NULL,0,0,0,0,0,0,4,4,0,0,1,-129,1,0,out,16)!=ELITE_MOTION_WEIGHT_RANGE)fail("offset A",0,0);
 b=a;if(elite_hevc_motion_weighted(&a,&b,0,0,0,0,0,0,4,4,0,7,128,0,256,0,out,16)!=ELITE_MOTION_WEIGHT_RANGE)fail("weight B",0,0);
 if(elite_hevc_motion_weighted(&a,&b,0,0,0,0,0,0,4,4,0,0,1,0,1,128,out,16)!=ELITE_MOTION_WEIGHT_RANGE)fail("offset B",0,0);
 in[15]=256;if(elite_hevc_motion_predict(&a,0,0,0,0,1,1,0,out,1)!=ELITE_MOTION_SAMPLE_RANGE)fail("out of range full plane",0,0);
 for(size_t i=0;i<16;i++)if(out[i]!=65535)fail("invalid call modified output",0,i);
}

static uint8_t uni[2][2][64],bi[2][2][64][64],wu[2][2][8][64],wb[2][2][8][64][64];
int main(int argc,char **argv){
 if(argc!=2){fputs("usage: reference_runner fixture.elm\n",stderr);return 2;}
 FILE *f=NULL;
#if defined(_MSC_VER)
 if(fopen_s(&f,argv[1],"rb")!=0)f=NULL;
#else
 f=fopen(argv[1],"rb");
#endif
 if(!f)fail("cannot open fixture",0,0);
 if(u8(f)!='E'||u8(f)!='L'||u8(f)!='M'||u8(f)!='2')fail("magic",0,0);
 uint32_t np=u32(f);if(np!=12)fail("plane count",0,0);
 elite_motion_plane planes[12];uint16_t *owned[12];uint64_t plane_hash=UINT64_C(14695981039346656037);
 for(uint32_t i=0;i<np;i++){
  uint32_t d=u32(f),w=u32(f),h=u32(f),n=u32(f);
  if(!w||!h||w>100||h>100||n!=w*h||(d!=8&&d!=10))fail("fixture plane geometry",0,0);
  owned[i]=(uint16_t *)malloc((size_t)n*sizeof(uint16_t));if(!owned[i])fail("allocation",0,0);
  for(uint32_t j=0;j<n;j++){uint16_t s=u16(f);if(s>=(1U<<d))fail("fixture plane range",0,j);owned[i][j]=s;plane_hash=digest_step(plane_hash,s);}
  planes[i].samples=owned[i];planes[i].sample_count=n;planes[i].width=w;planes[i].height=h;planes[i].depth=d;
 }
 uint32_t blocks=u32(f);if(blocks!=80064)fail("block count",0,0);
 uint64_t samples=0,out_hash=UINT64_C(14695981039346656037);uint32_t modes[4]={0};unsigned aliases=0;
 uint16_t guard[4098],expected[4096];
 for(uint32_t block=0;block<blocks;block++){
  uint32_t op=u8(f),c=u8(f),ai=u8(f),bj=u8(f),w=u8(f),h=u8(f),denom=u8(f),reserved=u8(f);
  int32_t v[10];for(unsigned i=0;i<10;i++)v[i]=i32(f);
  uint32_t count=u32(f);
  if(op>3||c>1||ai>=np||reserved||!w||!h||w>64||h>64||count!=w*h||denom>7||((op==0||op==2)?bj!=255:bj>=np))fail("fixture case geometry",block,0);
  elite_motion_plane *a=&planes[ai],*b=bj==255?NULL:&planes[bj];
  unsigned di=a->depth==8?0:1,scale=c?8:4,pa=phase(v[2],scale)+scale*phase(v[3],scale),pb=phase(v[4],scale)+scale*phase(v[5],scale);
  if(op==0)uni[di][c][pa]++;else if(op==1)bi[di][c][pa][pb]++;else if(op==2)wu[di][c][denom][pa]++;else wb[di][c][denom][pa][pb]++;
  modes[op]++;
  for(uint32_t i=0;i<count;i++){expected[i]=u16(f);if(expected[i]>=(1U<<a->depth))fail("fixture output range",block,i);}
  for(uint32_t i=0;i<count+2;i++)guard[i]=65535;
  if(apply(op,a,b,w,h,c,denom,v,guard+1,count)!=ELITE_MOTION_OK)fail("valid block rejected",block,0);
  if(guard[0]!=65535||guard[count+1]!=65535)fail("output canary",block,0);
  for(uint32_t i=0;i<count;i++){if(guard[i+1]!=expected[i])fail("Java motion reference mismatch",block,i);out_hash=digest_step(out_hash,guard[i+1]);}
  /* Periodic and large cases verify overlapping writable reference/output storage. */
  if((block%503==0||count>=1024)&&a->sample_count>=count+1){
   uint16_t *copy=(uint16_t *)malloc(a->sample_count*sizeof(uint16_t));if(!copy)fail("allocation alias check",block,0);
   memcpy(copy,a->samples,a->sample_count*sizeof(uint16_t));
   elite_motion_plane aa=*a;aa.samples=copy;
   if(apply(op,&aa,b,w,h,c,denom,v,copy+1,count)!=ELITE_MOTION_OK||memcmp(copy+1,expected,count*sizeof(uint16_t))!=0)fail("overlap A/output mismatch",block,0);
   if(copy[0]!=a->samples[0])fail("alias leading canary",block,0);
   if(count+1<a->sample_count&&copy[count+1]!=a->samples[count+1])fail("alias trailing canary",block,0);
   free(copy);aliases++;
  }
  samples+=count;
 }
 if(fgetc(f)!=EOF||ferror(f))fail("trailing data",0,0);
 fclose(f);
 for(unsigned d=0;d<2;d++)for(unsigned c=0;c<2;c++){
  unsigned p=c?64:16;
  for(unsigned a=0;a<p;a++){
   if(uni[d][c][a]<2)fail("uni phase coverage",0,a);
   for(unsigned z=0;z<8;z++)if(!wu[d][c][z][a])fail("weighted uni coverage",0,a);
   for(unsigned b=0;b<p;b++){
    if(!bi[d][c][a][b])fail("bi phase pair coverage",0,a);
    for(unsigned z=0;z<8;z++)if(!wb[d][c][z][a][b])fail("weighted bi pair/denom coverage",0,a);
   }
  }
 }
 uint64_t final_planes=UINT64_C(14695981039346656037);
 for(uint32_t j=0;j<np;j++){for(size_t i=0;i<planes[j].sample_count;i++)final_planes=digest_step(final_planes,planes[j].samples[i]);free(owned[j]);}
 if(plane_hash!=final_planes)fail("input mutated",0,0);
 if(samples!=UINT64_C(375825))fail("sample count",0,0);
 invalid_checks();
 printf("PASS portable C motion: %" PRIu32 " blocks, %" PRIu64 " exact samples, uni=%" PRIu32 " bi=%" PRIu32 " weighted-uni=%" PRIu32 " weighted-bi=%" PRIu32 ", alias=%u, output FNV1a64=%016" PRIx64 ", all phases/depths/denominators and malformed guards\n",blocks,samples,modes[0],modes[1],modes[2],modes[3],aliases,out_hash);
 return 0;
}
