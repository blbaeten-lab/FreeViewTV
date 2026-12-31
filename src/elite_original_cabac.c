#include "elite_original_cabac.h"
static const uint32_t LPS[64][4]={
 {128,176,208,240},{128,167,197,227},{128,158,187,216},{123,150,178,205},{116,142,169,195},{111,135,160,185},{105,128,152,175},{100,122,144,166},
 {95,116,137,158},{90,110,130,150},{85,104,123,142},{81,99,117,135},{77,94,111,128},{73,89,105,122},{69,85,100,116},{66,80,95,110},
 {62,76,90,104},{59,72,86,99},{56,69,81,94},{53,65,77,89},{51,62,73,85},{48,59,69,80},{46,56,66,76},{43,53,63,72},
 {41,50,59,69},{39,48,56,65},{37,45,54,62},{35,43,51,59},{33,41,48,56},{32,39,46,53},{30,37,43,50},{29,35,41,48},
 {27,33,39,45},{26,31,37,43},{24,30,35,41},{23,28,33,39},{22,27,32,37},{21,26,30,35},{20,24,29,33},{19,23,27,31},
 {18,22,26,30},{17,21,25,28},{16,20,23,27},{15,19,22,25},{14,18,21,24},{14,17,20,23},{13,16,19,22},{12,15,18,21},
 {12,14,17,20},{11,14,16,19},{11,13,15,18},{10,12,15,17},{10,12,14,16},{9,11,13,15},{9,11,12,14},{8,10,12,14},
 {8,9,11,13},{7,9,11,12},{7,9,10,12},{7,8,10,11},{6,8,9,11},{6,7,9,10},{6,7,8,9},{2,2,2,2}};
static const int32_t NEXT_LPS[64]={0,0,1,2,2,4,4,5,6,7,8,9,9,11,11,12,13,13,15,15,16,16,18,18,19,19,21,21,22,22,23,24,24,25,26,26,27,27,28,29,29,30,30,30,31,32,32,33,33,33,34,34,35,35,35,36,36,36,37,37,37,38,38,63};
static int bit(elite_cabac *s,uint32_t *out){
 if(s->pos>=s->length*8u){s->failed=1;return -2;}
 uint32_t p=s->pos++;*out=((uint32_t)s->data[p>>3]>>(7u-(p&7u)))&1u;return 0;
}
int elite_cabac_reset(elite_cabac *s,const uint8_t *data,size_t length){
 if(!s || !data || length<2u || length>8u*1024u*1024u)return -1;
 elite_cabac t={data,length,0,510,0,0,0};
 for(unsigned i=0;i<9;i++){uint32_t b;if(bit(&t,&b))return -2;t.offset=(t.offset<<1)|b;}
 if(t.offset>=510u)return -4;
 *s=t;return 0;
}
int elite_cabac_init_context(elite_cabac_context *c,int32_t state,int32_t mps){
 if(!c||state<0||state>63||(mps!=0&&mps!=1))return -1;
 c->state=state;c->mps=mps;return 0;
}
int elite_cabac_init_mn(elite_cabac_context *c,int32_t m,int32_t n,int32_t qp){
 if(!c||m< -128||m>127||n< -128||n>127)return -1;
 if(qp<0)qp=0;
 if(qp>51)qp=51;
 int32_t x=m*qp;
 int32_t pre=(x>=0?x/16:-((-x+15)/16))+n;
 if(pre<1)pre=1;
 if(pre>126)pre=126;
 return pre<=63?elite_cabac_init_context(c,63-pre,0):elite_cabac_init_context(c,pre-64,1);
}
static int check(const elite_cabac *s,const int32_t *out){
 if(!s||!out||!s->data||s->length<2u||s->length>8u*1024u*1024u)return -1;
 if(s->ended||s->failed)return -3;
 if(s->range<256u||s->range>510u||s->offset>=s->range||s->pos<9u||s->pos>s->length*8u)return -1;
 return 0;
}
static int renorm(elite_cabac *s){
 while(s->range<256u){uint32_t b;s->range<<=1;int e=bit(s,&b);if(e)return e;s->offset=(s->offset<<1)|b;}
 return 0;
}
int elite_cabac_bypass(elite_cabac *s,int32_t *out){
 int e=check(s,out);if(e)return e;
 uint32_t b;e=bit(s,&b);if(e)return e;
 s->offset=(s->offset<<1)|b;
 if(s->offset>=s->range){s->offset-=s->range;*out=1;}else *out=0;
 return 0;
}
int elite_cabac_terminate(elite_cabac *s,int32_t *out){
 int e=check(s,out);if(e)return e;
 s->range-=2u;if(s->offset>=s->range){s->ended=1;*out=1;return 0;}
 e=renorm(s);if(e)return e;*out=0;return 0;
}
int elite_cabac_decision(elite_cabac *s,elite_cabac_context *c,int32_t *out){
 int e=check(s,out);if(e)return e;
 if(!c||c->state<0||c->state>63||(c->mps!=0&&c->mps!=1))return -1;
 uint32_t lps=LPS[c->state][(s->range>>6)&3u];s->range-=lps;
 int32_t result=c->mps,next=c->state,next_mps=c->mps;
 if(s->offset>=s->range){result^=1;s->offset-=s->range;s->range=lps;next=NEXT_LPS[c->state];if(c->state==0)next_mps^=1;}
 else if(c->state<62)next++;
 e=renorm(s);if(e)return e;c->state=next;c->mps=next_mps;*out=result;return 0;
}
