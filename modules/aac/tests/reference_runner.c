#include "elite_original_aac.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <string.h>
static uint64_t digest=UINT64_C(14695981039346656037);
static uint32_t record,values,units,capacity;
static void fail(const char *why){fprintf(stderr,"FAIL record %" PRIu32 ": %s\n",record,why);exit(1);}
#define REQUIRE(x) do{if(!(x))fail(#x);}while(0)
static uint32_t u32(FILE *f){uint8_t b[4];REQUIRE(fread(b,1,4,f)==4);return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static uint64_t u64(FILE *f){uint64_t a=u32(f);return (a<<32)|u32(f);}
static int32_t i32(uint32_t u){return u<=INT32_MAX?(int32_t)u:-(int32_t)(~u)-1;}
static int64_t i64(uint64_t u){return u<=INT64_MAX?(int64_t)u:-(int64_t)(~u)-1;}
static void eq(uint64_t actual,uint64_t expected){if(actual!=expected){fprintf(stderr,"actual %" PRIu64 " expected %" PRIu64 "\n",actual,expected);fail("numeric");}for(unsigned k=0;k<8;k++){digest^=(actual>>(56u-8u*k))&255u;digest*=UINT64_C(1099511628211);}}
static uint64_t hash(const uint8_t *p,size_t n){uint64_t h=UINT64_C(14695981039346656037);for(size_t i=0;i<n;i++){h^=p[i];h*=UINT64_C(1099511628211);}return h;}
static uint8_t *blob(FILE *f,uint32_t *n){*n=u32(f);REQUIRE(*n<=8u*1024u*1024u+1u);uint8_t *b=malloc(*n?*n:1u);REQUIRE(b&&fread(b,1,*n,f)==*n);return b;}
static void cfg(FILE *f,const elite_aac_config *c){eq(c->sample_rate,u32(f));eq(c->channels,u32(f));eq(c->frequency_index,u32(f));eq(c->channel_config,u32(f));uint8_t asc[2];REQUIRE(elite_aac_config_bytes(c,asc)==0);for(unsigned j=0;j<2;j++){int x=fgetc(f);REQUIRE(x>=0);eq(asc[j],(uint64_t)x);}}
static void vals(FILE *f,const int32_t *out,size_t n){for(size_t j=0;j<n;j++){eq((uint32_t)out[j],u32(f));values++;}}
static void transport(FILE *f,uint32_t op){
 uint32_t n;uint8_t *data;elite_aac_config c={0,0,0,0};int code;
 if(op==0){data=blob(f,&n);code=elite_aac_config_parse(data,n,&c);eq((uint32_t)code,u32(f));if(!code)cfg(f,&c);free(data);return;}
 if(op==1){
  data=blob(f,&n);int64_t start=i64(u64(f));elite_aac_unit *list=malloc(4096u*sizeof(*list));REQUIRE(list);size_t count=99;
  code=elite_aac_adts(data,n,start,list,4096,&count);eq((uint32_t)code,u32(f));
  if(!code){eq(count,u32(f));for(size_t i=0;i<count;i++){elite_aac_unit *u=&list[i];cfg(f,&u->config);eq((uint64_t)u->pts_us,u64(f));eq(u->payload_offset,u64(f));eq(u->payload_size,u32(f));REQUIRE(u->payload_offset<=n&&u->payload_size<=n-u->payload_offset);eq(hash(data+(size_t)u->payload_offset,u->payload_size),u64(f));units++;}
   size_t check=99;REQUIRE(count&&elite_aac_adts(data,n,start,list,count-1u,&check)==ELITE_AAC_CAPACITY&&check==0);capacity++;
  }else REQUIRE(count==0);free(list);free(data);return;
 }
 uint32_t fi=u32(f),ch=u32(f);data=blob(f,&n);int64_t pts=i64(u64(f));uint8_t a[2]={(uint8_t)(16u|(fi>>1)),(uint8_t)(((fi&1u)<<7)|(ch<<3))};
 code=elite_aac_config_parse(a,2,&c);elite_aac_unit u;
 if(!code)code=elite_aac_raw_unit(&c,data,n,pts,&u);
 eq((uint32_t)code,u32(f));if(!code){cfg(f,&u.config);eq((uint64_t)u.pts_us,u64(f));eq(u.payload_size,u32(f));eq(hash(data,n),u64(f));REQUIRE(u.payload_offset==0);}free(data);
}
static void entropy(FILE *f){
 uint32_t count=u32(f);REQUIRE(count<=4097u);int32_t *codes=malloc((count?count:1u)*sizeof(*codes)),*length=malloc((count?count:1u)*sizeof(*length)),*symbols=malloc((count?count:1u)*sizeof(*symbols));REQUIRE(codes&&length&&symbols);
 for(uint32_t i=0;i<count;i++){codes[i]=i32(u32(f));length[i]=i32(u32(f));symbols[i]=i32(u32(f));}
 elite_aac_book *book=NULL;int code=elite_aac_book_create(codes,length,symbols,count,&book);eq((uint32_t)code,u32(f));free(codes);free(length);free(symbols);
 if(code){REQUIRE(!book);return;}
 uint32_t n;uint8_t *data=blob(f,&n);int32_t len=i32(u32(f));elite_aac_bits b;REQUIRE(elite_aac_bits_init(&b,data,n,len)==0);
 uint32_t mode=u32(f),argc=u32(f);REQUIRE(argc<=507u);int32_t args[507];for(uint32_t i=0;i<argc;i++)args[i]=i32(u32(f));int32_t out[1024]={0};size_t used=0;
 if(mode==0){REQUIRE(argc==0);code=elite_aac_book_decode(book,&b,out);used=1;}
 else if(mode==1){REQUIRE(argc>=3&&args[0]>=0&&args[1]>=0);used=(size_t)args[0]*(size_t)args[1];REQUIRE(used<=504u&&argc==used+3u);code=elite_aac_scales(&b,args+3,(uint32_t)args[0],(uint32_t)args[1],args[2],book,out,1024);}
 else if(mode==2){REQUIRE(argc==1);code=elite_aac_tuple(&b,args[0],book,out,1024);used=args[0]<=4?4u:2u;}
 else{REQUIRE(mode==3&&argc==2&&args[1]>=0);used=(size_t)args[1];code=elite_aac_band(&b,args[0],book,out,used);}
 eq((uint32_t)code,u32(f));eq(b.pos,u32(f));if(!code){eq(used,u32(f));REQUIRE(used<=1024u);vals(f,out,used);if(used&&(mode==1u||mode==2u)){elite_aac_bits again;REQUIRE(elite_aac_bits_init(&again,data,n,len)==0);out[0]=-99;int small=mode==1u?elite_aac_scales(&again,args+3,(uint32_t)args[0],(uint32_t)args[1],args[2],book,out,used-1u):elite_aac_tuple(&again,args[0],book,out,used-1u);REQUIRE(small==ELITE_AAC_CAPACITY&&again.pos==0&&out[0]==-99);capacity++;}}elite_aac_book_destroy(book);free(data);
}
static void geometry(FILE *f){
 uint32_t n;uint8_t *data=blob(f,&n);int32_t len=i32(u32(f));uint32_t lb=u32(f),sb=u32(f);elite_aac_bits b;REQUIRE(elite_aac_bits_init(&b,data,n,len)==0);
 elite_aac_geometry g;int code=elite_aac_geometry_read(&b,lb,sb,&g);eq((uint32_t)code,u32(f));eq(b.pos,u32(f));
 if(!code){eq(g.sequence,u32(f));eq(g.shape,u32(f));eq(g.max_sfb,u32(f));eq(g.group_count,u32(f));for(uint32_t j=0;j<g.group_count;j++)eq(g.group_lengths[j],u32(f));
  int32_t out[504];code=elite_aac_sections_read(&b,&g,out,504);eq((uint32_t)code,u32(f));eq(b.pos,u32(f));if(!code){size_t used=(size_t)g.group_count*g.max_sfb;vals(f,out,used);if(used){elite_aac_bits again;elite_aac_geometry gg;REQUIRE(elite_aac_bits_init(&again,data,n,len)==0&&elite_aac_geometry_read(&again,lb,sb,&gg)==0);uint32_t before=again.pos;out[0]=-99;REQUIRE(elite_aac_sections_read(&again,&gg,out,used-1u)==ELITE_AAC_CAPACITY&&again.pos==before&&out[0]==-99);capacity++;}}
 }free(data);
}
static void bitreads(FILE *f){
 uint32_t n;uint8_t *data=blob(f,&n);int32_t len=i32(u32(f));uint32_t count=u32(f);REQUIRE(count<=64u);int32_t ops[64];for(uint32_t i=0;i<count;i++)ops[i]=i32(u32(f));
 elite_aac_bits b;int code=elite_aac_bits_init(&b,data,n,len);eq((uint32_t)code,u32(f));
 if(!code)for(uint32_t i=0;i<count;i++){int32_t x=-99;code=elite_aac_bits_read(&b,ops[i],&x);eq((uint32_t)code,u32(f));eq(b.pos,u32(f));if(!code){eq((uint32_t)x,u32(f));values++;}else REQUIRE(x==-99);}
 free(data);
}
int main(int argc,char **argv){
 REQUIRE(argc==2);FILE *f=NULL;
#ifdef _MSC_VER
 REQUIRE(fopen_s(&f,argv[1],"rb")==0);
#else
 f=fopen(argv[1],"rb");
#endif
 REQUIRE(f&&u32(f)==0x454c4d38u);
 uint32_t counts[6]={0};
 for(;;){uint32_t op=u32(f);if(op==UINT32_MAX)break;record++;REQUIRE(op<6u);counts[op]++;if(op<=2u)transport(f,op);else if(op==3u)entropy(f);else if(op==4u)geometry(f);else bitreads(f);}
 REQUIRE(fgetc(f)==EOF);fclose(f);
 printf("records=%" PRIu32 " config=%" PRIu32 " batch=%" PRIu32 " raw=%" PRIu32 " entropy=%" PRIu32 " geometry=%" PRIu32 " bits=%" PRIu32 " values=%" PRIu32 " units=%" PRIu32 " capacity=%" PRIu32 " output FNV1a64=%016" PRIx64 "\n",record,counts[0],counts[1],counts[2],counts[3],counts[4],counts[5],values,units,capacity,digest);
 return 0;
}
