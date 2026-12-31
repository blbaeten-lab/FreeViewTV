#include "elite_original_loopfilter.h"
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>
#include <inttypes.h>

static void fail(const char *why,uint32_t record,size_t sample){fprintf(stderr,"FAIL %s record=%" PRIu32 " sample=%zu\n",why,record,sample);exit(1);}
static uint8_t u8(FILE *f){int v=fgetc(f);if(v==EOF)fail("truncated fixture",0,0);return (uint8_t)v;}
static uint16_t u16(FILE *f){uint16_t v=(uint16_t)((uint16_t)u8(f)<<8);return (uint16_t)(v|u8(f));}
static uint32_t u32(FILE *f){uint32_t v=0;for(unsigned i=0;i<4;i++)v=(v<<8)|u8(f);return v;}
static int32_t i32(FILE *f){uint32_t v=u32(f);return v<=(uint32_t)INT32_MAX?(int32_t)v:(int32_t)((int64_t)v-INT64_C(4294967296));}
static uint64_t hash_sample(uint64_t hash,uint16_t v){hash=(hash^(uint8_t)(v>>8))*UINT64_C(1099511628211);return (hash^(uint8_t)v)*UINT64_C(1099511628211);}
static int32_t apply(uint32_t op,uint32_t d,uint32_t block,uint32_t w,uint32_t h,uint32_t beta,uint32_t tc,
 const elite_sao_params *p,size_t pc,const uint16_t *in,uint16_t *out,size_t count,uint16_t *scratch,size_t sn,uint32_t *changed){
 switch(op){
 case 0:return elite_hevc_sao_plane(in,count,out,count,w,h,d,p,scratch,sn,changed);
 case 1:return elite_hevc_sao_grid(in,count,out,count,w,h,d,block,p,pc,scratch,sn,changed);
 case 2:return elite_hevc_deblock_luma_edge(in,count,out,count,d,beta,tc,changed);
 default:return elite_hevc_deblock_chroma_edge(in,count,out,count,d,tc,changed);
 }
}
static void invalid_checks(void){
 uint16_t in[32]={0},out[32],scratch[32];for(size_t i=0;i<32;i++)out[i]=65535;
 uint32_t changed=123456U;elite_sao_params off={ELITE_SAO_OFF,0,0,0,0,0},bad=off;
 if(elite_hevc_sao_plane(NULL,16,out,16,4,4,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("null input",0,0);
 if(elite_hevc_sao_plane(in,16,NULL,16,4,4,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("null output",0,0);
 if(elite_hevc_sao_plane(in,16,out,15,4,4,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("geometry",0,0);
 if(elite_hevc_sao_plane(in,16,out,16,UINT32_MAX,UINT32_MAX,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("overflow geometry",0,0);
 if(elite_hevc_sao_plane(in,16,out,16,4,4,9,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("depth",0,0);
 if(elite_hevc_sao_grid(in,16,out,16,4,4,8,3,&off,1,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("CTU block",0,0);
 if(elite_hevc_sao_grid(in,16,out,16,4,4,8,4,&off,0,NULL,0,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("grid count",0,0);
 bad.type=3;if(elite_hevc_sao_plane(in,16,out,16,4,4,8,&bad,NULL,0,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("unknown SAO type",0,0);
 bad=off;bad.type=ELITE_SAO_BAND;bad.position=32;if(elite_hevc_sao_plane(in,16,out,16,4,4,8,&bad,NULL,0,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("band pos",0,0);
 bad.position=31;bad.offset0=8;if(elite_hevc_sao_plane(in,16,out,16,4,4,8,&bad,NULL,0,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("band offset",0,0);
 bad=off;bad.type=ELITE_SAO_EDGE;bad.position=4;if(elite_hevc_sao_plane(in,16,out,16,4,4,10,&bad,NULL,0,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("edge pos",0,0);
 bad.position=3;bad.offset2=1;if(elite_hevc_sao_plane(in,16,out,16,4,4,10,&bad,NULL,0,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("edge sign",0,0);
 if(elite_hevc_sao_plane(in,16,in,16,4,4,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_SCRATCH_REQUIRED)fail("alias scratch absent",0,0);
 if(elite_hevc_sao_plane(in,16,in,16,4,4,8,&off,in,16,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("alias scratch overlap",0,0);
 if(elite_hevc_sao_plane(in,16,out,16,4,4,8,&off,scratch,15,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("scratch length",0,0);
 in[15]=256;if(elite_hevc_sao_plane(in,16,out,16,4,4,8,&off,NULL,0,&changed)!=ELITE_LOOPFILTER_SAMPLE_RANGE)fail("full input range",0,0);
 if(elite_hevc_deblock_luma_edge(in,32,out,32,8,65,1,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("beta range",0,0);
 if(elite_hevc_deblock_chroma_edge(in,32,out,32,8,25,&changed)!=ELITE_LOOPFILTER_PARAMETER_RANGE)fail("tc range",0,0);
 if(elite_hevc_deblock_luma_edge(in,32,out,32,8,64,24,&changed)!=ELITE_LOOPFILTER_SAMPLE_RANGE)fail("edge sample range",0,0);
 if(elite_hevc_deblock_luma_edge(in,31,out,32,10,64,24,&changed)!=ELITE_LOOPFILTER_INVALID_ARGUMENT)fail("edge size",0,0);
 if(changed!=123456U)fail("invalid changed modified",0,0);
 for(size_t i=0;i<32;i++)if(out[i]!=65535)fail("invalid output modified",0,i);
}
int main(int argc,char **argv){
 if(argc<2||argc>3||(argc==3&&strcmp(argv[2],"real")!=0)){fputs("usage: reference_runner fixture.elm [real]\n",stderr);return 2;}
 int real=argc==3;
 FILE *f=NULL;
#if defined(_MSC_VER)
 if(fopen_s(&f,argv[1],"rb")!=0)f=NULL;
#else
 f=fopen(argv[1],"rb");
#endif
 if(!f)fail("cannot open fixture",0,0);
 if(u8(f)!='E'||u8(f)!='L'||u8(f)!='M'||u8(f)!='3')fail("magic",0,0);
 uint32_t records=u32(f);
 if(records==0||records>1000000)fail("record count",0,0);
 uint32_t modes[4]={0},active[4]={0},alias=0,unmodified=0;
 uint32_t sao_coverage[2][3][32]={0},grid_coverage[2][5]={0};
 uint64_t samples=0,changed_total=0,digest=UINT64_C(14695981039346656037);
 for(uint32_t r=0;r<records;r++){
  uint32_t op=u8(f),depth=u8(f),block=u8(f),reserved=u8(f);
  uint32_t w=u32(f),h=u32(f),beta=u32(f),tc=u32(f),changed_expected=u32(f),pc=u32(f);
  unsigned di=depth==8?0:1;
  if(op>3||reserved||!w||!h||(uint64_t)w*h>UINT64_C(2100000)||(depth!=8&&depth!=10)||pc>2100000)fail("record geometry",r,0);
  if(op>=2&&(w!=8||h!=4||pc!=0||block!=0))fail("edge record geometry",r,0);
  if(op==0&&(pc!=1||block!=0))fail("standalone geometry",r,0);
  if(op==1&&((block<4||block>64||(block&(block-1))!=0)||pc!=((w-1)/block+1)*((h-1)/block+1)))fail("grid geometry",r,0);
  elite_sao_params *params=pc?(elite_sao_params *)malloc((size_t)pc*sizeof(elite_sao_params)):NULL;
  if(pc&&!params)fail("alloc params",r,0);
  for(uint32_t i=0;i<pc;i++){
   elite_sao_params p;p.type=u32(f);p.position=u32(f);p.offset0=i32(f);p.offset1=i32(f);p.offset2=i32(f);p.offset3=i32(f);params[i]=p;
   if(op==0&&p.type<3&&p.position<32)sao_coverage[di][p.type][p.position]++;
  }
  if(op==1){unsigned bi=block==4?0:block==8?1:block==16?2:block==32?3:4;grid_coverage[di][bi]++;}
  uint32_t count=u32(f);
  if(count!=w*h||changed_expected>count)fail("sample count mismatch",r,0);
  size_t n=(size_t)count,bytes=n*sizeof(uint16_t);
  uint16_t *in=(uint16_t *)malloc(bytes),*ex=(uint16_t *)malloc(bytes),*guard=(uint16_t *)malloc((n+2)*sizeof(uint16_t));
  if(!in||!ex||!guard)fail("alloc",r,0);
  uint64_t source_hash=UINT64_C(14695981039346656037);
  for(size_t i=0;i<n;i++){in[i]=u16(f);source_hash=hash_sample(source_hash,in[i]);}
  for(size_t i=0;i<n;i++)ex[i]=u16(f);
  for(size_t i=0;i<n+2;i++)guard[i]=65535;
  uint32_t actual_changed=UINT32_MAX;
  if(apply(op,depth,block,w,h,beta,tc,params,pc,in,guard+1,n,NULL,0,&actual_changed)!=ELITE_LOOPFILTER_OK)fail("valid record rejected",r,0);
  if(guard[0]!=65535||guard[n+1]!=65535)fail("output canary",r,0);
  if(actual_changed!=changed_expected)fail("changed-count mismatch",r,0);
  uint64_t after=UINT64_C(14695981039346656037);
  for(size_t i=0;i<n;i++){
   if(guard[i+1]!=ex[i])fail("Java sample mismatch",r,i);
   digest=hash_sample(digest,guard[i+1]);after=hash_sample(after,in[i]);
  }
  if(after!=source_hash)fail("source mutated",r,0);
  unmodified+=actual_changed==0;active[op]+=actual_changed!=0;modes[op]++;samples+=n;changed_total+=actual_changed;
  if(r%17==0||op<2){
   uint16_t *a=(uint16_t *)malloc((n+1)*sizeof(uint16_t));
   uint16_t *scratch=op<2?(uint16_t *)malloc(bytes):NULL;
   if(!a||(op<2&&!scratch))fail("alias alloc",r,0);
   memcpy(a,in,bytes);a[n]=65535;
   uint32_t c=UINT32_MAX;
   if(apply(op,depth,block,w,h,beta,tc,params,pc,a,a,n,scratch,scratch?n:0,&c)!=ELITE_LOOPFILTER_OK||c!=changed_expected||memcmp(a,ex,bytes)!=0||a[n]!=65535)fail("exact alias",r,0);
   memcpy(a,in,bytes);a[n]=65535;
   if(apply(op,depth,block,w,h,beta,tc,params,pc,a,a+1,n,scratch,scratch?n:0,&c)!=ELITE_LOOPFILTER_OK||c!=changed_expected||memcmp(a+1,ex,bytes)!=0||a[0]!=in[0])fail("partial alias",r,0);
   free(scratch);free(a);alias++;
  }
  free(in);free(ex);free(guard);free(params);
 }
 if(fgetc(f)!=EOF||ferror(f))fail("trailing data",0,0);
 fclose(f);
 if(!real){
  for(unsigned d=0;d<2;d++){
   if(!sao_coverage[d][0][0])fail("SAO OFF coverage",0,0);
   for(unsigned p=0;p<32;p++)if(!sao_coverage[d][1][p])fail("band coverage",0,p);
   for(unsigned p=0;p<4;p++)if(!sao_coverage[d][2][p])fail("edge coverage",0,p);
   for(unsigned b=0;b<5;b++)if(!grid_coverage[d][b])fail("block coverage",0,b);
  }
  for(unsigned op=0;op<4;op++)if(!modes[op]||!active[op])fail("active mode coverage",0,op);
  if(!unmodified)fail("unchanged case coverage",0,0);
 }
 invalid_checks();
 printf("PASS portable C loopfilter: %" PRIu32 " records, %" PRIu64 " exact samples, plane=%" PRIu32 " grid=%" PRIu32 " luma=%" PRIu32 " chroma=%" PRIu32 ", changed=%" PRIu64 ", alias=%" PRIu32 ", output FNV1a64=%016" PRIx64 "%s\n",records,samples,modes[0],modes[1],modes[2],modes[3],changed_total,alias,digest,real?", real synthetic decode trace":"; coverage, boundaries and invalid guards exact");
 return 0;
}
