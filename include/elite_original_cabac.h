#ifndef ELITE_ORIGINAL_CABAC_H
#define ELITE_ORIGINAL_CABAC_H
#include <stdint.h>
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Borrowed immutable payload; must remain alive until reset or last read.
 * Caller owns state/context and must not mutate fields except via APIs. */
typedef struct {const uint8_t *data; size_t length; uint32_t pos,range,offset; int32_t ended,failed;} elite_cabac;
typedef struct {int32_t state,mps;} elite_cabac_context;
/* Return 0 success, -1 argument, -2 truncated, -3 closed, -4 initial offset.
 * On truncation the arithmetic position/range follows Java exactly; context is unchanged. */
int elite_cabac_reset(elite_cabac *s,const uint8_t *data,size_t length);
int elite_cabac_init_context(elite_cabac_context *c,int32_t state,int32_t mps);
int elite_cabac_init_mn(elite_cabac_context *c,int32_t m,int32_t n,int32_t qp);
int elite_cabac_decision(elite_cabac *s,elite_cabac_context *c,int32_t *out);
int elite_cabac_bypass(elite_cabac *s,int32_t *out);
int elite_cabac_terminate(elite_cabac *s,int32_t *out);
#ifdef __cplusplus
}
#endif
#endif
