#ifndef ELITE_ORIGINAL_MATH_H
#define ELITE_ORIGINAL_MATH_H
#include <stddef.h>
#include <stdint.h>

#if defined(_WIN32) && defined(ELITE_MATH_BUILD_SHARED)
#define ELITE_MATH_API __declspec(dllexport)
#elif defined(_WIN32) && defined(ELITE_MATH_USE_SHARED)
#define ELITE_MATH_API __declspec(dllimport)
#else
#define ELITE_MATH_API
#endif

#ifdef __cplusplus
extern "C" {
#endif

enum {
    ELITE_MATH_OK = 0,
    ELITE_MATH_INVALID_ARGUMENT = 1,
    ELITE_MATH_COEFFICIENT_RANGE = 2
};

/* Integer HEVC Main/Main10 inverse transform of already dequantized row-major
   coefficients. n=4,8,16,32; depth=8 or 10; use_dst=0 or (n=4 only) 1.
   Counts are exactly n*n int32_t samples; all coefficients are [-32768,32767].
   Caller owns both buffers. Output is a row-major clipped signed residual block,
   not decoded pixels. On failure no output elements are changed. Input/output
   may overlap; each array must still be a valid contiguous readable/writable
   region of the stated size. No allocation, global mutable state, JNI or OS API.
   Thread safe for independently owned output buffers. */
ELITE_MATH_API int32_t elite_hevc_inverse_transform(const int32_t *input,
    size_t input_count, int32_t *output, size_t output_count,
    uint32_t n, uint32_t depth, uint32_t use_dst);

#ifdef __cplusplus
}
#endif
#endif
