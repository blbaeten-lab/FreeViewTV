#ifndef ELITE_ORIGINAL_TS_H
#define ELITE_ORIGINAL_TS_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_TS_OK=0,ELITE_TS_MALFORMED=1,ELITE_TS_CAPACITY=2,ELITE_TS_ARGUMENT=3};
typedef struct {uint32_t pid,continuity,start;int64_t payload_offset;} elite_ts_header;
typedef struct {uint32_t pid,stream_type;} elite_ts_stream;
typedef struct {uint32_t pid,stream_type,size,finish_phase;int64_t pts90k;uint64_t payload_offset;} elite_ts_pes;
/* Exact original clear 188-byte TS header, payload offset absolute or -1. */
int elite_ts_packet_header(const uint8_t *data,size_t size,size_t offset,elite_ts_header *out);
/* Finite single-program TS packet/PES extraction, original Java semantics.
 * PAT/PMT must fit in one packet; malformed transport/PSI fails. Invalid PES
 * header/declared length/PTS marker drops that PES as original, not whole file.
 * Final stream map insertion order; accepted PES emission order preserved.
 * At EOF pending PID order ascending (Java HashMap EOF order unspecified).
 * Payloads copied to caller arena, offsets into arena, no codec access units.
 * PTS only (original exposes no DTS), -1 absent, native 33-bit 90k clock.
 * 4MiB pending per PID original cap; extra 32MiB total pending byte cap
 * returns CAPACITY. Allocation failure/caller output exhaustion CAPACITY.
 * Data/arrays/counts must be disjoint; output counts zero on error with valid
 * count pointers, arrays/arena are scratch and MUST NOT be used on error.
 * Finite input <= INT32_MAX, no network, external libraries or playback. */
int elite_ts_demux(const uint8_t *data,size_t size,elite_ts_stream *streams,size_t stream_capacity,
 elite_ts_pes *packets,size_t packet_capacity,uint8_t *arena,size_t arena_capacity,
 size_t *stream_count,size_t *packet_count,size_t *arena_size);
#ifdef __cplusplus
}
#endif
#endif
