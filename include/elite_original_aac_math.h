#ifndef ELITE_ORIGINAL_AAC_MATH_H
#define ELITE_ORIGINAL_AAC_MATH_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_AAC_MATH_OK=0,ELITE_AAC_MATH_ARGUMENT=1,ELITE_AAC_MATH_CAPACITY=2};
enum {ELITE_AAC_ONLY_LONG=0,ELITE_AAC_LONG_START=1,ELITE_AAC_EIGHT_SHORT=2,ELITE_AAC_LONG_STOP=3};
enum {ELITE_AAC_SINE=0,ELITE_AAC_KBD=1};
typedef struct elite_aac_synthesis elite_aac_synthesis;
typedef struct {int32_t position,amplitude;} elite_aac_pulse;
/* Exact original procedural inverse quantization/FFT IMDCT/window overlap.
 * Independent math-only API, finite numeric input, no entropy, SWB/codebooks,
 * synthesis output normalized double (not PCM). Caller-owned output.
 * Original synthesis accepts 1024 coefficients, |value|<=1e15, legal windows.
 * Standalone IMDCT deliberately limited to same finite range and n128/1024.
 * State created per channel, reset/invalid call preserves original semantics. */
int elite_aac_inverse_quantize(int32_t coefficient,int32_t scale,double *out);
int elite_aac_imdct(const double *input,size_t input_count,size_t offset,uint32_t n,double *out,size_t capacity);
int elite_aac_synthesis_create(elite_aac_synthesis **out);
void elite_aac_synthesis_destroy(elite_aac_synthesis *state);
int elite_aac_synthesis_reset(elite_aac_synthesis *state);
int elite_aac_synthesize(elite_aac_synthesis *state,const double *spectral,size_t count,uint32_t sequence,uint32_t shape,double *out,size_t capacity);
/* Caller supplies numeric band offsets/scales, pulse positions, TNS indices,
 * mask. No normative tables. All outputs written only on success. */
int elite_aac_pulses(const int32_t *input,size_t count,const elite_aac_pulse *pulses,size_t pulse_count,int32_t *out,size_t capacity);
int elite_aac_dequantize(const int32_t *input,size_t count,const int32_t *offsets,size_t offset_count,const int32_t *scales,size_t scale_count,double *out,size_t capacity);
int elite_aac_lpc(uint32_t resolution,const int32_t *indices,size_t order,double *out,size_t capacity);
int elite_aac_tns(const double *input,size_t count,size_t start,size_t end,uint32_t reverse,uint32_t resolution,const int32_t *indices,size_t order,double *out,size_t capacity);
int elite_aac_mid_side(const double *mid,const double *side,const uint8_t *mask,size_t count,double *left,double *right,size_t capacity);
#ifdef __cplusplus
}
#endif
#endif
