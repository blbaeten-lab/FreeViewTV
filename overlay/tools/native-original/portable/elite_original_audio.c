#include "elite_original_audio.h"
#include <limits.h>
#include <string.h>
#define LIMIT (4u*1024u*1024u)
#define BAD ELITE_AUDIO_MALFORMED
#define ARG ELITE_AUDIO_ARGUMENT
#define CAP ELITE_AUDIO_CAPACITY
#define TRY(x) do{int status=(x);if(status)return status;}while(0)
static const int32_t STEP[89]={7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
static const int32_t INDEX[8]={-1,-1,-1,-1,2,4,6,8};
static const int32_t adaptation[16]={230,230,230,230,307,409,512,614,768,614,512,409,307,230,230,230};
static int32_t clamp(int64_t v){return v< -32768?-32768:v>32767?32767:(int32_t)v;}
static uint32_t le16(const uint8_t *p){return p[0]|((uint32_t)p[1]<<8);}
static uint32_t le32(const uint8_t *p){return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static int32_t signed16(uint32_t u){return u<=32767u?(int32_t)u:(int32_t)u-65536;}
static int init(const uint8_t *data,size_t size,int16_t *out,size_t cap,size_t *count){
 if(!count)return ARG;
 *count=0;
 if(!out&&cap)return ARG;
 if(!data||size>LIMIT)return BAD;
 return 0;
}
int elite_audio_pcm(const uint8_t *data,size_t size,uint32_t bits,uint32_t big,int16_t *out,size_t cap,size_t *count){
 TRY(init(data,size,out,cap,count));if(big>1u)return ARG;
 if(bits!=8u&&bits!=16u&&bits!=24u&&bits!=32u)return BAD;
 uint32_t width=bits/8u;if(size%width)return BAD;size_t n=size/width;if(n>cap)return CAP;
 for(size_t i=0;i<n;i++){
  uint32_t v=0;for(uint32_t j=0;j<width;j++)v=(v<<8)|data[i*width+(big?j:width-1u-j)];
  out[i]=(int16_t)(bits==8u?((int32_t)v-128)*256:signed16(v>>(bits-16u)));
 }
 *count=n;return 0;
}
/* IEEE conversion by integer bits: exact power-of-two scale and ties-to-even
 * (Java Math.rint), independent of host floating-point mode and NaN casts. */
static int float_sample(const uint8_t *p,uint32_t width,int16_t *out){
 uint64_t v=0;for(uint32_t j=0;j<width;j++)v|=(uint64_t)p[j]<<(8u*j);
 unsigned f=width==4u?23u:52u,e=width==4u?8u:11u,bias=width==4u?127u:1023u;
 uint64_t exponent=(v>>f)&((UINT64_C(1)<<e)-1u),fraction=v&((UINT64_C(1)<<f)-1u),sign=v>>(f+e);
 if(exponent==((UINT64_C(1)<<e)-1u))return BAD;
 uint64_t mag;
 if(exponent>=bias)mag=32768u;
 else {
  uint64_t sig=fraction|(exponent?UINT64_C(1)<<f:0u);
  int shift=(int)f+(int)bias-(int)(exponent?exponent:1u)-15;
  if(shift>=64)mag=0;
  else if(shift<=0)mag=sig<<(unsigned)(-shift);
  else{unsigned k=(unsigned)shift;mag=sig>>k;uint64_t rem=sig&((UINT64_C(1)<<k)-1u),half=UINT64_C(1)<<(k-1u);if(rem>half||(rem==half&&(mag&1u)))mag++;}
 }
 int64_t sample=sign?-(int64_t)mag:(int64_t)mag;*out=(int16_t)clamp(sample);return 0;
}
int elite_audio_float(const uint8_t *data,size_t size,uint32_t bits,uint32_t ch,int16_t *out,size_t cap,size_t *count){
 TRY(init(data,size,out,cap,count));if(!size||ch<1u||ch>8u||(bits!=32u&&bits!=64u))return BAD;
 uint32_t width=bits/8u;if(size%(width*ch))return BAD;size_t n=size/width;if(n>cap)return CAP;
 int16_t value;for(size_t i=0;i<n;i++){TRY(float_sample(data+i*width,width,&value));}
 for(size_t i=0;i<n;i++){TRY(float_sample(data+i*width,width,&out[i]));}
 *count=n;return 0;
}
int elite_audio_g711(const uint8_t *data,size_t size,uint32_t alaw,int16_t *out,size_t cap,size_t *count){
 TRY(init(data,size,out,cap,count));if(alaw>1u)return ARG;if(size>cap)return CAP;
 for(size_t i=0;i<size;i++){
  uint32_t u=data[i];int32_t t;
  if(alaw){u^=0x55u;uint32_t s=(u>>4)&7u;t=(int32_t)((u&15u)<<4);t+=s==0u?8:264;if(s>1u)t*=1<<(s-1u);out[i]=(int16_t)((u&128u)?t:-t);}
  else{u^=255u;t=(int32_t)((((u&15u)<<3)+132u)<<((u>>4)&7u));out[i]=(int16_t)((u&128u)?132-t:t-132);}
 }
 *count=size;return 0;
}
int elite_audio_ima(const uint8_t *b,size_t size,uint32_t ch,uint32_t acm,int16_t *out,size_t cap,size_t *count){
 TRY(init(b,size,out,cap,count));if(acm>1u)return ARG;
 if(ch<1u||ch>2u||size<4u*ch||(size-4u*ch)%(4u*ch))return BAD;
 size_t frames=1u+(size-4u*ch)*2u/ch,n=frames*ch;if(n>cap)return CAP;
 int32_t p[2],idx[2];for(uint32_t c=0;c<ch;c++){size_t off=c*4u;p[c]=signed16(le16(b+off));idx[c]=b[off+2u];if(idx[c]>88||b[off+3u])return BAD;}
 for(uint32_t c=0;c<ch;c++)out[c]=(int16_t)p[c];
 size_t frame=1;
 for(size_t off=4u*ch;off<size;off+=4u*ch,frame+=8u)for(uint32_t c=0;c<ch;c++)for(uint32_t j=0;j<8u;j++){
  uint32_t code=((uint32_t)b[off+c*4u+j/2u]>>((j%2u)*4u))&15u;int32_t step=STEP[idx[c]],diff;
  if(acm)diff=((2*(int32_t)(code&7u)+1)*step)>>3;
  else{diff=step>>3;if(code&1u)diff+=step>>2;if(code&2u)diff+=step>>1;if(code&4u)diff+=step;}
  p[c]=clamp(p[c]+((code&8u)?-diff:diff));idx[c]+=INDEX[code&7u];if(idx[c]<0)idx[c]=0;if(idx[c]>88)idx[c]=88;
  out[(frame+j)*ch+c]=(int16_t)p[c];
 }
 *count=n;return 0;
}
int elite_audio_ms(const uint8_t *b,size_t size,uint32_t ch,const int32_t *coeff,size_t rows,int16_t *out,size_t cap,size_t *count){
 TRY(init(b,size,out,cap,count));
 if(ch<1u||ch>2u||size<7u*ch||!coeff||rows<1u||rows>256u)return BAD;
 size_t n=2u*ch+(size-7u*ch)*2u;if(n>cap)return CAP;
 int32_t delta[2],s1[2],s2[2],a[2],z[2];size_t off=0;
 for(uint32_t c=0;c<ch;c++){uint32_t ix=b[off++];if(ix>=rows)return BAD;a[c]=coeff[2u*ix];z[c]=coeff[2u*ix+1u];if(a[c]<-32768||a[c]>32767||z[c]<-32768||z[c]>32767)return BAD;}
 for(uint32_t c=0;c<ch;c++){delta[c]=signed16(le16(b+off));off+=2;if(delta[c]<16)return BAD;}
 for(uint32_t c=0;c<ch;c++){s1[c]=signed16(le16(b+off));off+=2;}
 for(uint32_t c=0;c<ch;c++){s2[c]=signed16(le16(b+off));off+=2;out[c]=(int16_t)s2[c];out[ch+c]=(int16_t)s1[c];}
 size_t at=2u*ch;
 while(off<size){uint32_t v=b[off++];for(int shift=4;shift>=0;shift-=4){
  uint32_t c=(uint32_t)(at%ch),code=(v>>(unsigned)shift)&15u;int32_t nibble=code<8u?(int32_t)code:(int32_t)code-16;
  int64_t predict=((int64_t)s1[c]*a[c]+(int64_t)s2[c]*z[c])/256+(int64_t)nibble*delta[c];
  int32_t sample=clamp(predict);s2[c]=s1[c];s1[c]=sample;out[at++]=(int16_t)sample;
  int64_t d=(int64_t)delta[c]*adaptation[code]/256;delta[c]=d>INT32_MAX?INT32_MAX:d<16?16:(int32_t)d;
 }}
 *count=n;return 0;
}
int elite_audio_acm_parse(const uint8_t *p,size_t size,uint32_t rate,uint32_t ch,uint32_t bits,elite_audio_acm_format *out){
 if(!out)return ARG;
 if(!p||size<18u||size>1046u||ch<1u||ch>8u||!rate||rate>(uint32_t)INT32_MAX)return BAD;
 uint32_t tag=le16(p),channels=le16(p+2),r=le32(p+4),bytes=le32(p+8),align=le16(p+12),depth=le16(p+14),extra=le16(p+16);
 if(channels!=ch||r!=rate||depth!=bits||size!=18u+extra||!align||!bytes)return BAD;
 elite_audio_acm_format f;memset(&f,0,sizeof(f));f.tag=tag;f.align=align;f.channels=ch;f.frames=1;
 if(tag==6u||tag==7u){if(bits!=8u||align!=ch||extra||bytes!=(uint64_t)rate*ch)return BAD;}
 else {
  if((tag!=17u&&tag!=2u)||bits!=4u||ch>2u||bytes>(uint64_t)rate*ch*8u||extra<2u)return BAD;
  f.frames=le16(p+18);
  if(tag==17u){if(extra!=2u||align<4u*ch||(align-4u*ch)%(4u*ch)||f.frames!=1u+(align-4u*ch)*2u/ch)return BAD;}
  else{
   if(extra<4u||align<7u*ch||f.frames!=2u+(align-7u*ch)*2u/ch)return BAD;
   uint32_t n=le16(p+20);if(!n||n>256u||extra!=4u+4u*n)return BAD;f.coefficient_count=n;
   for(uint32_t i=0;i<n;i++){f.coefficients[2u*i]=signed16(le16(p+22u+4u*i));f.coefficients[2u*i+1u]=signed16(le16(p+24u+4u*i));}
  }
 }
 *out=f;return 0;
}
int elite_audio_acm_packet(const uint8_t *p,size_t ps,uint32_t rate,uint32_t ch,uint32_t bits,const uint8_t *data,size_t size,int16_t *out,size_t cap,size_t *count){
 TRY(init(data,size,out,cap,count));if(!size)return BAD;
 elite_audio_acm_format f;TRY(elite_audio_acm_parse(p,ps,rate,ch,bits,&f));if(size%f.align)return BAD;
 if(f.tag==6u||f.tag==7u)return elite_audio_g711(data,size,(uint32_t)(f.tag==6u),out,cap,count);
 uint64_t n=(uint64_t)(size/f.align)*f.frames*ch;if(n>LIMIT)return BAD;if(n>cap)return CAP;
 size_t at=0;
 for(size_t off=0;off<size;off+=f.align){size_t got=0;
  int code=f.tag==17u?elite_audio_ima(data+off,f.align,ch,1,out+at,cap-at,&got):elite_audio_ms(data+off,f.align,ch,f.coefficients,f.coefficient_count,out+at,cap-at,&got);
  if(code)return code;
  if(got!=(size_t)f.frames*ch)return BAD;
  at+=got;
 }
 *count=at;return 0;
}
