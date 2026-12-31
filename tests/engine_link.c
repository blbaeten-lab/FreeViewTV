#include "elite_original_engine.h"
#include <stdio.h>
#include <stdint.h>
#include <inttypes.h>
#include <string.h>
#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#endif
#define CHECK(x) do{if(!(x)){fprintf(stderr,"cross-module gate line %d\n",__LINE__);return 1;}}while(0)
typedef struct {uint8_t data[512];size_t n;} small;
static void put(small *b,const uint8_t *a,size_t n){if(n>sizeof(b->data)-b->n){fputs("small fixture overflow\n",stderr);return;}memcpy(b->data+b->n,a,n);b->n+=n;}
static void el(small *b,uint32_t id,const uint8_t *a,size_t n){
 uint8_t h[6];unsigned width=id>0xffffffu?4u:id>0xffffu?3u:id>255u?2u:1u;
 for(unsigned j=0;j<width;j++)h[j]=(uint8_t)(id>>(8u*(width-j-1u)));
 if(n<127u)h[width++]=(uint8_t)(128u|n);
 else{h[width++]=(uint8_t)(64u|(n>>8));h[width++]=(uint8_t)n;}
 put(b,h,width);put(b,a,n);
}
static uint32_t rd32(FILE *f){uint8_t b[4];if(fread(b,1,4,f)!=4)return UINT32_MAX;return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|((uint32_t)b[2]<<8)|b[3];}
static void packet(uint8_t *dest,uint32_t pid,const uint8_t *payload,size_t n){
 memset(dest,255,188);dest[0]=0x47;dest[1]=(uint8_t)(64u|(pid>>8));dest[2]=(uint8_t)pid;
 dest[3]=0x30;size_t len=183u-n;dest[4]=(uint8_t)len;if(len)dest[5]=0;
 memcpy(dest+5u+len,payload,n);
}
static int chain_audio(const char *path){
 FILE *f=NULL;
#ifdef _MSC_VER
 CHECK(fopen_s(&f,path,"rb")==0);
#else
 f=fopen(path,"rb");
#endif
 CHECK(f&&rd32(f)==0x454c4d37u);
 uint32_t total=0,negative=0;
 for(unsigned round=0;round<2;round++){
  uint32_t plen=rd32(f);uint8_t priv[64],frame[128];CHECK(plen<=sizeof(priv)&&fread(priv,1,plen,f)==plen);
  uint32_t flen=rd32(f);CHECK(flen<=sizeof(frame)&&fread(frame,1,flen,f)==flen);
  CHECK(rd32(f)==0);uint32_t rate=rd32(f),channels=rd32(f),depth=rd32(f),count=rd32(f),expected[64];CHECK(count<=64u&&count>0u);
  for(uint32_t x=0;x<count;x++)expected[x]=rd32(f);
  small head={0},file={0},segment={0},track={0},tracks={0},cluster={0},block={0},entry={0};
  uint8_t one[]={1},two[]={2},zero[]={0},prefix[]={0x81,0,0,0x80};
  el(&head,0x4282u,(const uint8_t*)"matroska",8);el(&file,0x1a45dfa3u,head.data,head.n);
  el(&track,0xd7u,one,1);el(&track,0x83u,two,1);el(&track,0x86u,(const uint8_t*)"A_FLAC",6);el(&track,0x63a2u,priv,plen);
  el(&entry,0xaeu,track.data,track.n);el(&tracks,0x1654ae6bu,entry.data,entry.n);put(&segment,tracks.data,tracks.n);
  el(&cluster,0xe7u,zero,1);put(&block,prefix,sizeof(prefix));put(&block,frame,flen);el(&cluster,0xa3u,block.data,block.n);el(&segment,0x1f43b675u,cluster.data,cluster.n);el(&file,0x18538067u,segment.data,segment.n);
  elite_mkv_track mt[1];elite_mkv_packet mp[1];size_t mtc=0,mpc=0;
  CHECK(elite_mkv_index(file.data,file.n,mt,1,mp,1,&mtc,&mpc)==0&&mtc==1&&mpc==1&&mp[0].pts_ns==0&&mp[0].size==flen&&mt[0].private_size==plen);
  CHECK(elite_mkv_seek(mp,mpc,0,0)==0&&memcmp(file.data+mp[0].offset,frame,flen)==0);
  elite_flac_info info={0,0,0,0};int32_t pcm[64];size_t samples=0;
  CHECK(elite_flac_decode_frame(file.data+mt[0].private_offset,mt[0].private_size,file.data+mp[0].offset,mp[0].size,pcm,64,&info,&samples)==0);
  CHECK(samples==count&&info.sample_rate==rate&&info.channels==channels&&info.bits==depth);
  for(uint32_t x=0;x<count;x++){CHECK((uint32_t)pcm[x]==expected[x]);if(pcm[x]<0)negative++;}
  uint8_t pat[]={0,0,0xb0,13,0,1,0xc1,0,0,0,1,0xe0,100,0,0,0,0};
  uint8_t pmt[]={0,2,0xb0,18,0,1,0xc1,0,0,0xe1,0,0xf0,0,6,0xe1,0,0xf0,0,0,0,0,0};
  uint8_t ts[564],pes[160]={0,0,1,0xbd,0,0,0x80,0x80,5,0x21,0,5,0xbf,0x21};
  uint32_t len=flen+8u;pes[4]=(uint8_t)(len>>8);pes[5]=(uint8_t)len;memcpy(pes+14,frame,flen);
  packet(ts,0,pat,sizeof(pat));packet(ts+188,100,pmt,sizeof(pmt));packet(ts+376,256,pes,14u+flen);
  elite_ts_stream st[1];elite_ts_pes sp[1];uint8_t arena[128];size_t sc=0,pc=0,used=0;
  CHECK(elite_ts_demux(ts,sizeof(ts),st,1,sp,1,arena,sizeof(arena),&sc,&pc,&used)==0&&sc==1&&pc==1&&used==flen&&sp[0].pts90k==90000&&sp[0].stream_type==6);
  CHECK(memcmp(arena+sp[0].payload_offset,frame,flen)==0);
  CHECK(elite_flac_decode_frame(file.data+mt[0].private_offset,mt[0].private_size,arena+sp[0].payload_offset,sp[0].size,pcm,64,&info,&samples)==0&&samples==count);
  for(uint32_t x=0;x<count;x++)CHECK((uint32_t)pcm[x]==expected[x]);
  total+=count;
 }
 fclose(f);CHECK(negative>0);printf("PASS unified demux/FLAC: two procedural frames, %" PRIu32 " exact signed PCM samples through each Matroska and TS PES route\n",total);return 0;
}
static int extra_audio_aac(void){
 uint8_t asc[]={0x11,0x90},adts[]={0xff,0xf1,0x4c,0x80,1,0x1f,0xfc,0x60};
 elite_aac_config ac;CHECK(elite_aac_config_parse(asc,2,&ac)==0&&ac.sample_rate==48000&&ac.channels==2);
 elite_aac_unit unit;size_t count=0;
 CHECK(elite_aac_adts(adts,sizeof(adts),0,&unit,1,&count)==0&&count==1&&unit.payload_size==1&&unit.payload_offset==7);
 int32_t codes[]={0,2,3},lengths[]={1,2,2},symbols[]={-7,19,42};elite_aac_book *book=NULL;elite_aac_bits b;int32_t x=0,y=0;
 CHECK(elite_aac_book_create(codes,lengths,symbols,3,&book)==0&&book);
 CHECK(elite_aac_bits_init(&b,adts+unit.payload_offset,unit.payload_size,3)==0);
 CHECK(elite_aac_book_decode(book,&b,&x)==0&&elite_aac_book_decode(book,&b,&y)==0&&x==-7&&y==42&&b.pos==3);
 elite_aac_book_destroy(book);
 uint8_t pcm[]={0,128,255},law[]={255,0,128},ima[]={0,0,0,0,0x11,0x11,0x11,0x11};
 int16_t out[9];
 CHECK(elite_audio_pcm(pcm,3,8,0,out,9,&count)==0&&count==3&&out[0]==-32768&&out[1]==0&&out[2]==32512);
 CHECK(elite_audio_g711(law,3,0,out,9,&count)==0&&count==3&&out[0]==0&&out[1]==-32124&&out[2]==32124);
 CHECK(elite_audio_ima(ima,8,1,0,out,9,&count)==0&&count==9&&out[1]==1);
 CHECK(elite_audio_ima(ima,8,1,1,out,9,&count)==0&&count==9&&out[1]==2);
 puts("PASS unified AAC synthetic-prefix symbols -7,42; PCM/G711 and distinct WAV/ACM IMA outputs");return 0;
}
int main(int argc,char **argv){
 CHECK(argc==2);
 uint32_t samples=0;
 for(uint32_t depth=8;depth<=10;depth+=2){
  const uint16_t mid=(uint16_t)(1u<<(depth-1u));uint8_t bits[]={0,0,0};
  elite_cabac decoder;elite_cabac_context context;int32_t mode=-1;
  CHECK(elite_cabac_reset(&decoder,bits,sizeof(bits))==0);
  CHECK(elite_cabac_init_context(&context,0,0)==0);
  CHECK(elite_cabac_decision(&decoder,&context,&mode)==0&&mode==0);
  uint16_t refs[9], intra[16], reconstructed[16], predicted[16], filtered[16];
  int32_t coeff[16]={0},residual[16];
  for(unsigned i=0;i<9;i++)refs[i]=mid;
  elite_intra_stats stats={0,0};
  CHECK(elite_hevc_intra_predict_filtered(refs,9,refs,9,4,depth,(uint32_t)mode,1,1,intra,16,&stats)==0);
  CHECK(elite_hevc_inverse_transform(coeff,16,residual,16,4,depth,0)==0);
  for(unsigned i=0;i<16;i++){CHECK(intra[i]==mid&&residual[i]==0);reconstructed[i]=(uint16_t)((int32_t)intra[i]+residual[i]);}
  elite_motion_plane plane={reconstructed,16,4,4,depth};
  CHECK(elite_hevc_motion_predict(&plane,0,0,0,0,4,4,0,predicted,16)==0);
  elite_sao_params sao={ELITE_SAO_OFF,0,0,0,0,0};uint32_t changed=99;
  CHECK(elite_hevc_sao_plane(predicted,16,filtered,16,4,4,depth,&sao,NULL,0,&changed)==0&&changed==0);
  for(unsigned i=0;i<16;i++){CHECK(filtered[i]==mid);samples++;}
 }
#ifdef _WIN32
 HMODULE handle=GetModuleHandleW(L"elite_original_engine.dll");
 CHECK(handle!=NULL);char path[1024];
 DWORD n=GetModuleFileNameA(handle,path,(DWORD)sizeof(path));CHECK(n>0&&n<sizeof(path));printf("loaded native DLL: %s\n",path);
#endif
 printf("PASS unified link: five video math modules, 8/10 bit, %" PRIu32 " reconstructed output samples\n",samples);
 CHECK(chain_audio(argv[1])==0);
 CHECK(extra_audio_aac()==0);
 return 0;
}
