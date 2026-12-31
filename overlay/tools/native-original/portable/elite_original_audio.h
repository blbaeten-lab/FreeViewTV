#ifndef ELITE_ORIGINAL_AUDIO_H
#define ELITE_ORIGINAL_AUDIO_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_AUDIO_OK=0,ELITE_AUDIO_MALFORMED=1,ELITE_AUDIO_ARGUMENT=2,ELITE_AUDIO_CAPACITY=3};
/* Exact original integer PCM: unsigned 8, signed 16/24/32, explicit endian.
 * IEEE float packet: little-endian binary32/64, complete 1..8 channel frames,
 * finite only, round ties to even after *32768, saturate signed 16. */
int elite_audio_pcm(const uint8_t *data,size_t size,uint32_t bits,uint32_t big_endian,int16_t *out,size_t capacity,size_t *count);
int elite_audio_float(const uint8_t *data,size_t size,uint32_t bits,uint32_t channels,int16_t *out,size_t capacity,size_t *count);
int elite_audio_g711(const uint8_t *data,size_t size,uint32_t alaw,int16_t *out,size_t capacity,size_t *count);
/* Single complete WAV IMA block, mono/stereo. acm=1 exact original ACM
 * multiply-before-shift rounding; acm=0 exact legacy WAV shift-add. */
int elite_audio_ima(const uint8_t *data,size_t size,uint32_t channels,uint32_t acm,int16_t *out,size_t capacity,size_t *count);
/* MS ADPCM block; caller supplies row-major coefficient pairs, 1..256 rows. */
int elite_audio_ms(const uint8_t *data,size_t size,uint32_t channels,const int32_t *coefficients,size_t coefficient_count,int16_t *out,size_t capacity,size_t *count);
typedef struct {uint32_t tag,align,frames,channels,coefficient_count;int32_t coefficients[512];} elite_audio_acm_format;
/* Exact original WAVEFORMATEX metadata validation and complete ACM packet
 * path (tags 6,7,17,2). Track rate/channel/depth supplied by caller.
 * All input <=4MiB, ACM output <=4Mi samples. Output arrays/counts disjoint.
 * Valid count set zero on failure; standalone outputs unchanged on failure.
 * ACM packet output scratch invalid on failure if a later block is bad.
 * No audio playback, codec fallback, proprietary media or external codecs. */
int elite_audio_acm_parse(const uint8_t *private_data,size_t private_size,uint32_t rate,uint32_t channels,uint32_t bits,elite_audio_acm_format *out);
int elite_audio_acm_packet(const uint8_t *private_data,size_t private_size,uint32_t rate,uint32_t channels,uint32_t bits,const uint8_t *data,size_t size,int16_t *out,size_t capacity,size_t *count);
#ifdef __cplusplus
}
#endif
#endif
