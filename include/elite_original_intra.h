#ifndef ELITE_ORIGINAL_INTRA_H
#define ELITE_ORIGINAL_INTRA_H
#include <stddef.h>
#include <stdint.h>
#if defined(_WIN32) && defined(ELITE_INTRA_BUILD_SHARED)
#define ELITE_INTRA_API __declspec(dllexport)
#elif defined(_WIN32) && defined(ELITE_INTRA_USE_SHARED)
#define ELITE_INTRA_API __declspec(dllimport)
#else
#define ELITE_INTRA_API
#endif
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_INTRA_OK=0,ELITE_INTRA_INVALID_ARGUMENT=1,ELITE_INTRA_SAMPLE_RANGE=2,ELITE_INTRA_REFERENCE_MISMATCH=3};
typedef struct elite_intra_stats {
 uint32_t strong_filtered,strong_changed;
} elite_intra_stats;
/* Plane reference collection: original bottom-left to top-left to top-right ring.
   n=4,8,16,32; depth=8 or10; w*h<=16,777,216, tightly packed plane and readiness.
   Block fully in picture. Only ring-neighbor samples/readiness inspected:
   ready=0 is unavailable and pixel contents ignored (can be sentinel 65535),
   ready=1 must have pixel in [0,2^depth-1]. Outside plane is unavailable.
   Each top/left output has precisely 2*n+1 samples; output arrays disjoint.
   May overlap input pixels if writable, but not readiness. No outputs changed
   on failure. No dynamic allocation, mutable global or platform API. */
ELITE_INTRA_API int32_t elite_hevc_intra_references(const uint16_t *pixels,size_t pixel_count,
 const uint8_t *ready,size_t ready_count,uint32_t width,uint32_t height,
 int32_t x,int32_t y,uint32_t n,uint32_t depth,uint16_t *top,size_t top_count,uint16_t *left,size_t left_count);
/* Raw original planar/DC/angular prediction, 35 modes 0..34. Prepared valid
   references top/left each exactly 2*n+1, top[0]==left[0], row-major n*n output.
   Output may overlap input references; no writes on failure. */
ELITE_INTRA_API int32_t elite_hevc_intra_predict(const uint16_t *top,size_t top_count,
 const uint16_t *left,size_t left_count,uint32_t n,uint32_t depth,uint32_t mode,uint16_t *out,size_t out_count);
/* Original picture-level reference filter (ordinary / strong 32x32) and
   luma DC/axis boundary corrections; flags luma,strong_enabled 0/1.
   No residual reconstruction, entropy, block marking, deblocking or SAO.
   Optional stats returns exact per-block strongFiltered/strongChanged counters;
   stats must not overlap either input reference or output. */
ELITE_INTRA_API int32_t elite_hevc_intra_predict_filtered(const uint16_t *top,size_t top_count,
 const uint16_t *left,size_t left_count,uint32_t n,uint32_t depth,uint32_t mode,uint32_t luma,uint32_t strong_enabled,
 uint16_t *out,size_t out_count,elite_intra_stats *stats);
#ifdef __cplusplus
}
#endif
#endif
