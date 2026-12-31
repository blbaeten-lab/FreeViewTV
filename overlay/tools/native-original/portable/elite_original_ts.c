#include "elite_original_ts.h"
#include <stdlib.h>
#include <string.h>
#include <limits.h>
#define PID_COUNT 8192u
#define PES_LIMIT (4u*1024u*1024u)
#define TOTAL_LIMIT (32u*1024u*1024u)
#define BAD ELITE_TS_MALFORMED
#define CAP ELITE_TS_CAPACITY
#define TRY(x) do{int result=(x);if(result)return result;}while(0)
typedef struct {uint8_t *data;size_t count,capacity;int active;} pending;
typedef struct {
 int32_t pmt,types[PID_COUNT],continuity[PID_COUNT];
 uint32_t order[PID_COUNT];size_t streams;
 pending pending_pid[PID_COUNT];size_t total;
 elite_ts_pes *packets;size_t pc,pcap;
 uint8_t *arena;size_t used,acap;
} reader;
int elite_ts_packet_header(const uint8_t *data,size_t size,size_t offset,elite_ts_header *out){
 if(!data||!out||size>(size_t)INT32_MAX)return ELITE_TS_ARGUMENT;
 if(offset>size||size-offset<188u||data[offset]!=0x47u)return BAD;
 uint32_t a=data[offset+1u],b=data[offset+3u],control=(b>>4)&3u;
 if((a&128u)||!control||(b&192u))return BAD;
 size_t pos=4u;if(control&2u){pos+=1u+data[offset+4u];if(pos>188u||(control==3u&&pos==188u)||(control==2u&&pos!=188u))return BAD;}
 elite_ts_header h={((a&31u)<<8)|data[offset+2u],b&15u,(uint32_t)((a&64u)!=0u),(control&1u)?(int64_t)(offset+pos):-1};
 *out=h;return 0;
}
static uint32_t pid(const uint8_t *a,size_t i){return (((uint32_t)a[i]&31u)<<8)|a[i+1u];}
static void drop(reader *r,uint32_t p){pending *b=&r->pending_pid[p];r->total-=b->count;free(b->data);memset(b,0,sizeof(*b));}
static void clear_pending(reader *r){for(uint32_t p=0;p<PID_COUNT;p++){drop(r,p);r->continuity[p]=-1;}}
static void clear_types(reader *r){for(uint32_t p=0;p<PID_COUNT;p++)r->types[p]=-1;r->streams=0;}
static int table(reader *r,const uint8_t *a,size_t p,size_t end,int pat){
 if(p>=end)return 0;
 size_t pointer=a[p++];if(pointer>end-p)return BAD;p+=pointer;
 if(end-p<3u)return BAD;
 size_t len=(((size_t)a[p+1u]&15u)<<8)|a[p+2u];if(len<9u||len>end-p-3u)return BAD;
 size_t stop=p+3u+len-4u;if(!(a[p+5u]&1u))return 0;
 if(pat){
  if(a[p]!=0)return BAD;
  for(size_t i=p+8u;i+4u<=stop;i+=4u){uint32_t program=((uint32_t)a[i]<<8)|a[i+1u];if(program){int32_t next=(int32_t)pid(a,i+2u);if(next!=r->pmt){r->pmt=next;clear_pending(r);clear_types(r);}return 0;}}
 }else{
  if(a[p]!=2u||p+12u>stop)return BAD;
  size_t i=p+12u+(((size_t)a[p+10u]&15u)<<8)+a[p+11u];
  int32_t next[PID_COUNT];uint32_t order[PID_COUNT];size_t count=0;
  for(size_t k=0;k<PID_COUNT;k++)next[k]=-1;
  while(i<stop){
   if(stop-i<5u)return BAD;
   size_t n=(((size_t)a[i+3u]&15u)<<8)|a[i+4u];if(n>stop-i-5u)return BAD;
   uint32_t p0=pid(a,i+1u);if(next[p0]<0)order[count++]=p0;next[p0]=a[i];i+=5u+n;
  }
  int equal=1;for(size_t k=0;k<PID_COUNT;k++)if(r->types[k]!=next[k]){equal=0;break;}
  if(!equal){clear_pending(r);clear_types(r);memcpy(r->types,next,sizeof(next));memcpy(r->order,order,count*sizeof(order[0]));r->streams=count;}
 }
 return 0;
}
static int emit(reader *r,uint32_t p,uint32_t phase){
 pending *b=&r->pending_pid[p];if(!b->active)return 0;
 uint8_t *a=b->data;size_t n=b->count;int code=0;
 if(n>=9u&&a[0]==0u&&a[1]==0u&&a[2]==1u){
  size_t length=((size_t)a[4]<<8)|a[5],end=length?6u+length:n,start=9u+a[8];
  if(end<=n&&start<=end){
   int64_t pts=-1;int valid=1;
   if(a[7]&128u){
    if(start<14u||!(a[9]&1u)||!(a[11]&1u)||!(a[13]&1u))valid=0;
    else pts=(int64_t)((((uint64_t)a[9]&14u)<<29)|((uint64_t)a[10]<<22)|(((uint64_t)a[11]&254u)<<14)|((uint64_t)a[12]<<7)|(a[13]>>1));
   }
   if(valid&&start<end){
    size_t sz=end-start;
    if(r->pc>=r->pcap||sz>r->acap-r->used)code=CAP;
    else{
     elite_ts_pes packet={p,(uint32_t)r->types[p],(uint32_t)sz,phase,pts,(uint64_t)r->used};
     memcpy(r->arena+r->used,a+start,sz);r->used+=sz;r->packets[r->pc++]=packet;
    }
   }
  }
 }
 drop(r,p);return code;
}
static int append(reader *r,uint32_t p,const uint8_t *a,size_t n){
 pending *b=&r->pending_pid[p];if(!b->active)return 0;
 if(n>PES_LIMIT-b->count){drop(r,p);return BAD;}
 if(n>TOTAL_LIMIT-r->total){drop(r,p);return CAP;}
 size_t needed=b->count+n;
 if(needed>b->capacity){
  size_t cap=b->capacity?b->capacity:256u;
  while(cap<needed){cap*=2u;if(cap>PES_LIMIT)cap=PES_LIMIT;}
  uint8_t *next=(uint8_t*)realloc(b->data,cap);if(!next){drop(r,p);return CAP;}
  b->data=next;b->capacity=cap;
 }
 memcpy(b->data+b->count,a,n);b->count+=n;r->total+=n;return 0;
}
static int accept(reader *r,const uint8_t *data,size_t size){
 if(size%188u)return BAD;
 for(size_t off=0;off<size;off+=188u){
  elite_ts_header h;TRY(elite_ts_packet_header(data,size,off,&h));if(h.payload_offset<0)continue;
  size_t p=(size_t)h.payload_offset,end=off+188u;
  if(h.pid==0u||(int32_t)h.pid==r->pmt){if(h.start){TRY(table(r,data,p,end,h.pid==0u));}continue;}
  if(r->types[h.pid]<0)continue;
  int discontinuity=(data[off+3u]&32u)&&data[off+4u]>0u&&(data[off+5u]&128u);
  int32_t old=r->continuity[h.pid];r->continuity[h.pid]=(int32_t)h.continuity;
  if(!discontinuity&&old>=0&&(uint32_t)old==h.continuity)continue;
  if(discontinuity||(old>=0&&(((uint32_t)old+1u)&15u)!=h.continuity))drop(r,h.pid);
  if(h.start){TRY(emit(r,h.pid,0));r->pending_pid[h.pid].active=1;}
  TRY(append(r,h.pid,data+p,end-p));
 }
 for(uint32_t p=0;p<PID_COUNT;p++){TRY(emit(r,p,1));}
 return 0;
}
int elite_ts_demux(const uint8_t *data,size_t size,elite_ts_stream *streams,size_t stream_capacity,
 elite_ts_pes *packets,size_t packet_capacity,uint8_t *arena,size_t arena_capacity,
 size_t *stream_count,size_t *packet_count,size_t *arena_size){
 if(!stream_count||!packet_count||!arena_size||stream_count==packet_count||stream_count==arena_size||packet_count==arena_size)return ELITE_TS_ARGUMENT;
 *stream_count=0;*packet_count=0;*arena_size=0;
 if(!data||size>(size_t)INT32_MAX||(!streams&&stream_capacity)||(!packets&&packet_capacity)||(!arena&&arena_capacity))return ELITE_TS_ARGUMENT;
 reader *r=(reader*)calloc(1,sizeof(*r));if(!r)return CAP;
 r->pmt=-1;clear_types(r);for(size_t i=0;i<PID_COUNT;i++)r->continuity[i]=-1;
 r->packets=packets;r->pcap=packet_capacity;r->arena=arena;r->acap=arena_capacity;
 int result=accept(r,data,size);
 if(!result&&r->streams>stream_capacity)result=CAP;
 if(!result){for(size_t i=0;i<r->streams;i++){uint32_t p=r->order[i];elite_ts_stream s={p,(uint32_t)r->types[p]};streams[i]=s;}*stream_count=r->streams;*packet_count=r->pc;*arena_size=r->used;}
 clear_pending(r);free(r);return result;
}
