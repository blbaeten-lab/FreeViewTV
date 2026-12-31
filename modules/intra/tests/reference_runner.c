#include "elite_original_intra.h"
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <inttypes.h>
static void fail(const char *why,uint32_t r,size_t i){fprintf(stderr,"FAIL %s record=%" PRIu32 " sample=%zu\n",why,r,i);exit(1);}
static uint8_t u8(FILE *f){int v=fgetc(f);if(v==EOF)fail("truncated",0,0);return (uint8_t)v;}
static uint16_t u16(FILE *f){uint16_t v=(uint16_t)((uint16_t)u8(f)<<8);return (uint16_t)(v|u8(f));}
static uint32_t u32(FILE *f){uint32_t v=0;for(unsigned i=0;i<4;i++)v=(v<<8)|u8(f);return v;}
static int32_t s16(FILE *f){uint16_t v=u16(f);return v>=32768U?(int32_t)v-65536:(int32_t)v;}
static int32_t s32(FILE *f){uint32_t v=u32(f);return v<=(uint32_t)INT32_MAX?(int32_t)v:(int32_t)((int64_t)v-INT64_C(4294967296));}
static uint64_t hashword(uint64_t h,uint16_t v){h=(h^(uint8_t)(v>>8))*UINT64_C(1099511628211);return (h^(uint8_t)v)*UINT64_C(1099511628211);}
static void invalid_checks(void){
 uint16_t t[9]={0},l[9]={0},out[32],left[9];
 for(unsigned i=0;i<32;i++)out[i]=65535;
 for(unsigned i=0;i<9;i++)left[i]=65535;
 elite_intra_stats s={123456U,765432U};
 if(elite_hevc_intra_predict(NULL,9,l,9,4,8,0,out,16)!=ELITE_INTRA_INVALID_ARGUMENT)fail("null ref",0,0);
 if(elite_hevc_intra_predict(t,8,l,9,4,8,0,out,16)!=ELITE_INTRA_INVALID_ARGUMENT)fail("ref count",0,0);
 if(elite_hevc_intra_predict(t,9,l,9,4,8,0,out,15)!=ELITE_INTRA_INVALID_ARGUMENT)fail("out count",0,0);
 if(elite_hevc_intra_predict(t,9,l,9,4,9,0,out,16)!=ELITE_INTRA_INVALID_ARGUMENT)fail("depth",0,0);
 if(elite_hevc_intra_predict(t,9,l,9,5,8,0,out,16)!=ELITE_INTRA_INVALID_ARGUMENT)fail("block",0,0);
 if(elite_hevc_intra_predict(t,9,l,9,4,8,35,out,16)!=ELITE_INTRA_INVALID_ARGUMENT)fail("mode",0,0);
 l[0]=1;if(elite_hevc_intra_predict(t,9,l,9,4,8,0,out,16)!=ELITE_INTRA_REFERENCE_MISMATCH)fail("corner mismatch",0,0);
 l[0]=0;t[8]=256;if(elite_hevc_intra_predict(t,9,l,9,4,8,0,out,16)!=ELITE_INTRA_SAMPLE_RANGE)fail("sample range",0,0);
 t[8]=0;
 if(elite_hevc_intra_predict_filtered(t,9,l,9,4,8,0,2,0,out,16,&s)!=ELITE_INTRA_INVALID_ARGUMENT)fail("luma flag",0,0);
 if(elite_hevc_intra_predict_filtered(t,9,l,9,4,8,0,1,2,out,16,&s)!=ELITE_INTRA_INVALID_ARGUMENT)fail("strong flag",0,0);
 uint16_t pix[64];uint8_t ready[64]={0};for(unsigned i=0;i<64;i++)pix[i]=65535;
 if(elite_hevc_intra_references(pix,63,ready,64,8,8,1,1,4,8,out,9,left,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("plane length",0,0);
 if(elite_hevc_intra_references(pix,64,ready,63,8,8,1,1,4,8,out,9,left,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("ready length",0,0);
 if(elite_hevc_intra_references(pix,64,ready,64,UINT32_MAX,UINT32_MAX,1,1,4,8,out,9,left,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("plane overflow",0,0);
 if(elite_hevc_intra_references(pix,64,ready,64,8,8,5,1,4,8,out,9,left,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("outside block",0,0);
 if(elite_hevc_intra_references(pix,64,ready,64,8,8,1,1,4,8,out,9,out+1,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("overlapping refs",0,0);
 ready[0]=2;if(elite_hevc_intra_references(pix,64,ready,64,8,8,1,1,4,8,out,9,left,9)!=ELITE_INTRA_INVALID_ARGUMENT)fail("ready flag",0,0);
 ready[0]=1;if(elite_hevc_intra_references(pix,64,ready,64,8,8,1,1,4,8,out,9,left,9)!=ELITE_INTRA_SAMPLE_RANGE)fail("available high sample",0,0);
 for(unsigned i=0;i<32;i++)if(out[i]!=65535)fail("invalid output changed",0,i);
 for(unsigned i=0;i<9;i++)if(left[i]!=65535)fail("invalid secondary output changed",0,i);
 if(s.strong_filtered!=123456U||s.strong_changed!=765432U)fail("invalid stats changed",0,0);
 ready[0]=0;
 if(elite_hevc_intra_references(pix,64,ready,64,8,8,1,1,4,8,out,9,left,9)!=ELITE_INTRA_OK)fail("all unready sentinels",0,0);
 for(unsigned i=0;i<9;i++)if(out[i]!=128||left[i]!=128)fail("sentinel substitution midpoint",0,i);
}
static uint32_t raw_cov[2][4][35],filtered_cov[2][4][35][2][2],ring_cov[2][4][35];
int main(int argc,char **argv){
 if(argc<2||argc>3||(argc==3&&strcmp(argv[2],"real")!=0)){fputs("usage: reference_runner fixture.elm [real]\n",stderr);return 2;}
 int real=argc==3;FILE *f=NULL;
#if defined(_MSC_VER)
 if(fopen_s(&f,argv[1],"rb")!=0)f=NULL;
#else
 f=fopen(argv[1],"rb");
#endif
 if(!f)fail("open fixture",0,0);
 if(u8(f)!='E'||u8(f)!='L'||u8(f)!='M'||u8(f)!='4')fail("magic",0,0);
 uint32_t records=u32(f);
 if(!records||records>1000000||(!real&&records!=12880))fail("record count",0,0);
 uint64_t samples=0,digest=UINT64_C(14695981039346656037),strong_blocks=0,strong_changed=0,refs_checked=0;
 uint32_t modes[3]={0},aliases=0,missing=0,ref_aliases=0;
 uint16_t guard[1026],expected[1024],top[65],left[65],rt[65],rl[65],alias[1025];
 for(uint32_t r=0;r<records;r++){
  uint32_t type=u8(f),n=u8(f),d=u8(f),mode=u8(f),luma=u8(f),strong=u8(f),reserved0=u8(f),reserved1=u8(f);
  uint32_t w=u32(f),h=u32(f);int32_t x=s32(f),y=s32(f);uint32_t sf=u32(f),sc=u32(f),nr=u32(f);
  unsigned ni=n==4?0:n==8?1:n==16?2:n==32?3:4,di=d==8?0:d==10?1:2;
  if(type>2||ni==4||di==2||mode>34||luma>1||strong>1||reserved0||reserved1||nr!=(type==2?4*n+1:0))fail("fixture geometry",r,0);
  if(type<2&&(w||h||x||y))fail("unexpected picture geometry",r,0);
  if(type==0&&(luma||strong||sf||sc))fail("raw params",r,0);
  size_t len=(size_t)2*n+1,count=(size_t)n*n;
  int32_t ring[129];for(uint32_t i=0;i<nr;i++){ring[i]=s16(f);if(ring[i]< -1||ring[i]>(int32_t)((1U<<d)-1))fail("ring range",r,i);missing+=ring[i]<0;}
  for(size_t i=0;i<len;i++)top[i]=u16(f);
  for(size_t i=0;i<len;i++)left[i]=u16(f);
  for(size_t i=0;i<count;i++)expected[i]=u16(f);
  if(type==0)raw_cov[di][ni][mode]++;else if(type==1)filtered_cov[di][ni][mode][luma][strong]++;else{
   ring_cov[di][ni][mode]++;
   if(!w||!h||x<0||y<0||(uint64_t)w*h>UINT64_C(16777216)||(uint64_t)x+n>w||(uint64_t)y+n>h)fail("picture geometry",r,0);
   size_t pc=(size_t)w*h;uint16_t *pix=(uint16_t *)malloc(pc*sizeof(uint16_t));uint8_t *ready=(uint8_t *)calloc(pc,sizeof(uint8_t));
   if(!pix||!ready)fail("alloc picture",r,0);
   for(size_t i=0;i<pc;i++)pix[i]=65535;
   for(uint32_t i=0;i<nr;i++){
    int64_t rx=i<=2*n?(int64_t)x-1:(int64_t)x+i-2*(int64_t)n-1;
    int64_t ry=i<2*n?(int64_t)y+2*(int64_t)n-1-i:(int64_t)y-1;
    if(ring[i]>=0){
     if(rx<0||ry<0||rx>=(int64_t)w||ry>=(int64_t)h)fail("available out-of-picture",r,i);
     size_t j=(size_t)ry*w+(size_t)rx;ready[j]=1;pix[j]=(uint16_t)ring[i];
    }
   }
   uint64_t before=UINT64_C(14695981039346656037);for(size_t i=0;i<pc;i++)before=hashword(hashword(before,pix[i]),ready[i]);
   if(elite_hevc_intra_references(pix,pc,ready,pc,w,h,x,y,n,d,rt,len,rl,len)!=ELITE_INTRA_OK||
      memcmp(rt,top,len*sizeof(uint16_t))!=0||memcmp(rl,left,len*sizeof(uint16_t))!=0)fail("reference substitution mismatch",r,0);
   uint64_t after=UINT64_C(14695981039346656037);for(size_t i=0;i<pc;i++)after=hashword(hashword(after,pix[i]),ready[i]);
   if(before!=after)fail("source changed",r,0);
   if(r%17==0&&pc>=len*2){
    if(elite_hevc_intra_references(pix,pc,ready,pc,w,h,x,y,n,d,pix,len,pix+len,len)!=ELITE_INTRA_OK||
       memcmp(pix,top,len*sizeof(uint16_t))!=0||memcmp(pix+len,left,len*sizeof(uint16_t))!=0)fail("reference output overlap input",r,0);
    ref_aliases++;
   }
   refs_checked+=2*len;free(ready);free(pix);
  }
  for(size_t i=0;i<count+2;i++)guard[i]=65535;
  elite_intra_stats stats={0,0};int32_t st;
  if(type==0)st=elite_hevc_intra_predict(top,len,left,len,n,d,mode,guard+1,count);
  else st=elite_hevc_intra_predict_filtered(top,len,left,len,n,d,mode,luma,strong,guard+1,count,&stats);
  if(st!=ELITE_INTRA_OK||stats.strong_filtered!=sf||stats.strong_changed!=sc)fail("prediction rejected or strong counters differ",r,0);
  if(guard[0]!=65535||guard[count+1]!=65535)fail("out canary",r,0);
  for(size_t i=0;i<count;i++){if(guard[i+1]!=expected[i])fail("Java prediction mismatch",r,i);digest=hashword(digest,guard[i+1]);}
  if(r%11==0){
   memcpy(alias,top,len*sizeof(uint16_t));elite_intra_stats as={0,0};
   if(type==0)st=elite_hevc_intra_predict(alias,len,left,len,n,d,mode,alias,count);
   else st=elite_hevc_intra_predict_filtered(alias,len,left,len,n,d,mode,luma,strong,alias,count,&as);
   if(st!=ELITE_INTRA_OK||as.strong_filtered!=sf||as.strong_changed!=sc||memcmp(alias,expected,count*sizeof(uint16_t))!=0)fail("exact alias prediction",r,0);
   memcpy(alias,top,len*sizeof(uint16_t));uint16_t canary=alias[0];as.strong_filtered=as.strong_changed=0;
   if(type==0)st=elite_hevc_intra_predict(alias,len,left,len,n,d,mode,alias+1,count);
   else st=elite_hevc_intra_predict_filtered(alias,len,left,len,n,d,mode,luma,strong,alias+1,count,&as);
   if(st!=ELITE_INTRA_OK||alias[0]!=canary||as.strong_filtered!=sf||as.strong_changed!=sc||memcmp(alias+1,expected,count*sizeof(uint16_t))!=0)fail("partial alias prediction",r,0);
   aliases++;
  }
  samples+=count;strong_blocks+=sf;strong_changed+=sc;modes[type]++;
 }
 if(fgetc(f)!=EOF||ferror(f))fail("trailing fixture data",0,0);
 fclose(f);
 if(!real){
  for(unsigned d=0;d<2;d++)for(unsigned n=0;n<4;n++)for(unsigned m=0;m<35;m++){
   if(raw_cov[d][n][m]!=8||ring_cov[d][n][m]!=6)fail("raw/ring coverage",0,m);
   for(unsigned l=0;l<2;l++)for(unsigned s=0;s<2;s++)if(filtered_cov[d][n][m][l][s]!=8)fail("filtered flags coverage",0,m);
  }
  if(!strong_blocks||!strong_changed||!missing||!refs_checked)fail("strong/sentinel coverage",0,0);
  if(samples!=UINT64_C(4379200))fail("sample count",0,0);
 }
 invalid_checks();
 printf("PASS portable C intra: %" PRIu32 " records, %" PRIu64 " exact prediction samples, raw=%" PRIu32 " filtered=%" PRIu32 " ring=%" PRIu32 ", reference samples=%" PRIu64 ", strong blocks=%" PRIu64 ", strong changed=%" PRIu64 ", sentinel=%" PRIu32 ", alias=%" PRIu32 ", reference alias=%" PRIu32 ", output FNV1a64=%016" PRIx64 "%s\n",records,samples,modes[0],modes[1],modes[2],refs_checked,strong_blocks,strong_changed,missing,aliases,ref_aliases,digest,real?", real synthetic decode trace":"; all modes/depths/sizes/flags and invalid guards");
 return 0;
}
