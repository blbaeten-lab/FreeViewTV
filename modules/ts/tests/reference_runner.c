#include "elite_original_ts.h"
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
static void eq(uint64_t actual,uint64_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRIu64 " expected %" PRIu64 "\n",actual,expected);fail("numeric comparison");}for(unsigned k=0;k<8;k++){digest^=(actual>>(56u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static uint64_t hash(const uint8_t *p,size_t n){uint64_t h=UINT64_C(14695981039346656037);for(size_t i=0;i<n;i++){h^=p[i];h*=UINT64_C(1099511628211);}return h;}
/* C-specific aggregate pending cap, nine independent active streams.
 * 8*4MiB exactly fills the aggregate allowance; ninth must fail closed.
 * Input is procedural zero bytes, not media, and no PES is ever emitted. */
static void pending_cap_gate(void){
 const size_t per=4u*1024u*1024u,per_packets=(per+183u)/184u;
 const size_t count=2u+9u*per_packets,n=count*188u;
 uint8_t *a=calloc(n,1u);REQUIRE(a);
 uint8_t pat[]={0x47,0x40,0,0x10,0,0,0xb0,13,0,1,0xc1,0,0,0,1,0xe0,100,0,0,0,0};
 memcpy(a,pat,sizeof(pat));
 uint8_t *p=a+188u;p[0]=0x47;p[1]=0x40;p[2]=100;p[3]=0x10;p[4]=0;
 p[5]=2;p[6]=0xb0;p[7]=58;p[8]=0;p[9]=1;p[10]=0xc1;p[11]=0;p[12]=0;p[13]=0xe1;p[14]=0;p[15]=0xf0;p[16]=0;
 for(unsigned i=0;i<9;i++){size_t j=17u+5u*i;p[j]=0x24;p[j+1u]=0xe1;p[j+2u]=(uint8_t)i;p[j+3u]=0xf0;p[j+4u]=0;}
 size_t at=2u;
 for(unsigned i=0;i<9;i++){
  size_t left=per;
  for(size_t j=0;j<per_packets;j++){
   p=a+at++*188u;p[0]=0x47;p[1]=(uint8_t)(1u|(j==0?64u:0u));p[2]=(uint8_t)i;
   size_t len=left<184u?left:184u;left-=len;
   p[3]=(uint8_t)((len==184u?0x10u:0x30u)|(j&15u));if(len!=184u)p[4]=(uint8_t)(183u-len);
  }
  REQUIRE(left==0);
 }
 REQUIRE(at==count);
 size_t sc=99,pc=99,used=99;
 REQUIRE(elite_ts_demux(a,n,NULL,0,NULL,0,NULL,0,&sc,&pc,&used)==ELITE_TS_CAPACITY&&sc==0&&pc==0&&used==0);
 free(a);puts("PASS extra aggregate pending cap: ninth active 4MiB stream rejected");
}
int main(int argc,char **argv){
 REQUIRE(argc==2);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d36u);
 uint32_t valid=0,bad=0,total=0,capacity=0,headers=0,bytes=0;
 for(;;){
  uint32_t n=u32(f);if(n==UINT32_MAX)break;record++;
  REQUIRE(n<=64u*1024u*1024u);
  uint8_t *data=malloc(n?n:1u),*arena=malloc(n?n:1u);REQUIRE(data&&arena&&fread(data,1,n,f)==n);
  uint32_t attempts=u32(f);
  for(uint32_t h=0;h<attempts;h++){
   uint32_t offset=u32(f),expected=u32(f);elite_ts_header a={0,0,0,-99};
   int code=elite_ts_packet_header(data,n,offset,&a);eq((uint32_t)code,expected);headers++;
   if(!code){eq(a.pid,u32(f));eq(a.continuity,u32(f));eq(a.start,u32(f));eq((uint64_t)a.payload_offset,u64(f));}
   else REQUIRE(a.payload_offset==-99);
  }
  size_t pcap=n/188u,sc=99,pc=99,used=99;
  elite_ts_stream streams[8192];elite_ts_pes *packets=malloc((pcap?pcap:1u)*sizeof(*packets));REQUIRE(packets);
  uint32_t expected=u32(f);int code=elite_ts_demux(data,n,streams,8192,packets,pcap,arena,n,&sc,&pc,&used);eq((uint32_t)code,expected);
  if(code){REQUIRE(code==ELITE_TS_MALFORMED&&sc==0&&pc==0&&used==0);bad++;}
  else{
   valid++;eq(sc,u32(f));
   for(size_t i=0;i<sc;i++){eq(streams[i].pid,u32(f));eq(streams[i].stream_type,u32(f));}
   eq(pc,u32(f));total+=(uint32_t)pc;size_t at=0;
   for(size_t i=0;i<pc;i++){
    elite_ts_pes p=packets[i];eq(p.pid,u32(f));eq(p.stream_type,u32(f));eq((uint64_t)p.pts90k,u64(f));eq(p.finish_phase,u32(f));eq(p.size,u32(f));
    REQUIRE(p.payload_offset==at&&p.size<=used-at);eq(hash(arena+at,p.size),u64(f));at+=p.size;bytes+=p.size;
   }
   REQUIRE(at==used);
   size_t a=99,b=99,c=99;
   if(sc){REQUIRE(elite_ts_demux(data,n,streams,sc-1u,packets,pcap,arena,n,&a,&b,&c)==ELITE_TS_CAPACITY&&a==0&&b==0&&c==0);capacity++;}
   if(pc){a=99;b=99;c=99;REQUIRE(elite_ts_demux(data,n,streams,8192,packets,pc-1u,arena,n,&a,&b,&c)==ELITE_TS_CAPACITY&&a==0&&b==0&&c==0);capacity++;}
   if(used){a=99;b=99;c=99;REQUIRE(elite_ts_demux(data,n,streams,8192,packets,pcap,arena,used-1u,&a,&b,&c)==ELITE_TS_CAPACITY&&a==0&&b==0&&c==0);capacity++;}
  }
  free(packets);free(data);free(arena);
 }
 REQUIRE(fgetc(f)==EOF);fclose(f);
 size_t a=99,b=99,c=99;REQUIRE(elite_ts_demux(NULL,0,NULL,0,NULL,0,NULL,0,&a,&b,&c)==ELITE_TS_ARGUMENT&&a==0&&b==0&&c==0);
 pending_cap_gate();
 printf("records=%" PRIu32 " valid=%" PRIu32 " malformed=%" PRIu32 " PES=%" PRIu32 " bytes=%" PRIu32 " headers=%" PRIu32 " capacity=%" PRIu32 " output FNV1a64=%016" PRIx64 "\n",record,valid,bad,total,bytes,headers,capacity,digest);
 return 0;
}
