#ifndef ELITE_ORIGINAL_LOOPFILTER_H
#define ELITE_ORIGINAL_LOOPFILTER_H
#include <stddef.h>
#include <stdint.h>
#if defined(_WIN32) && defined(ELITE_LOOPFILTER_BUILD_SHARED)
#define ELITE_LOOPFILTER_API __declspec(dllexport)
#elif defined(_WIN32) && defined(ELITE_LOOPFILTER_USE_SHARED)
#define ELITE_LOOPFILTER_API __declspec(dllimport)
#else
#define ELITE_LOOPFILTER_API
#endif
#ifdef __cplusplus
extern "C" {
#endif
enum { ELITE_LOOPFILTER_OK=0,ELITE_LOOPFILTER_INVALID_ARGUMENT=1,ELITE_LOOPFILTER_SAMPLE_RANGE=2,ELITE_LOOPFILTER_PARAMETER_RANGE=3,ELITE_LOOPFILTER_SCRATCH_REQUIRED=4 };
enum { ELITE_SAO_OFF=0,ELITE_SAO_BAND=1,ELITE_SAO_EDGE=2 };
typedef struct elite_sao_params {
 uint32_t type,position;
 int32_t offset0,offset1,offset2,offset3;
} elite_sao_params;
/* Resolved SAO filtering only. Single slice/tile plane, full original sample
   comparisons across grid boundaries. w*h <= 2,100,000; Main/Main10 depths.
   Grid block=4,8,16,32,64; param_count=ceil(w/block)*ceil(h/block) row-major.
   Standalone uses one param. BAND position 0..31 and signed offsets within
   +(2^(depth-5)-1); EDGE position 0..3 and first two offsets >=0,last two <=0.
   OFF ignores the other fields. Input/output counts precisely w*h.
   Scratch may be NULL/count zero for disjoint input/output; overlapping buffers
   require caller-owned disjoint scratch of exactly w*h uint16_t samples.
   Params and optional changed pointer must be disjoint from output/scratch.
   No allocation/no writes to output or changed on failure.
 */
ELITE_LOOPFILTER_API int32_t elite_hevc_sao_plane(const uint16_t *input,size_t input_count,
 uint16_t *output,size_t output_count,uint32_t w,uint32_t h,uint32_t depth,
 const elite_sao_params *param,uint16_t *scratch,size_t scratch_count,uint32_t *changed);
ELITE_LOOPFILTER_API int32_t elite_hevc_sao_grid(const uint16_t *input,size_t input_count,
 uint16_t *output,size_t output_count,uint32_t w,uint32_t h,uint32_t depth,uint32_t block,
 const elite_sao_params *params,size_t param_count,uint16_t *scratch,size_t scratch_count,uint32_t *changed);
/* Exact four-line deblocking edge arithmetic only, not QP map/edge eligibility.
   Each of 4 rows contains p3,p2,p1,p0,q0,q1,q2,q3 (32 total samples).
   depth 8 or 10. Thresholds already resolved/scaled: beta 0..64*scale,
   tc 0..24*scale, scale=1<<(depth-8). Chroma uses tc only.
   Caller packs vertical/horizontal edge into these rows. Input/output may alias.
   Optional changed is disjoint from arrays. No output changes on failure. */
ELITE_LOOPFILTER_API int32_t elite_hevc_deblock_luma_edge(const uint16_t *input,size_t input_count,
 uint16_t *output,size_t output_count,uint32_t depth,uint32_t beta,uint32_t tc,uint32_t *changed);
ELITE_LOOPFILTER_API int32_t elite_hevc_deblock_chroma_edge(const uint16_t *input,size_t input_count,
 uint16_t *output,size_t output_count,uint32_t depth,uint32_t tc,uint32_t *changed);
#ifdef __cplusplus
}
#endif
#endif
