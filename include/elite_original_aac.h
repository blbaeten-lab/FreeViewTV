#ifndef ELITE_ORIGINAL_AAC_H
#define ELITE_ORIGINAL_AAC_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {ELITE_AAC_OK=0,ELITE_AAC_MALFORMED=1,ELITE_AAC_ARGUMENT=2,ELITE_AAC_CAPACITY=3};
typedef struct {uint32_t sample_rate,channels,frequency_index,channel_config;} elite_aac_config;
typedef struct {elite_aac_config config;int64_t pts_us;uint64_t payload_offset;uint32_t payload_size;} elite_aac_unit;
int elite_aac_config_parse(const uint8_t *data,size_t size,elite_aac_config *out);
int elite_aac_config_bytes(const elite_aac_config *config,uint8_t out[2]);
int elite_aac_raw_unit(const elite_aac_config *config,const uint8_t *payload,size_t size,int64_t pts_us,elite_aac_unit *out);
/* Complete MPEG-4 AAC-LC ADTS batch, no CRC, one raw block, uniform config.
 * Zero-copy payload offsets into immutable input. <=8MiB/4096 units.
 * count zero on failure; array scratch invalid on failure. */
int elite_aac_adts(const uint8_t *data,size_t size,int64_t start_us,elite_aac_unit *units,size_t capacity,size_t *count);
/* Borrowed immutable bytes, <=8192 bytes, position counts consumed bits.
 * No mutation except via functions; bit reads 0..24, no consumption on truncated read. */
typedef struct {const uint8_t *data;size_t size;uint32_t end,pos;} elite_aac_bits;
int elite_aac_bits_init(elite_aac_bits *bits,const uint8_t *data,size_t size,int32_t bit_length);
int elite_aac_bits_read(elite_aac_bits *bits,int32_t n,int32_t *out);
typedef struct {uint32_t sequence,shape,max_sfb,group_count,group_lengths[8];} elite_aac_geometry;
/* Caller provides supported band bounds; no normative SWB table. */
int elite_aac_geometry_read(elite_aac_bits *bits,uint32_t long_bands,uint32_t short_bands,elite_aac_geometry *out);
int elite_aac_sections_read(elite_aac_bits *bits,const elite_aac_geometry *geometry,int32_t *out,size_t capacity);
/* Caller-provided synthetic or separately authorized prefix book data only.
 * 1..4096 entries, code lengths 1..24. Owned opaque trie, destroy after use. */
typedef struct elite_aac_book elite_aac_book;
int elite_aac_book_create(const int32_t *codes,const int32_t *lengths,const int32_t *symbols,size_t count,elite_aac_book **out);
void elite_aac_book_destroy(elite_aac_book *book);
int elite_aac_book_decode(const elite_aac_book *book,elite_aac_bits *bits,int32_t *out);
/* Row-major group/band map 1..8 groups, 0..63 bands; output written only on success.
 * Separate spectral/noise/intensity predictors; caller-provided prefix book. */
int elite_aac_scales(elite_aac_bits *bits,const int32_t *sections,uint32_t groups,uint32_t bands,int32_t gain,const elite_aac_book *book,int32_t *out,size_t capacity);
/* Table-parameterized signed/unsigned tuple and escape logic. No normative
 * codebook content, quantization, filterbank, synthesis or PCM. */
int elite_aac_tuple(elite_aac_bits *bits,int32_t cb,const elite_aac_book *book,int32_t *out,size_t capacity);
int elite_aac_band(elite_aac_bits *bits,int32_t cb,const elite_aac_book *book,int32_t *out,size_t count);
#ifdef __cplusplus
}
#endif
#endif
