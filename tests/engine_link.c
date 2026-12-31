#include "elite_original_engine.h"
#include <stdio.h>
#include <stdint.h>
#include <inttypes.h>
#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#endif
#define CHECK(x) do{if(!(x)){fprintf(stderr,"cross-module gate line %d\n",__LINE__);return 1;}}while(0)
int main(void){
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
 printf("PASS unified link: five modules, 8/10 bit, %" PRIu32 " reconstructed output samples\n",samples);
 return 0;
}
