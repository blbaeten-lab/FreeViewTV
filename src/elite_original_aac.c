#include "elite_original_aac.h"
#include <stdlib.h>
#include <string.h>
#include <limits.h>
#define BAD ELITE_AAC_MALFORMED
#define ARG ELITE_AAC_ARGUMENT
#define CAP ELITE_AAC_CAPACITY
#define TRY(x) do{int status=(x);if(status)return status;}while(0)
static const uint32_t rates[]={96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000,7350};
static int cfg(uint32_t f,uint32_t c,elite_aac_config *out){
 if(f>=13u||c<1u||c>7u)return BAD;
 elite_aac_config v={rates[f],c==7u?8u:c,f,c};*out=v;return 0;
}
static int cfg_valid(const elite_aac_config *c){return c&&c->frequency_index<13u&&c->channel_config>=1u&&c->channel_config<=7u&&c->sample_rate==rates[c->frequency_index]&&c->channels==(c->channel_config==7u?8u:c->channel_config);}
int elite_aac_config_parse(const uint8_t *data,size_t size,elite_aac_config *out){
 if(!out)return ARG;
 if(!data||size!=2u)return BAD;
 uint32_t v=((uint32_t)data[0]<<8)|data[1];if((v>>11)!=2u||(v&7u))return BAD;return cfg((v>>7)&15u,(v>>3)&15u,out);
}
int elite_aac_config_bytes(const elite_aac_config *c,uint8_t out[2]){
 if(!cfg_valid(c)||!out)return ARG;
 out[0]=(uint8_t)(16u|(c->frequency_index>>1));out[1]=(uint8_t)(((c->frequency_index&1u)<<7)|(c->channel_config<<3));return 0;
}
int elite_aac_raw_unit(const elite_aac_config *c,const uint8_t *data,size_t size,int64_t pts,elite_aac_unit *out){
 if(!out)return ARG;
 if(!cfg_valid(c)||!data||!size||size>8191u||pts<0)return BAD;
 elite_aac_unit u={*c,pts,0,(uint32_t)size};*out=u;return 0;
}
int elite_aac_adts(const uint8_t *data,size_t size,int64_t start_us,elite_aac_unit *units,size_t capacity,size_t *count){
 if(!count)return ARG;
 *count=0;
 if(!units&&capacity)return ARG;
 if(!data||size<7u||size>8u*1024u*1024u||start_us<0)return BAD;
 size_t p=0,n=0;elite_aac_config first={0,0,0,0};
 while(p<size){
  if(size-p<7u||n>=4096u)return BAD;
  uint32_t a=data[p],b=data[p+1u],c=data[p+2u],d=data[p+3u],e=data[p+4u],f=data[p+5u],g=data[p+6u];
  if(a!=255u||b!=0xf1u||(c>>6)!=1u||(g&3u))return BAD;
  elite_aac_config v;TRY(cfg((c>>2)&15u,((c&1u)<<2)|(d>>6),&v));
  uint32_t len=((d&3u)<<11)|(e<<3)|(f>>5);if(len<=7u||len>size-p)return BAD;
  if(!n)first=v;else if(first.frequency_index!=v.frequency_index||first.channel_config!=v.channel_config)return BAD;
  int64_t delta=(int64_t)((uint64_t)n*UINT64_C(1024000000)/v.sample_rate);
  if(start_us>INT64_MAX-delta)return BAD;
  if(n>=capacity)return CAP;
  elite_aac_unit u={v,start_us+delta,(uint64_t)p+7u,len-7u};units[n++]=u;p+=len;
 }
 *count=n;return 0;
}
int elite_aac_bits_init(elite_aac_bits *b,const uint8_t *data,size_t size,int32_t length){
 if(!b||!data||size>8192u||length<0||(uint32_t)length>size*8u)return ARG;
 elite_aac_bits t={data,size,(uint32_t)length,0};*b=t;return 0;
}
static int bits_valid(const elite_aac_bits *b){return b&&b->data&&b->size<=8192u&&b->end<=b->size*8u&&b->pos<=b->end;}
int elite_aac_bits_read(elite_aac_bits *b,int32_t n,int32_t *out){
 if(!bits_valid(b)||!out)return ARG;
 if(n<0||n>24||(uint32_t)n>b->end-b->pos)return BAD;
 uint32_t v=0;for(int32_t i=0;i<n;i++){uint32_t p=b->pos++;v=(v<<1)|(((uint32_t)b->data[p>>3]>>(7u-(p&7u)))&1u);}
 *out=(int32_t)v;return 0;
}
int elite_aac_geometry_read(elite_aac_bits *b,uint32_t long_bands,uint32_t short_bands,elite_aac_geometry *out){
 if(!bits_valid(b)||!out||long_bands<1u||long_bands>63u||short_bands<1u||short_bands>15u)return ARG;
 int32_t v;TRY(elite_aac_bits_read(b,1,&v));if(v)return BAD;elite_aac_geometry g={0,0,0,1,{1,0,0,0,0,0,0,0}};
 TRY(elite_aac_bits_read(b,2,&v));g.sequence=(uint32_t)v;TRY(elite_aac_bits_read(b,1,&v));g.shape=(uint32_t)v;
 int sh=g.sequence==2u;TRY(elite_aac_bits_read(b,sh?4:6,&v));g.max_sfb=(uint32_t)v;if(g.max_sfb>(sh?short_bands:long_bands))return BAD;
 if(!sh){TRY(elite_aac_bits_read(b,1,&v));if(v)return BAD;}
 else{TRY(elite_aac_bits_read(b,7,&v));for(unsigned i=7;i>0;i--){if((uint32_t)v&(1u<<(i-1u)))g.group_lengths[g.group_count-1u]++;else g.group_lengths[g.group_count++]=1;}}
 *out=g;return 0;
}
static int geometry_valid(const elite_aac_geometry *g){
 if(!g||g->sequence>3u||g->shape>1u||!g->group_count||g->group_count>8u||g->max_sfb>(g->sequence==2u?15u:63u))return 0;
 uint32_t sum=0;for(uint32_t i=0;i<g->group_count;i++){if(!g->group_lengths[i]||g->group_lengths[i]>8u)return 0;sum+=g->group_lengths[i];}
 return g->sequence==2u?sum==8u:g->group_count==1u&&sum==1u;
}
int elite_aac_sections_read(elite_aac_bits *b,const elite_aac_geometry *g,int32_t *out,size_t capacity){
 if(!bits_valid(b)||!geometry_valid(g)||(!out&&capacity))return ARG;
 size_t n=(size_t)g->group_count*g->max_sfb;if(n>capacity)return CAP;if(n&&!out)return ARG;
 int32_t temp[504];int32_t width=g->sequence==2u?3:5,escape=(1<<width)-1;
 for(uint32_t group=0;group<g->group_count;group++){uint32_t start=0;while(start<g->max_sfb){
  int32_t cb;TRY(elite_aac_bits_read(b,4,&cb));if(cb==12)return BAD;
  uint32_t length=0;int32_t part;do{TRY(elite_aac_bits_read(b,width,&part));length+=(uint32_t)part;if(length>g->max_sfb-start)return BAD;}while(part==escape);
  if(!length)return BAD;
  for(uint32_t i=0;i<length;i++)temp[(size_t)group*g->max_sfb+start+i]=cb;
  start+=length;
 }}
 if(n)memcpy(out,temp,n*sizeof(*out));
 return 0;
}
typedef struct {int32_t next[2],value,leaf;} node;
struct elite_aac_book {node *nodes;size_t count;};
int elite_aac_book_create(const int32_t *codes,const int32_t *lengths,const int32_t *symbols,size_t count,elite_aac_book **out){
 if(!out)return ARG;
 *out=NULL;
 if(!codes||!lengths||!symbols||!count||count>4096u)return ARG;
 size_t cap=1;for(size_t i=0;i<count;i++){if(lengths[i]<1||lengths[i]>24)return ARG;cap+=(size_t)lengths[i];}
 elite_aac_book *book=malloc(sizeof(*book));if(!book)return CAP;book->nodes=calloc(cap,sizeof(node));if(!book->nodes){free(book);return CAP;}
 for(size_t i=0;i<cap;i++){book->nodes[i].next[0]=-1;book->nodes[i].next[1]=-1;}book->count=1;
 for(size_t i=0;i<count;i++){
  int32_t n=lengths[i],code=codes[i];if(code<0||code>=(1<<n))goto invalid;
  int32_t p=0;for(int32_t k=n-1;k>=0;k--){if(book->nodes[p].leaf)goto invalid;uint32_t bit=((uint32_t)code>>(uint32_t)k)&1u;
   if(book->nodes[p].next[bit]<0)book->nodes[p].next[bit]=(int32_t)book->count++;
   p=book->nodes[p].next[bit];}
  if(book->nodes[p].leaf||book->nodes[p].next[0]>=0||book->nodes[p].next[1]>=0)goto invalid;
  book->nodes[p].leaf=1;book->nodes[p].value=symbols[i];
 }
 *out=book;return 0;
invalid:free(book->nodes);free(book);return ARG;
}
void elite_aac_book_destroy(elite_aac_book *book){if(book){free(book->nodes);free(book);}}
int elite_aac_book_decode(const elite_aac_book *book,elite_aac_bits *b,int32_t *out){
 if(!book||!bits_valid(b)||!out)return ARG;
 int32_t p=0;while(!book->nodes[p].leaf){int32_t bit;TRY(elite_aac_bits_read(b,1,&bit));p=book->nodes[p].next[bit];if(p<0)return BAD;}
 *out=book->nodes[p].value;return 0;
}
int elite_aac_scales(elite_aac_bits *b,const int32_t *sections,uint32_t groups,uint32_t bands,int32_t gain,const elite_aac_book *book,int32_t *out,size_t capacity){
 if(!bits_valid(b)||!book||gain<0||gain>255||groups<1u||groups>8u||bands>63u||(!out&&capacity))return ARG;
 size_t n=(size_t)groups*bands;if(n&&(!sections||!out))return ARG;if(n>capacity)return CAP;
 for(size_t i=0;i<n;i++)if(sections[i]<0||sections[i]>15||sections[i]==12)return ARG;
 int32_t temp[504]={0};int32_t spectral=gain,noise=gain-90,intensity=0;int first_noise=1;
 for(size_t i=0;i<n;i++){int32_t cb=sections[i],delta;if(!cb)continue;
  if(cb==13&&first_noise){TRY(elite_aac_bits_read(b,9,&delta));delta-=256;first_noise=0;}
  else{TRY(elite_aac_book_decode(book,b,&delta));if(delta< -60||delta>60)return BAD;}
  if(cb==13){noise+=delta;temp[i]=noise;}else if(cb>=14){intensity+=delta;temp[i]=intensity;}else{spectral+=delta;if(spectral<0||spectral>255)return BAD;temp[i]=spectral;}
 }
 if(n)memcpy(out,temp,n*sizeof(*out));
 return 0;
}
static int escape_value(elite_aac_bits *b,int32_t *out){int32_t n=4,v;for(;;){TRY(elite_aac_bits_read(b,1,&v));if(!v)break;if(++n>12)return BAD;}TRY(elite_aac_bits_read(b,n,&v));*out=(1<<n)+v;return 0;}
int elite_aac_tuple(elite_aac_bits *b,int32_t cb,const elite_aac_book *book,int32_t *out,size_t capacity){
 if(!bits_valid(b)||!book||cb<1||cb>11||!out)return ARG;
 int32_t dim=cb<=4?4:2;if(capacity<(size_t)dim)return CAP;
 int signed_value=cb<=2||cb==5||cb==6;int32_t radix=cb<=4?3:cb<=6?9:cb<=8?8:cb<=10?13:17;
 int32_t limit=1;for(int32_t i=0;i<dim;i++)limit*=radix;
 int32_t index;TRY(elite_aac_book_decode(book,b,&index));if(index<0||index>=limit)return BAD;
 int32_t temp[4],negative[4]={0};for(int32_t i=dim-1;i>=0;i--){temp[i]=index%radix-(signed_value?radix/2:0);index/=radix;}
 if(!signed_value){for(int32_t i=0;i<dim;i++)if(temp[i]){TRY(elite_aac_bits_read(b,1,&negative[i]));}
  for(int32_t i=0;i<dim;i++){if(cb==11&&temp[i]==16){TRY(escape_value(b,&temp[i]));}if(negative[i])temp[i]=-temp[i];}}
 memcpy(out,temp,(size_t)dim*sizeof(*out));return 0;
}
int elite_aac_band(elite_aac_bits *b,int32_t cb,const elite_aac_book *book,int32_t *out,size_t count){
 if(!bits_valid(b)||cb<0||cb>15||cb==12||count>1024u||(!out&&count))return ARG;
 if(!cb||cb>=13){if(count)memset(out,0,count*sizeof(*out));return 0;}
 size_t dim=cb<=4?4u:2u;if(count%dim||!book)return ARG;
 int32_t temp[1024];for(size_t i=0;i<count;i+=dim){TRY(elite_aac_tuple(b,cb,book,temp+i,dim));}
 if(count)memcpy(out,temp,count*sizeof(*out));
 return 0;
}
