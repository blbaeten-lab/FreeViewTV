#include "elite_original_flac.h"
#include <stdlib.h>
#include <string.h>
#include <limits.h>
#define BAD ELITE_FLAC_MALFORMED
#define CAP ELITE_FLAC_CAPACITY
#define CHECK(x) do{if(!(x))return BAD;}while(0)
typedef struct {const uint8_t *data;size_t size,pos;int fail;} bits;
static uint64_t u(bits *b,unsigned n){
 if(b->fail||n>33u||n>b->size*8u-b->pos){b->fail=1;return 0;}
 uint64_t v=0;while(n--){size_t p=b->pos++;v=(v<<1)|(((uint32_t)b->data[p>>3]>>(7u-(p&7u)))&1u);}return v;
}
static int64_t s(bits *b,unsigned n){
 if(!n)return 0;
 uint64_t v=u(b,n);if(b->fail)return 0;
 return (v&(UINT64_C(1)<<(n-1u)))?(int64_t)v-(int64_t)(UINT64_C(1)<<n):(int64_t)v;
}
static uint32_t unary(bits *b){
 uint32_t n=0;while(!b->fail&&u(b,1)==0u){if(b->fail||++n>16777216u){b->fail=1;break;}}return n;
}
static uint32_t crc(const uint8_t *a,size_t start,size_t end,unsigned width,uint32_t poly){
 uint32_t v=0,mask=(1u<<width)-1u;for(size_t i=start;i<end;i++){v^=(uint32_t)a[i]<<(width-8u);for(unsigned j=0;j<8;j++)v=((v<<1)^((v&(1u<<(width-1u)))?poly:0u))&mask;}return v;
}
static int number(bits *b){
 uint32_t first=(uint32_t)u(b,8);if(first<128u)return b->fail?BAD:0;
 unsigned n=0;for(uint32_t m=128u;m&&(first&m);m>>=1)n++;
 CHECK(n>=2u&&n<=7u);uint64_t value=first&((1u<<(7u-n))-1u);
 for(unsigned i=1;i<n;i++){uint64_t next=u(b,8);CHECK((next&192u)==128u);value=(value<<6)|(next&63u);}
 uint64_t minimum=n==2u?128u:UINT64_C(1)<<(5u*n-4u);
 CHECK(!b->fail&&value>=minimum&&value<(UINT64_C(1)<<36));return 0;
}
static int in_range(int64_t v,unsigned depth){return depth>0u&&depth<=33u&&v>=-(INT64_C(1)<<(depth-1u))&&v<(INT64_C(1)<<(depth-1u));}
static int64_t arshift(int64_t a,unsigned shift){
 if(!shift)return a;
 return a>=0?a/(INT64_C(1)<<shift):-((-(a+1))/(INT64_C(1)<<shift))-1;
}
static int add64(int64_t a,int64_t b,int64_t *out){CHECK(!((b>0&&a>INT64_MAX-b)||(b<0&&a<INT64_MIN-b)));*out=a+b;return 0;}
static int residual(bits *b,int64_t *x,uint32_t n,uint32_t order){
 unsigned method=(unsigned)u(b,2);CHECK(!b->fail&&method<=1u);unsigned kbits=4u+method,parts=1u<<(unsigned)u(b,4);
 CHECK(!b->fail&&n%parts==0u&&n/parts>=order);
 uint32_t at=order;
 for(unsigned part=0;part<parts;part++){
  uint32_t count=n/parts-(part==0u?order:0u);unsigned k=(unsigned)u(b,kbits);
  if(k==(1u<<kbits)-1u){unsigned raw=(unsigned)u(b,5);for(uint32_t i=0;i<count;i++){x[at++]=s(b,raw);if(b->fail)return BAD;}}
  else for(uint32_t i=0;i<count;i++){uint64_t quotient=unary(b);uint64_t remainder=u(b,k);uint64_t v=(quotient<<k)|remainder;if(b->fail)return BAD;x[at++]=(v&1u)?-(int64_t)(v>>1)-1:(int64_t)(v>>1);}
 }
 CHECK(at==n);return 0;
}
static int sub(bits *b,int64_t *x,uint32_t n,unsigned depth){
 CHECK(u(b,1)==0u&&!b->fail);uint32_t type=(uint32_t)u(b,6);unsigned waste=u(b,1)?unary(b)+1u:0u;
 CHECK(!b->fail&&waste<depth);unsigned d=depth-waste;
 if(type==0u){int64_t value=s(b,d);CHECK(!b->fail);for(uint32_t i=0;i<n;i++)x[i]=value;}
 else if(type==1u){for(uint32_t i=0;i<n;i++){x[i]=s(b,d);CHECK(!b->fail);}}
 else{
  int fixed=type>=8u&&type<=12u;CHECK(fixed||type>=32u);
  uint32_t order=fixed?type-8u:type-31u;CHECK(order<=n);
  for(uint32_t i=0;i<order;i++){x[i]=s(b,d);CHECK(!b->fail);}
  int32_t shift=0;int64_t coeff[32]={0};
  if(!fixed){unsigned precision=(unsigned)u(b,4)+1u;CHECK(precision!=16u&&!b->fail);shift=(int32_t)s(b,5);for(uint32_t j=0;j<order;j++){coeff[j]=s(b,precision);CHECK(!b->fail);}}
  CHECK(residual(b,x,n,order)==0);
  for(uint32_t i=order;i<n;i++){
   int64_t pred=0;
   if(fixed){
    switch(order){case 1:pred=x[i-1u];break;
     case 2:pred=2*x[i-1u]-x[i-2u];break;
     case 3:pred=3*x[i-1u]-3*x[i-2u]+x[i-3u];break;
     case 4:pred=4*x[i-1u]-6*x[i-2u]+4*x[i-3u]-x[i-4u];break;
     default:break;}
   }else{
    /* Previous reconstructed samples fit <=33 bits, <=15-bit coefficients,
     * <=32 terms, so this bounded sum cannot overflow signed int64. */
    for(uint32_t j=0;j<order;j++)pred+=coeff[j]*x[i-j-1u];
    if(shift>=0)pred=arshift(pred,(unsigned)shift);
    else{unsigned sh=(unsigned)(-shift);CHECK(pred<=arshift(INT64_MAX,sh)&&pred>=arshift(INT64_MIN,sh));pred*=INT64_C(1)<<sh;}
   }
   int64_t v;CHECK(add64(x[i],pred,&v)==0&&in_range(v,d));x[i]=v;
  }
 }
 for(uint32_t i=0;i<n;i++){x[i]*=INT64_C(1)<<waste;CHECK(in_range(x[i],depth));}return 0;
}
static int header(bits *b,const uint8_t *priv,elite_flac_info *info,uint32_t *assignment){
 uint32_t maxblock=((uint32_t)priv[2]<<8)|priv[3],rate=((uint32_t)priv[10]<<12)|((uint32_t)priv[11]<<4)|(priv[12]>>4);
 uint32_t channels=((priv[12]>>1)&7u)+1u,depth=(((uint32_t)priv[12]&1u)<<4)+(priv[13]>>4)+1u;
 CHECK(rate>0u&&depth>=4u&&depth<=32u&&maxblock>0u);
 CHECK(u(b,14)==0x3ffeu&&u(b,1)==0u);u(b,1);
 uint32_t bs=(uint32_t)u(b,4),sr=(uint32_t)u(b,4),ca=(uint32_t)u(b,4),sz=(uint32_t)u(b,3);
 CHECK(u(b,1)==0u&&bs!=0u&&sr!=15u&&ca<=10u&&sz!=3u&&!b->fail);CHECK(number(b)==0);
 uint32_t n=bs==1u?192u:bs<=5u?576u<<(bs-2u):bs==6u?(uint32_t)u(b,8)+1u:bs==7u?(uint32_t)u(b,16)+1u:256u<<(bs-8u);
 const uint32_t rates[]={rate,88200,176400,192000,8000,16000,22050,24000,32000,44100,48000,96000};
 uint32_t fr=sr<12u?rates[sr]:sr==12u?(uint32_t)u(b,8)*1000u:sr==13u?(uint32_t)u(b,16):(uint32_t)u(b,16)*10u;
 const uint32_t depths[]={depth,8,12,0,16,20,24,32};
 CHECK(!b->fail&&depths[sz]==depth&&fr==rate&&n<=maxblock&&(ca<=7u?ca+1u:2u)==channels);
 CHECK((b->pos&7u)==0u);size_t end=b->pos>>3;
 CHECK(u(b,8)==crc(b->data,0,end,8,7)&&!b->fail);
 elite_flac_info i={rate,channels,depth,n};*info=i;*assignment=ca;return 0;
}
int elite_flac_decode_frame(const uint8_t *private_data,size_t private_size,const uint8_t *frame,size_t frame_size,
 int32_t *output,size_t output_capacity,elite_flac_info *info,size_t *sample_count){
 if(!sample_count)return ELITE_FLAC_ARGUMENT;
 *sample_count=0;
 if(!private_data||!frame||!info||(!output&&output_capacity))return ELITE_FLAC_ARGUMENT;
 if(frame_size<8u||frame_size>4u*1024u*1024u)return BAD;
 const uint8_t *priv=private_data;
 if(private_size!=34u){if(private_size<42u||memcmp(private_data,"fLaC",4)|| (private_data[4]&127u)!=0u||private_data[5]||private_data[6]||private_data[7]!=34u)return BAD;priv+=8;}
 bits b={frame,frame_size,0,0};elite_flac_info i;uint32_t ca;
 int result=header(&b,priv,&i,&ca);if(result)return result;
 size_t count=(size_t)i.block_samples*i.channels;if(count>output_capacity)return CAP;
 int64_t *x=(int64_t*)malloc(count*sizeof(*x));if(!x)return CAP;
 for(uint32_t c=0;c<i.channels;c++){
  unsigned depth=i.bits+((ca==8u&&c==1u)||(ca==9u&&c==0u)||(ca==10u&&c==1u)?1u:0u);
  result=sub(&b,x+(size_t)c*i.block_samples,i.block_samples,depth);if(result)goto done;
 }
 while(b.pos&7u){if(u(&b,1)!=0u||b.fail){result=BAD;goto done;}}
 {size_t end=b.pos>>3;if(u(&b,16)!=crc(frame,0,end,16,0x8005u)||b.fail||b.pos!=frame_size*8u){result=BAD;goto done;}}
 for(uint32_t j=0;j<i.block_samples;j++){
  int64_t *l=&x[j],*r=i.channels>1u?&x[(size_t)i.block_samples+j]:NULL;
  if(ca==8u)*r=*l-*r;
  else if(ca==9u)*l+=*r;
  else if(ca==10u){int64_t side=*r,mid=*l*2+(int64_t)((uint64_t)side&1u);*l=arshift(mid+side,1);*r=arshift(mid-side,1);}
  for(uint32_t c=0;c<i.channels;c++)if(!in_range(x[(size_t)c*i.block_samples+j],i.bits)){result=BAD;goto done;}
 }
 for(uint32_t j=0;j<i.block_samples;j++)for(uint32_t c=0;c<i.channels;c++)output[(size_t)j*i.channels+c]=(int32_t)x[(size_t)c*i.block_samples+j];
 *info=i;*sample_count=count;
done:free(x);return result;
}
