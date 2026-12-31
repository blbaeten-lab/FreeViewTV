#include "elite_original_matroska.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <string.h>
static uint64_t digest=UINT64_C(14695981039346656037);
static uint32_t record;
static void fail(const char *why){fprintf(stderr,"FAIL record %" PRIu32 ": %s\n",record,why);exit(1);}
#define REQUIRE(x) do{if(!(x))fail(#x);}while(0)
static uint32_t u32(FILE *f){uint8_t b[4];REQUIRE(fread(b,1,4,f)==4);return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static uint64_t u64(FILE *f){uint64_t a=u32(f);return (a<<32)|u32(f);}
static int64_t signed64(uint64_t u){return u<=(uint64_t)INT64_MAX?(int64_t)u:-(int64_t)(~u)-1;}
static void eq(uint64_t actual,uint64_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRIu64 " expected %" PRIu64 "\n",actual,expected);fail("numeric comparison");}for(unsigned k=0;k<8;k++){digest^=(actual>>(56u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static uint64_t hash(const uint8_t *p,size_t n){uint64_t h=UINT64_C(14695981039346656037);for(size_t i=0;i<n;i++){h^=p[i];h*=UINT64_C(1099511628211);}return h;}
static void bytes(FILE *f,const uint8_t *actual,size_t n){for(size_t i=0;i<n;i++){int x=fgetc(f);REQUIRE(x>=0);eq(actual[i],(uint64_t)x);}}
int main(int argc,char **argv){
 REQUIRE(argc==2);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d35u);
 static const int64_t seek[]={INT64_MIN,-10000000,-1,0,1,10,1000000,40000000,1000000000,INT64_MAX};
 uint32_t valid=0,bad=0,total=0,capacity=0;
 for(;;){
  uint32_t n=u32(f);if(n==UINT32_MAX)break;record++;
  REQUIRE(n<=64u*1024u*1024u);
  uint8_t *data=malloc(n?n:1u);REQUIRE(data&&fread(data,1,n,f)==n);
  size_t pcap=n<1000000u?n:1000000u,tc=99,pc=99;
  elite_mkv_track tracks[64];elite_mkv_packet *packets=malloc((pcap?pcap:1u)*sizeof(*packets));REQUIRE(packets);
  uint32_t expected=u32(f);int code=elite_mkv_index(data,n,tracks,64,packets,pcap,&tc,&pc);
  eq((uint32_t)code,expected);
  if(code){REQUIRE(code==ELITE_MKV_MALFORMED&&tc==0&&pc==0);bad++;}
  else{
   valid++;eq(tc,u32(f));eq(pc,u32(f));total+=(uint32_t)pc;
   for(size_t i=0;i<tc;i++){
    const elite_mkv_track *t=&tracks[i];
    eq(t->id,u64(f));eq(t->type,u64(f));eq(t->default_duration_ns,u64(f));
    eq(t->sample_rate,u32(f));eq(t->channels,u32(f));eq(t->bit_depth,u32(f));
    eq(t->codec_size,u32(f));bytes(f,t->codec_utf8,t->codec_size);
    eq(t->private_size,u32(f));REQUIRE(t->private_offset<=n&&t->private_size<=n-t->private_offset);bytes(f,data+(size_t)t->private_offset,t->private_size);
    eq(t->packet_count,u32(f));uint32_t count=0;
    for(size_t j=0;j<pc;j++)if(packets[j].track_index==i){
     const elite_mkv_packet *p=&packets[j];count++;
     eq(p->offset,u64(f));eq((uint64_t)p->pts_ns,u64(f));eq(p->size,u32(f));eq(p->key,u32(f));
     REQUIRE(p->offset<=n&&p->size<=n-p->offset);eq(hash(data+(size_t)p->offset,p->size),u64(f));
    }
    eq(count,t->packet_count);
    for(size_t k=0;k<sizeof(seek)/sizeof(seek[0]);k++){int64_t got=elite_mkv_seek(packets,pc,(uint32_t)i,seek[k]);uint32_t e=u32(f);eq((uint64_t)got,e==UINT32_MAX?UINT64_MAX:e);}
   }
   /* Physical encounter order and zero-copy exact bounds. */
   for(size_t j=0;j<pc;j++){REQUIRE(packets[j].track_index<tc);if(j)REQUIRE(packets[j].offset>=packets[j-1u].offset+packets[j-1u].size);}
   size_t a=99,b=99;
   REQUIRE(elite_mkv_index(data,n,tracks,tc-1u,packets,pcap,&a,&b)==ELITE_MKV_CAPACITY&&a==0&&b==0);capacity++;
   if(pc){a=99;b=99;REQUIRE(elite_mkv_index(data,n,tracks,64,packets,pc-1u,&a,&b)==ELITE_MKV_CAPACITY&&a==0&&b==0);capacity++;}
  }
  free(packets);free(data);
 }
 REQUIRE(fgetc(f)==EOF);fclose(f);
 size_t a=99,b=99;REQUIRE(elite_mkv_index(NULL,0,NULL,0,NULL,0,&a,&b)==ELITE_MKV_ARGUMENT&&a==0&&b==0);
 REQUIRE(elite_mkv_seek(NULL,1,0,signed64(0))==-1);
 printf("records=%" PRIu32 " valid=%" PRIu32 " malformed=%" PRIu32 " packets=%" PRIu32 " capacity=%" PRIu32 " output FNV1a64=%016" PRIx64 "\n",record,valid,bad,total,capacity,digest);
 return 0;
}
