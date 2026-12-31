#ifndef ELITE_ORIGINAL_MATROSKA_H
#define ELITE_ORIGINAL_MATROSKA_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_MKV_OK=0,ELITE_MKV_MALFORMED=1,ELITE_MKV_CAPACITY=2,ELITE_MKV_ARGUMENT=3};
/* Codec is the original Java US-ASCII string serialized as UTF-8 (non-ASCII
 * bytes become U+FFFD), explicit length including any embedded NUL bytes.
 * Private and packet payloads are zero-copy byte ranges into immutable input. */
typedef struct {
 uint64_t id,type,default_duration_ns,private_offset;
 uint32_t private_size,sample_rate,channels,bit_depth,codec_size,packet_count;
 uint8_t codec_utf8[384];
} elite_mkv_track;
typedef struct {
 uint64_t offset;
 int64_t pts_ns;
 uint32_t size,track_index,key;
} elite_mkv_packet;
/* Index finite in-memory Matroska/WebM. Track order is insertion order, packets
 * are physical block/lace order; track_index identifies the Java track list.
 * Scratch output arrays and counts are disjoint and must not overlap input.
 * Limits: 64 tracks, 1M packets, 3M elements, 32MiB packet, 4MiB codec-private.
 * With valid disjoint count outputs, return counts zero on any failure; arrays may contain scratch partial data
 * and MUST NOT be consumed unless success. No allocation/IO/codec/recursion. */
int elite_mkv_index(const uint8_t *data,size_t size,elite_mkv_track *tracks,size_t track_capacity,
 elite_mkv_packet *packets,size_t packet_capacity,size_t *track_count,size_t *packet_count);
/* Java Track.seek: greatest key PTS <= target, later list index wins ties.
 * Returns track-local index, -1 if absent; validates packet array/track. */
int64_t elite_mkv_seek(const elite_mkv_packet *packets,size_t count,uint32_t track_index,int64_t target_ns);
#ifdef __cplusplus
}
#endif
#endif
