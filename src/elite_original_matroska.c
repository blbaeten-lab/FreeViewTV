#include "elite_original_matroska.h"
#include <string.h>
#include <limits.h>
#define PACKET_MAX (32u*1024u*1024u)
#define PRIVATE_MAX (4u*1024u*1024u)
#define BAD ELITE_MKV_MALFORMED
#define TRY(x) do{int result=(x);if(result)return result;}while(0)
typedef struct {uint64_t n;unsigned bytes;int unknown;} vint_value;
typedef struct {uint64_t id;size_t start,end;} elem;
typedef struct {const uint8_t *d;size_t size;uint32_t elements;
 uint64_t scale;elite_mkv_track *tracks;size_t tc,tcap;
 elite_mkv_packet *packets;size_t pc,pcap;} parser;
static int vint(parser *s,size_t p,size_t end,int id,vint_value *v){
 if(p>=end)return BAD;
 unsigned a=s->d[p],m=128u,n=1;
 while(m&&(a&m)==0u){m>>=1;n++;}
 if(!m||n>(id?4u:8u)||n>end-p)return BAD;
 uint64_t x=id?a:a&(m-1u);
 for(unsigned j=1;j<n;j++)x=(x<<8)|s->d[p+j];
 v->n=x;v->bytes=n;v->unknown=!id&&x==((UINT64_C(1)<<(7u*n))-1u);
 return 0;
}
static int element(parser *s,size_t p,size_t end,int segment,elem *e){
 if(++s->elements>3000000u)return BAD;
 vint_value i,z;TRY(vint(s,p,end,1,&i));TRY(vint(s,p+i.bytes,end,0,&z));
 size_t start=p+i.bytes+z.bytes;
 if(z.unknown&&!(segment&&i.n==UINT64_C(0x18538067)))return BAD;
 uint64_t len=z.unknown?(uint64_t)(end-start):z.n;
 if(len>(uint64_t)(end-start))return BAD;
 e->id=i.n;e->start=start;e->end=start+(size_t)len;return 0;
}
static int uint_value(parser *s,elem e,uint64_t *v){
 size_t n=e.end-e.start;if(n<1u||n>8u)return BAD;
 uint64_t x=0;
 for(size_t p=e.start;p<e.end;p++){if(x>((uint64_t)INT64_MAX>>8))return BAD;x=(x<<8)|s->d[p];}
 if(x>(uint64_t)INT64_MAX)return BAD;
 *v=x;return 0;
}
/* Parse exact integer IEEE binary32/64 rate by bit pattern, avoiding floating
 * environment/NaN conversion and UB. Original Java permits only 1..768000. */
static int audio_rate(parser *s,elem e,uint32_t *rate){
 size_t n=e.end-e.start;if(n!=4u&&n!=8u)return BAD;
 uint64_t u=0;for(size_t p=e.start;p<e.end;p++)u=(u<<8)|s->d[p];
 unsigned fraction=n==4u?23u:52u,ebits=n==4u?8u:11u,bias=n==4u?127u:1023u;
 if(u>>(fraction+ebits))return BAD;
 uint64_t exponent=(u>>fraction)&((UINT64_C(1)<<ebits)-1u);
 if(exponent<bias||exponent>bias+19u)return BAD;
 unsigned shift=fraction-(unsigned)(exponent-bias);
 uint64_t sig=(u&((UINT64_C(1)<<fraction)-1u))|(UINT64_C(1)<<fraction);
 if(sig&((UINT64_C(1)<<shift)-1u))return BAD;
 uint64_t x=sig>>shift;if(x<1u||x>768000u)return BAD;*rate=(uint32_t)x;return 0;
}
static int track(parser *s,elem e){
 elite_mkv_track t;memset(&t,0,sizeof(t));t.sample_rate=8000;t.channels=1;
 for(size_t p=e.start;p<e.end;){
  elem x;TRY(element(s,p,e.end,0,&x));uint64_t v;
  switch(x.id){
   case 0xd7:TRY(uint_value(s,x,&t.id));break;
   case 0x83:TRY(uint_value(s,x,&t.type));break;
   case 0x23e383:TRY(uint_value(s,x,&t.default_duration_ns));break;
   case 0x86:{size_t n=x.end-x.start;if(n>128u)return BAD;t.codec_size=0;memset(t.codec_utf8,0,sizeof(t.codec_utf8));
    for(size_t q=x.start;q<x.end;q++){uint8_t b=s->d[q];if(b<128u)t.codec_utf8[t.codec_size++]=b;else{t.codec_utf8[t.codec_size++]=0xef;t.codec_utf8[t.codec_size++]=0xbf;t.codec_utf8[t.codec_size++]=0xbd;}}break;}
   case 0x63a2:if(x.end-x.start>PRIVATE_MAX)return BAD;t.private_offset=x.start;t.private_size=(uint32_t)(x.end-x.start);break;
   case 0xe1:
    for(size_t q=x.start;q<x.end;){elem a;TRY(element(s,q,x.end,0,&a));
     if(a.id==0xb5){TRY(audio_rate(s,a,&t.sample_rate));}
     else if(a.id==0x9f){TRY(uint_value(s,a,&v));if(v<1u||v>32u)return BAD;t.channels=(uint32_t)v;}
     else if(a.id==0x6264){TRY(uint_value(s,a,&v));if(v<1u||v>64u)return BAD;t.bit_depth=(uint32_t)v;}
     q=a.end;}
    break;
   case 0x6d80:case 0x23314f:return BAD;
   default:break;
  }
  p=x.end;
 }
 if(t.id<1u||t.type<1u||!t.codec_size||s->tc>=64u)return BAD;
 for(size_t i=0;i<s->tc;i++)if(s->tracks[i].id==t.id)return BAD;
 if(s->tc>=s->tcap)return ELITE_MKV_CAPACITY;
 s->tracks[s->tc++]=t;return 0;
}
static int add64(int64_t a,int64_t b,int64_t *out){
 if((b>0&&a>INT64_MAX-b)||(b<0&&a<INT64_MIN-b))return BAD;
 *out=a+b;return 0;
}
static int scale64(int64_t a,uint64_t b,int64_t *out){
 if(b>(uint64_t)INT64_MAX)return BAD;
 int64_t d=(int64_t)b;
 if(d&&((a>0&&a>INT64_MAX/d)||(a<0&&a<INT64_MIN/d)))return BAD;
 *out=a*d;return 0;
}
static int block(parser *s,elem e,uint64_t time,int simple,int groupkey){
 vint_value id;TRY(vint(s,e.start,e.end,0,&id));size_t ti=0;
 while(ti<s->tc&&s->tracks[ti].id!=id.n)ti++;
 size_t p=e.start+id.bytes;
 if(ti==s->tc||e.end-p<3u)return BAD;
 elite_mkv_track *t=&s->tracks[ti];
 uint32_t raw=((uint32_t)s->d[p]<<8)|s->d[p+1];int32_t delta=raw<=32767u?(int32_t)raw:(int32_t)raw-65536;
 uint32_t flags=s->d[p+2];p+=3;
 uint32_t key=simple?(uint32_t)((flags&128u)!=0u):(uint32_t)groupkey,lace=(flags>>1)&3u;
 uint32_t sizes[256],count=1;int64_t stamp,ts;
 TRY(add64((int64_t)time,delta,&ts));TRY(scale64(ts,s->scale,&stamp));
 if(!lace){if(e.end-p>PACKET_MAX)return BAD;sizes[0]=(uint32_t)(e.end-p);}
 else {
  if(p>=e.end)return BAD;
  count=(uint32_t)s->d[p++]+1u;if(count<2u||!t->default_duration_ns)return BAD;
  if(lace==2u){size_t n=e.end-p;if(n%count||n/count>PACKET_MAX)return BAD;for(uint32_t j=0;j<count;j++)sizes[j]=(uint32_t)(n/count);}
  else {
   uint64_t sum=0;
   for(uint32_t j=0;j<count-1u;j++){
    int64_t n=0;
    if(lace==1u){unsigned a;do{if(p>=e.end)return BAD;a=s->d[p++];n+=(int64_t)a;if(n>(int64_t)PACKET_MAX)return BAD;}while(a==255u);}
    else {vint_value v;TRY(vint(s,p,e.end,0,&v));p+=v.bytes;n=j==0?(int64_t)v.n:(int64_t)sizes[j-1]+(int64_t)v.n-(int64_t)((UINT64_C(1)<<(7u*v.bytes-1u))-1u);}
    if(n<=0||n>(int64_t)PACKET_MAX)return BAD;
    sizes[j]=(uint32_t)n;sum+=(uint64_t)n;
   }
   if(sum>(uint64_t)(e.end-p))return BAD;
   uint64_t last=(uint64_t)(e.end-p)-sum;if(!last||last>PACKET_MAX)return BAD;sizes[count-1u]=(uint32_t)last;
  }
 }
 for(uint32_t j=0;j<count;j++){
  uint32_t n=sizes[j];if(!n||n>e.end-p||s->pc>=1000000u)return BAD;
  int64_t duration;TRY(scale64((int64_t)j,t->default_duration_ns,&duration));TRY(add64(stamp,duration,&ts));
  if(s->pc>=s->pcap)return ELITE_MKV_CAPACITY;
  elite_mkv_packet packet={(uint64_t)p,ts,n,(uint32_t)ti,key};
  s->packets[s->pc++]=packet;t->packet_count++;p+=n;
 }
 return p==e.end?0:BAD;
}
static int cluster(parser *s,elem e){
 uint64_t time=0;int found=0;
 for(size_t p=e.start;p<e.end;){elem x;TRY(element(s,p,e.end,0,&x));if(x.id==0xe7){if(found)return BAD;TRY(uint_value(s,x,&time));found=1;}p=x.end;}
 if(!found)return BAD;
 for(size_t p=e.start;p<e.end;){elem x;TRY(element(s,p,e.end,0,&x));
  if(x.id==0xa3){TRY(block(s,x,time,1,0));}
  else if(x.id==0xa0){elem b={0,0,0};int ref=0,have=0;for(size_t q=x.start;q<x.end;){elem y;TRY(element(s,q,x.end,0,&y));if(y.id==0xa1){if(have)return BAD;b=y;have=1;}if(y.id==0xfb)ref=1;q=y.end;}if(!have)return BAD;TRY(block(s,b,time,0,!ref));}
  p=x.end;
 }
 return 0;
}
static int parse(parser *s){
 elem header,seg={0,0,0};TRY(element(s,0,s->size,0,&header));if(header.id!=0x1a45dfa3u)return BAD;
 int doc=0,have=0;
 for(size_t p=header.start;p<header.end;){elem e;TRY(element(s,p,header.end,0,&e));if(e.id==0x4282){size_t n=e.end-e.start;if(n>32u)return BAD;doc=(n==8u&&!memcmp(s->d+e.start,"matroska",8))||(n==4u&&!memcmp(s->d+e.start,"webm",4));}p=e.end;}
 if(!doc)return BAD;
 for(size_t p=header.end;p<s->size;){elem e;TRY(element(s,p,s->size,1,&e));if(e.id==0x18538067u){if(have)return BAD;seg=e;have=1;}p=e.end;}
 if(!have)return BAD;
 int info=0,trackmeta=0;
 for(size_t p=seg.start;p<seg.end;){elem e;TRY(element(s,p,seg.end,0,&e));
  if(e.id==0x1549a966u){if(info)return BAD;info=1;for(size_t q=e.start;q<e.end;){elem x;TRY(element(s,q,e.end,0,&x));if(x.id==0x2ad7b1u){TRY(uint_value(s,x,&s->scale));if(!s->scale||s->scale>1000000000u)return BAD;}q=x.end;}}
  else if(e.id==0x1654ae6bu){if(trackmeta)return BAD;trackmeta=1;for(size_t q=e.start;q<e.end;){elem x;TRY(element(s,q,e.end,0,&x));if(x.id==0xae){TRY(track(s,x));}q=x.end;}}
  p=e.end;
 }
 if(!s->tc)return BAD;
 for(size_t p=seg.start;p<seg.end;){elem e;TRY(element(s,p,seg.end,0,&e));if(e.id==0x1f43b675u){TRY(cluster(s,e));}p=e.end;}
 return 0;
}
int elite_mkv_index(const uint8_t *data,size_t size,elite_mkv_track *tracks,size_t track_capacity,
 elite_mkv_packet *packets,size_t packet_capacity,size_t *track_count,size_t *packet_count){
 if(!track_count||!packet_count||track_count==packet_count)return ELITE_MKV_ARGUMENT;
 *track_count=0;*packet_count=0;
 if(!data||(!tracks&&track_capacity)||(!packets&&packet_capacity)||(uint64_t)size>(uint64_t)INT64_MAX)return ELITE_MKV_ARGUMENT;
 parser s={data,size,0,1000000u,tracks,0,track_capacity,packets,0,packet_capacity};
 int r=parse(&s);if(r)return r;*track_count=s.tc;*packet_count=s.pc;return 0;
}
int64_t elite_mkv_seek(const elite_mkv_packet *packets,size_t count,uint32_t track_index,int64_t target_ns){
 if((!packets&&count)||count>1000000u||track_index>=64u)return -1;
 int64_t best=-1,index=0,time=INT64_MIN;
 for(size_t j=0;j<count;j++)if(packets[j].track_index==track_index){if(packets[j].key&&packets[j].pts_ns<=target_ns&&packets[j].pts_ns>=time){best=index;time=packets[j].pts_ns;}index++;}
 return best;
}
