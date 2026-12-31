#ifndef ELITE_ORIGINAL_FLAC_H
#define ELITE_ORIGINAL_FLAC_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_FLAC_OK=0,ELITE_FLAC_MALFORMED=1,ELITE_FLAC_CAPACITY=2,ELITE_FLAC_ARGUMENT=3};
typedef struct {uint32_t sample_rate,channels,bits,block_samples;} elite_flac_info;
/* Exact original single complete frame/Matroska STREAMINFO path.
 * privateData raw 34 bytes, or fLaC wrapper with first STREAMINFO metadata.
 * Supports original integer subframes, Rice/escape, fixed/LPC, wasted bits,
 * independent 1..8 channels and stereo side decorrelation, depths 4..32.
 * CRC8 header, CRC16 frame, padding and arithmetic/range checks. Frame <=4MiB.
 * Signed interleaved PCM32 output, unscaled (original Audio.samples).
 * Output/metadata only written on success; valid count set zero on failure.
 * All buffers/metadata must be disjoint, input immutable. Internal temporary
 * allocation bounded by 65535*8 int64 samples. No complete FLAC file metadata
 * iteration/whole-stream MD5 (original decodeFrame deliberately zeroes MD5).
 * No network, external codec, or playback. */
int elite_flac_decode_frame(const uint8_t *private_data,size_t private_size,const uint8_t *frame,size_t frame_size,
 int32_t *output,size_t output_capacity,elite_flac_info *info,size_t *sample_count);
#ifdef __cplusplus
}
#endif
#endif
