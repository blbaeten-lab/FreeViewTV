#ifndef ELITE_ORIGINAL_MOTION_H
#define ELITE_ORIGINAL_MOTION_H
#include <stddef.h>
#include <stdint.h>
#if defined(_WIN32) && defined(ELITE_MOTION_BUILD_SHARED)
#define ELITE_MOTION_API __declspec(dllexport)
#elif defined(_WIN32) && defined(ELITE_MOTION_USE_SHARED)
#define ELITE_MOTION_API __declspec(dllimport)
#else
#define ELITE_MOTION_API
#endif
#ifdef __cplusplus
extern "C" {
#endif
enum {
 ELITE_MOTION_OK=0, ELITE_MOTION_INVALID_ARGUMENT=1,
 ELITE_MOTION_SAMPLE_RANGE=2, ELITE_MOTION_WEIGHT_RANGE=3
};
/* Immutable tightly packed reference plane during a call.
   Exact count=width*height, positive dimensions and product <= INT32_MAX.
   Depth 8 or 10, input samples within unsigned depth range. */
typedef struct elite_motion_plane {
 const uint16_t *samples;
 size_t sample_count;
 uint32_t width,height,depth;
} elite_motion_plane;
/* Progressive 4:2:0 single-plane prediction math only.
   Coordinates and signed motion vectors are in the original Java convention:
   x,y are sample coordinates, mv units are quarter-luma/eighth-chroma samples.
   chroma=0/1. Block w,h each 1..64; output_count must equal w*h.
   Caller owns buffers; edge samples clamp, output clips to reference depth.
   Input and output may overlap if output region writable; all validation and
   computation complete before writing output. No writes on failure.
   Validates full reference sample ranges on each call, matching plane contract.
   No decoder/player/OS APIs, dynamic allocation or mutable global state. */
ELITE_MOTION_API int32_t elite_hevc_motion_predict(const elite_motion_plane *a,
 int32_t x,int32_t y,int32_t ax,int32_t ay,uint32_t w,uint32_t h,uint32_t chroma,
 uint16_t *out,size_t output_count);
/* Two references must have equal depth; dimensions may differ (Java behavior). */
ELITE_MOTION_API int32_t elite_hevc_motion_bipredict(const elite_motion_plane *a,
 const elite_motion_plane *b,int32_t x,int32_t y,int32_t ax,int32_t ay,int32_t bx,int32_t by,
 uint32_t w,uint32_t h,uint32_t chroma,uint16_t *out,size_t output_count);
/* Resolved slice weights: denom 0..7; weight in [2^denom-128,2^denom+127],
   offset -128..127 (8-bit domain). b=NULL means weighted uni and ignores B
   vector/weight/offset; weighted bi requires identical reference dimensions/depth. */
ELITE_MOTION_API int32_t elite_hevc_motion_weighted(const elite_motion_plane *a,
 const elite_motion_plane *b,int32_t x,int32_t y,int32_t ax,int32_t ay,int32_t bx,int32_t by,
 uint32_t w,uint32_t h,uint32_t chroma,uint32_t denom,int32_t wa,int32_t oa,int32_t wb,int32_t ob,
 uint16_t *out,size_t output_count);
#ifdef __cplusplus
}
#endif
#endif
