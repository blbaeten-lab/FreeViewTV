#include "elite_original_math.h"
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <inttypes.h>

static void die(const char *why, unsigned block, size_t sample) {
    fprintf(stderr,"FAIL %s block=%u sample=%zu\n",why,block,sample);exit(1);
}
static unsigned u8(FILE *f) {
    int c=fgetc(f);if(c==EOF)die("truncated fixture",0,0);return (unsigned)c;
}
static uint32_t u32be(FILE *f) {
    uint32_t v=0;
    for(unsigned i=0;i<4;i++)v=(v<<8)|(uint32_t)u8(f);
    return v;
}
static int32_t s16be(FILE *f) {
    unsigned v=u8(f)<<8;v|=u8(f);
    return (v>=32768U)?(int32_t)v-65536:(int32_t)v;
}
static void check_unchanged(const int32_t *out,size_t n) {
    for(size_t i=0;i<n;i++)if(out[i]!=1234567)die("failed request modified output",0,i);
}
static void invalid_cases(void) {
    int32_t input[16]={0},out[16];
    for(size_t i=0;i<16;i++)out[i]=1234567;
    if(elite_hevc_inverse_transform(NULL,16,out,16,4,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("NULL input",0,0);
    if(elite_hevc_inverse_transform(input,16,NULL,16,4,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("NULL output",0,0);
    if(elite_hevc_inverse_transform(input,15,out,16,4,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("invalid input count",0,0);
    if(elite_hevc_inverse_transform(input,16,out,15,4,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("invalid output count",0,0);
    if(elite_hevc_inverse_transform(input,16,out,16,0,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("zero width",0,0);
    if(elite_hevc_inverse_transform(input,16,out,16,UINT32_MAX,8,0)!=ELITE_MATH_INVALID_ARGUMENT)die("overflow width",0,0);
    if(elite_hevc_inverse_transform(input,16,out,16,4,9,0)!=ELITE_MATH_INVALID_ARGUMENT)die("depth",0,0);
    if(elite_hevc_inverse_transform(input,16,out,16,8,8,1)!=ELITE_MATH_INVALID_ARGUMENT)die("DST geometry",0,0);
    if(elite_hevc_inverse_transform(input,16,out,16,4,8,2)!=ELITE_MATH_INVALID_ARGUMENT)die("DST flag",0,0);
    input[15]=32768;
    if(elite_hevc_inverse_transform(input,16,out,16,4,8,0)!=ELITE_MATH_COEFFICIENT_RANGE)die("high coefficient",0,0);
    input[15]=-32769;
    if(elite_hevc_inverse_transform(input,16,out,16,4,8,0)!=ELITE_MATH_COEFFICIENT_RANGE)die("low coefficient",0,0);
    check_unchanged(out,16);
}
int main(int argc,char **argv) {
    if(argc!=2){fputs("usage: reference_runner original-vectors.elm\n",stderr);return 2;}
    FILE *f=NULL;
#if defined(_MSC_VER)
    if(fopen_s(&f,argv[1],"rb")!=0)f=NULL;
#else
    f=fopen(argv[1],"rb");
#endif
    if(!f)die("cannot open fixture",0,0);
    if(u8(f)!='E'||u8(f)!='L'||u8(f)!='M'||u8(f)!='1')die("bad magic",0,0);
    uint32_t blocks=u32be(f);if(blocks!=3200)die("fixture block count",0,0);
    unsigned coverage[4][2][2][8]={0};uint64_t samples=0;
    uint64_t fnv=UINT64_C(14695981039346656037);
    int32_t input[1024],expected[1024],guard[1026],alias[1025];
    for(unsigned block=0;block<blocks;block++){
        unsigned n=u8(f),depth=u8(f),dst=u8(f),kind=u8(f);uint32_t count=u32be(f);
        unsigned ni=n==4?0:n==8?1:n==16?2:n==32?3:4;
        unsigned di=depth==8?0:depth==10?1:2;
        if(ni==4||di==2||dst>1||(dst&&n!=4)||kind>7||count!=n*n)die("invalid fixture geometry",block,0);
        coverage[ni][di][dst][kind]++;
        for(size_t i=0;i<count;i++)input[i]=s16be(f);
        for(size_t i=0;i<count;i++)expected[i]=s16be(f);
        guard[0]=guard[count+1]=1234567;
        for(size_t i=0;i<count;i++)guard[i+1]=7654321;
        if(elite_hevc_inverse_transform(input,count,guard+1,count,n,depth,dst)!=ELITE_MATH_OK)die("valid block rejected",block,0);
        if(guard[0]!=1234567||guard[count+1]!=1234567)die("out-of-bound write",block,0);
        for(size_t i=0;i<count;i++){
            if(guard[i+1]!=expected[i])die("Java reference mismatch",block,i);
            uint16_t word=(uint16_t)guard[i+1];
            fnv=(fnv^(uint8_t)(word>>8))*UINT64_C(1099511628211);
            fnv=(fnv^(uint8_t)word)*UINT64_C(1099511628211);
        }
        memcpy(alias,input,(size_t)count*sizeof(input[0]));
        if(elite_hevc_inverse_transform(alias,count,alias,count,n,depth,dst)!=ELITE_MATH_OK ||
           memcmp(alias,expected,(size_t)count*sizeof(expected[0]))!=0)die("in-place alias mismatch",block,0);
        /* One case per eight-pattern group also verifies partially overlapping ranges. */
        if(kind==0||kind==7){
            memcpy(alias,input,(size_t)count*sizeof(input[0]));
            if(elite_hevc_inverse_transform(alias,count,alias+1,count,n,depth,dst)!=ELITE_MATH_OK ||
               memcmp(alias+1,expected,(size_t)count*sizeof(expected[0]))!=0)die("partial alias mismatch",block,0);
        }
        samples+=count;
    }
    if(fgetc(f)!=EOF||ferror(f))die("trailing data or read error",0,0);
    fclose(f);
    for(unsigned ni=0;ni<4;ni++)for(unsigned di=0;di<2;di++)for(unsigned dst=0;dst<2;dst++)for(unsigned k=0;k<8;k++){
        unsigned want=(dst&&ni!=0)?0:40;
        if(coverage[ni][di][dst][k]!=want)die("coverage mismatch",0,0);
    }
    if(samples!=UINT64_C(880640))die("sample count",0,0);
    invalid_cases();
    printf("PASS portable C: %" PRIu32 " exact blocks, %" PRIu64 " exact samples, output FNV1a64=%016" PRIx64 ", alias, canary and malformed-input guards\n",blocks,samples,fnv);
    return 0;
}
