// JNI bridge for the exact shared portable original HEVC transform and private color experiment.
#include <jni.h>
#include <stdint.h>
#include <stdbool.h>
#include <string.h>
#include "elite_original_math.h"
_Static_assert(_Generic((jint)0,int32_t:1,default:0),"JNI jint and C int32_t must be compatible");

static void invalid(JNIEnv *env,const char *why){
    jclass cls=(*env)->FindClass(env,"java/lang/IllegalArgumentException");
    if(cls!=NULL)(*env)->ThrowNew(env,cls,why);
}
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_inverseNative
 (JNIEnv *env,jclass cls,jintArray input,jint n,jint depth,jboolean dst){
    (void)cls;
    if((n!=4&&n!=8&&n!=16&&n!=32)||(depth!=8&&depth!=10)||(dst&&n!=4)||input==NULL||
       (*env)->GetArrayLength(env,input)!=n*n){invalid(env,"HEVC native transform");return NULL;}
    jint coeff[1024],out[1024];
    const size_t count=(size_t)n*n;
    (*env)->GetIntArrayRegion(env,input,0,(jsize)count,coeff);
    if((*env)->ExceptionCheck(env))return NULL;
    int32_t rc=elite_hevc_inverse_transform(coeff,count,out,count,(uint32_t)n,(uint32_t)depth,dst?1U:0U);
    if(rc!=ELITE_MATH_OK){invalid(env,rc==ELITE_MATH_COEFFICIENT_RANGE?"coefficient range":"HEVC native transform");return NULL;}
    jintArray result=(*env)->NewIntArray(env,(jsize)count);if(result==NULL)return NULL;
    (*env)->SetIntArrayRegion(env,result,0,(jsize)count,out);return result;
}

// Original limited-range I420 -> opaque ARGB, BT.601/BT.709, Main/Main10.
static inline unsigned channel(int v,unsigned shift){
    if(v<=0)return 0;
    unsigned q=(unsigned)v>>shift;
    return q>255?255:q;
}
static inline jint argb(int y,int r,int g,int b,int offset,int bias,unsigned shift){
    int l=298*(y-offset)+bias;
    uint32_t pixel=0xff000000U|(channel(l+r,shift)<<16)|(channel(l+g,shift)<<8)|channel(l+b,shift);
    jint result;memcpy(&result,&pixel,sizeof(result));return result;
}
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_colorNative
 (JNIEnv *env,jclass cls,jintArray ya,jintArray ua,jintArray va,jint w,jint h,jint depth,jboolean bt709){
    (void)cls;
    if(w<=0||h<=0||(int64_t)w*h>4096LL*2160||(depth!=8&&depth!=10)||ya==NULL||ua==NULL||va==NULL){
        invalid(env,"invalid native I420 geometry");return NULL;
    }
    int pixels=w*h,cw=(w+1)/2,cs=cw*((h+1)/2);
    if((*env)->GetArrayLength(env,ya)!=pixels||(*env)->GetArrayLength(env,ua)!=cs||(*env)->GetArrayLength(env,va)!=cs){
        invalid(env,"invalid native I420 plane size");return NULL;
    }
    jint *y=NULL,*u=NULL,*v=NULL,*out=NULL; jintArray result=NULL;
    bool bad=false;
    y=(*env)->GetIntArrayElements(env,ya,NULL);if(y==NULL)goto cleanup;
    u=(*env)->GetIntArrayElements(env,ua,NULL);if(u==NULL)goto cleanup;
    v=(*env)->GetIntArrayElements(env,va,NULL);if(v==NULL)goto cleanup;
    unsigned max=(1U<<depth)-1U;
    for(int i=0;i<pixels;i++)if((unsigned)y[i]>max){bad=true;goto cleanup;}
    for(int i=0;i<cs;i++)if((unsigned)u[i]>max||(unsigned)v[i]>max){bad=true;goto cleanup;}
    result=(*env)->NewIntArray(env,pixels);if(result==NULL)goto cleanup;
    out=(*env)->GetIntArrayElements(env,result,NULL);if(out==NULL){result=NULL;goto cleanup;}
    int rv=bt709?459:409,gu=bt709?55:100,gv=bt709?136:208,bu=bt709?541:516;
    int scale=1<<(depth-8),center=128*scale,offset=16*scale,bias=128*scale;
    for(int row=0;row<h;row+=2)for(int col=0;col<w;col+=2){
        int c=(row/2)*cw+col/2,i=row*w+col,uu=u[c]-center,vv=v[c]-center;
        int r=rv*vv,g=-gu*uu-gv*vv,b=bu*uu;
        out[i]=argb(y[i],r,g,b,offset,bias,depth);
        if(col+1<w)out[i+1]=argb(y[i+1],r,g,b,offset,bias,depth);
        if(row+1<h){out[i+w]=argb(y[i+w],r,g,b,offset,bias,depth);if(col+1<w)out[i+w+1]=argb(y[i+w+1],r,g,b,offset,bias,depth);}
    }
cleanup:
    if(out!=NULL)(*env)->ReleaseIntArrayElements(env,result,out,0);
    if(v!=NULL)(*env)->ReleaseIntArrayElements(env,va,v,JNI_ABORT);
    if(u!=NULL)(*env)->ReleaseIntArrayElements(env,ua,u,JNI_ABORT);
    if(y!=NULL)(*env)->ReleaseIntArrayElements(env,ya,y,JNI_ABORT);
    if(bad){invalid(env,"invalid native I420 sample");return NULL;}
    return result;
}

// JNI adapter to the same portable SAO grid core validated on Windows and Apple.
#include <stdlib.h>
#include "elite_original_loopfilter.h"
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_saoNative
 (JNIEnv *env,jclass cls,jintArray input,jint w,jint h,jint depth,jint block,jintArray params,jintArray changed){
    (void)cls;
    if(input==NULL||params==NULL||changed==NULL||w<=0||h<=0||(int64_t)w*h>2100000||
       (depth!=8&&depth!=10)||(block!=4&&block!=8&&block!=16&&block!=32&&block!=64)){
        invalid(env,"native SAO geometry");return NULL;
    }
    size_t n=(size_t)w*(size_t)h,pn=(size_t)((w+block-1)/block)*((h+block-1)/block);
    if((*env)->GetArrayLength(env,input)!=(jsize)n||(*env)->GetArrayLength(env,params)!=(jsize)(pn*6)||(*env)->GetArrayLength(env,changed)!=1){
        invalid(env,"native SAO array size");return NULL;
    }
    uint16_t *a=malloc(n*sizeof(*a)),*b=malloc(n*sizeof(*b));
    elite_sao_params *p=malloc(pn*sizeof(*p));jint *src=NULL,*flat=NULL,*out=NULL;jintArray result=NULL;
    bool bad=false,oom=false;
    if(a==NULL||b==NULL||p==NULL){oom=true;goto cleanup;}
    src=(*env)->GetIntArrayElements(env,input,NULL);if(src==NULL)goto cleanup;
    flat=(*env)->GetIntArrayElements(env,params,NULL);if(flat==NULL)goto cleanup;
    unsigned max=(1U<<depth)-1U;
    for(size_t i=0;i<n;i++){if((unsigned)src[i]>max){bad=true;goto cleanup;}a[i]=(uint16_t)src[i];}
    for(size_t i=0;i<pn;i++){size_t j=i*6;p[i]=(elite_sao_params){(uint32_t)flat[j],(uint32_t)flat[j+1],flat[j+2],flat[j+3],flat[j+4],flat[j+5]};}
    uint32_t count=0;
    if(elite_hevc_sao_grid(a,n,b,n,(uint32_t)w,(uint32_t)h,(uint32_t)depth,(uint32_t)block,p,pn,NULL,0,&count)!=ELITE_LOOPFILTER_OK){bad=true;goto cleanup;}
    result=(*env)->NewIntArray(env,(jsize)n);if(result==NULL)goto cleanup;
    out=(*env)->GetIntArrayElements(env,result,NULL);if(out==NULL){result=NULL;goto cleanup;}
    for(size_t i=0;i<n;i++)out[i]=b[i];
    (*env)->ReleaseIntArrayElements(env,result,out,0);out=NULL;
    jint ch=(jint)count;(*env)->SetIntArrayRegion(env,changed,0,1,&ch);
cleanup:
    if(flat!=NULL)(*env)->ReleaseIntArrayElements(env,params,flat,JNI_ABORT);
    if(src!=NULL)(*env)->ReleaseIntArrayElements(env,input,src,JNI_ABORT);
    free(p);free(b);free(a);
    if(oom){jclass c=(*env)->FindClass(env,"java/lang/OutOfMemoryError");if(c!=NULL)(*env)->ThrowNew(env,c,"native SAO buffers");return NULL;}
    if(bad){invalid(env,"native SAO data");return NULL;}
    return result;
}

// JNI adapter to the same portable filtered-intra implementation validated on Windows and Apple.
#include "elite_original_intra.h"
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_intraNative
 (JNIEnv *env,jclass cls,jintArray top,jintArray left,jint n,jint depth,jint mode,jboolean luma,jboolean strong,jintArray stats){
    (void)cls;
    if((n!=4&&n!=8&&n!=16&&n!=32)||(depth!=8&&depth!=10)||mode<0||mode>34||top==NULL||left==NULL||stats==NULL||
       (*env)->GetArrayLength(env,top)!=2*n+1||(*env)->GetArrayLength(env,left)!=2*n+1||(*env)->GetArrayLength(env,stats)!=2){
        invalid(env,"native intra geometry");return NULL;
    }
    jint jt[65],jl[65],out[1024];uint16_t a[65],b[65],result[1024];
    jsize count=2*n+1;
    (*env)->GetIntArrayRegion(env,top,0,count,jt);if((*env)->ExceptionCheck(env))return NULL;
    (*env)->GetIntArrayRegion(env,left,0,count,jl);if((*env)->ExceptionCheck(env))return NULL;
    unsigned max=(1U<<depth)-1U;
    for(int i=0;i<count;i++){if((unsigned)jt[i]>max||(unsigned)jl[i]>max){invalid(env,"native intra sample");return NULL;}a[i]=(uint16_t)jt[i];b[i]=(uint16_t)jl[i];}
    elite_intra_stats st={0,0};
    if(elite_hevc_intra_predict_filtered(a,count,b,count,(uint32_t)n,(uint32_t)depth,(uint32_t)mode,luma?1U:0U,strong?1U:0U,result,(size_t)n*n,&st)!=ELITE_INTRA_OK){
        invalid(env,"native intra references");return NULL;
    }
    for(int i=0;i<n*n;i++)out[i]=result[i];
    jintArray output=(*env)->NewIntArray(env,n*n);if(output==NULL)return NULL;
    (*env)->SetIntArrayRegion(env,output,0,n*n,out);
    jint counters[2]={(jint)st.strong_filtered,(jint)st.strong_changed};
    (*env)->SetIntArrayRegion(env,stats,0,2,counters);return output;
}

// Bounded halo-tile adapter: each tile contains exactly the reference footprint
// and edge extension. Uses the identical portable Windows/Apple motion core.
#include "elite_original_motion.h"
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_motionNative
 (JNIEnv *env,jclass cls,jshortArray aj,jshortArray bj,jint tw,jint th,jint depth,jint w,jint h,jboolean chroma,jint ax,jint ay,jint bx,jint by,
  jint op,jint denom,jint wa,jint oa,jint wb,jint ob){
    (void)cls;
    int halo=chroma?3:7,off=chroma?1:3,scale=chroma?8:4;
    if(aj==NULL||w<1||w>64||h<1||h>64||tw!=w+halo||th!=h+halo||(depth!=8&&depth!=10)||
       ax<0||ax>=scale||ay<0||ay>=scale||bx<0||bx>=scale||by<0||by>=scale||op<0||op>2||
       (op==1&&bj==NULL)||(op==0&&bj!=NULL)){
        invalid(env,"native motion tile geometry");return NULL;
    }
    int count=tw*th,outputs=w*h;
    if((*env)->GetArrayLength(env,aj)!=count||(bj!=NULL&&(*env)->GetArrayLength(env,bj)!=count)){
        invalid(env,"native motion tile length");return NULL;
    }
    jshort ta[71*71],tb[71*71];uint16_t a[71*71],b[71*71],result[4096];jint out[4096];
    (*env)->GetShortArrayRegion(env,aj,0,count,ta);if((*env)->ExceptionCheck(env))return NULL;
    if(bj!=NULL){(*env)->GetShortArrayRegion(env,bj,0,count,tb);if((*env)->ExceptionCheck(env))return NULL;}
    unsigned max=(1U<<depth)-1;
    for(int i=0;i<count;i++){if((unsigned)ta[i]>max||(bj!=NULL&&(unsigned)tb[i]>max)){invalid(env,"native motion tile sample");return NULL;}a[i]=(uint16_t)ta[i];if(bj!=NULL)b[i]=(uint16_t)tb[i];}
    elite_motion_plane pa={a,(size_t)count,(uint32_t)tw,(uint32_t)th,(uint32_t)depth},pb={b,(size_t)count,(uint32_t)tw,(uint32_t)th,(uint32_t)depth};
    int32_t rc;
    if(op==0)rc=elite_hevc_motion_predict(&pa,off,off,ax,ay,w,h,chroma?1U:0U,result,outputs);
    else if(op==1)rc=elite_hevc_motion_bipredict(&pa,&pb,off,off,ax,ay,bx,by,w,h,chroma?1U:0U,result,outputs);
    else rc=elite_hevc_motion_weighted(&pa,bj==NULL?NULL:&pb,off,off,ax,ay,bx,by,w,h,chroma?1U:0U,denom,wa,oa,wb,ob,result,outputs);
    if(rc!=ELITE_MOTION_OK){invalid(env,"native motion prediction");return NULL;}
    for(int i=0;i<outputs;i++)out[i]=result[i];
    jintArray output=(*env)->NewIntArray(env,outputs);if(output==NULL)return NULL;
    (*env)->SetIntArrayRegion(env,output,0,outputs,out);return output;
}

// Private bounded finite Matroska index bridge. Payload stays in the original
// MediaInput; only exact offsets and metadata are copied to Java.
#include "elite_original_matroska.h"
static void write32(uint8_t **p,uint32_t v){for(int i=0;i<4;i++){*(*p)++=(uint8_t)(v&255U);v>>=8;}}
static void write64(uint8_t **p,uint64_t v){for(int i=0;i<8;i++){*(*p)++=(uint8_t)(v&255U);v>>=8;}}
JNIEXPORT jbyteArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_demuxNative
 (JNIEnv *env,jclass cls,jbyteArray media){
    (void)cls;
    if(media==NULL){invalid(env,"native Matroska media");return NULL;}
    jsize n=(*env)->GetArrayLength(env,media);
    if(n<1||n>8*1024*1024){invalid(env,"native Matroska size");return NULL;}
    const size_t tcap=64,pcap=100000;
    elite_mkv_track *t=calloc(tcap,sizeof(*t));elite_mkv_packet *p=calloc(pcap,sizeof(*p));
    jbyte *bytes=NULL;uint8_t *encoded=NULL;jbyteArray result=NULL;bool bad=false,oom=false;
    if(t==NULL||p==NULL){oom=true;goto cleanup;}
    bytes=(*env)->GetByteArrayElements(env,media,NULL);if(bytes==NULL)goto cleanup;
    size_t nt=0,np=0;int rc=elite_mkv_index((const uint8_t *)bytes,(size_t)n,t,tcap,p,pcap,&nt,&np);
    (*env)->ReleaseByteArrayElements(env,media,bytes,JNI_ABORT);bytes=NULL;
    if(rc!=ELITE_MKV_OK||nt==0||nt>tcap||np>pcap){bad=true;goto cleanup;}
    size_t size=12+np*28;
    for(size_t i=0;i<nt;i++){if(t[i].codec_size==0||t[i].codec_size>384){bad=true;goto cleanup;}size+=56+t[i].codec_size;}
    encoded=malloc(size);if(encoded==NULL){oom=true;goto cleanup;}
    uint8_t *at=encoded;
    write32(&at,0x314b564dU);write32(&at,(uint32_t)nt);write32(&at,(uint32_t)np);
    for(size_t i=0;i<nt;i++){
        write64(&at,t[i].id);write64(&at,t[i].type);write64(&at,t[i].default_duration_ns);write64(&at,t[i].private_offset);
        write32(&at,t[i].private_size);write32(&at,t[i].sample_rate);write32(&at,t[i].channels);write32(&at,t[i].bit_depth);
        write32(&at,t[i].codec_size);write32(&at,t[i].packet_count);memcpy(at,t[i].codec_utf8,t[i].codec_size);at+=t[i].codec_size;
    }
    for(size_t i=0;i<np;i++){write64(&at,p[i].offset);write64(&at,(uint64_t)p[i].pts_ns);write32(&at,p[i].size);write32(&at,p[i].track_index);write32(&at,p[i].key);}
    if((size_t)(at-encoded)!=size){bad=true;goto cleanup;}
    result=(*env)->NewByteArray(env,(jsize)size);
    if(result!=NULL)(*env)->SetByteArrayRegion(env,result,0,(jsize)size,(const jbyte *)encoded);
cleanup:
    if(bytes!=NULL)(*env)->ReleaseByteArrayElements(env,media,bytes,JNI_ABORT);
    free(encoded);free(p);free(t);
    if(oom){jclass c=(*env)->FindClass(env,"java/lang/OutOfMemoryError");if(c!=NULL)(*env)->ThrowNew(env,c,"native Matroska index");return NULL;}
    if(bad){invalid(env,"native Matroska bounds");return NULL;}
    return result;
}

// Exact shared single-frame portable FLAC decode path. Java keeps whole-file MD5 handling.
#include "elite_original_flac.h"
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_flacNative
 (JNIEnv *env,jclass cls,jbyteArray private_data,jbyteArray frame){
    (void)cls;
    if(private_data==NULL||frame==NULL){invalid(env,"native FLAC input");return NULL;}
    jsize ps=(*env)->GetArrayLength(env,private_data),fs=(*env)->GetArrayLength(env,frame);
    if(ps<34||ps>4*1024*1024||fs<1||fs>4*1024*1024){invalid(env,"native FLAC input size");return NULL;}
    const size_t cap=65535U*8U;
    int32_t *out=malloc(cap*sizeof(*out));jbyte *pd=NULL,*fr=NULL;jintArray result=NULL;bool bad=false,oom=false;
    if(out==NULL){oom=true;goto cleanup;}
    pd=(*env)->GetByteArrayElements(env,private_data,NULL);if(pd==NULL)goto cleanup;
    fr=(*env)->GetByteArrayElements(env,frame,NULL);if(fr==NULL)goto cleanup;
    elite_flac_info info={0,0,0,0};size_t count=0;
    int rc=elite_flac_decode_frame((const uint8_t *)pd,(size_t)ps,(const uint8_t *)fr,(size_t)fs,out,cap,&info,&count);
    if(rc!=ELITE_FLAC_OK||count<1||count>cap||info.channels<1||info.channels>8||info.bits<4||info.bits>32||info.block_samples<1||count!=(size_t)info.channels*info.block_samples){bad=true;goto cleanup;}
    result=(*env)->NewIntArray(env,(jsize)count+4);if(result==NULL)goto cleanup;
    jint header[4]={(jint)info.sample_rate,(jint)info.channels,(jint)info.bits,(jint)info.block_samples};
    (*env)->SetIntArrayRegion(env,result,0,4,header);
    if(!(*env)->ExceptionCheck(env))(*env)->SetIntArrayRegion(env,result,4,(jsize)count,out);
cleanup:
    if(fr!=NULL)(*env)->ReleaseByteArrayElements(env,frame,fr,JNI_ABORT);
    if(pd!=NULL)(*env)->ReleaseByteArrayElements(env,private_data,pd,JNI_ABORT);
    free(out);
    if(oom){jclass c=(*env)->FindClass(env,"java/lang/OutOfMemoryError");if(c!=NULL)(*env)->ThrowNew(env,c,"native FLAC samples");return NULL;}
    if(bad){invalid(env,"native FLAC frame");return NULL;}
    return result;
}

// Finite local synthetic TS/PES bridge. Native PTS remains 90 kHz; Java converts
// using the exact original transport convention.
#include "elite_original_ts.h"
JNIEXPORT jbyteArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_tsNative
 (JNIEnv *env,jclass cls,jbyteArray media){
    (void)cls;
    if(media==NULL){invalid(env,"native TS input");return NULL;}
    jsize n=(*env)->GetArrayLength(env,media);
    if(n<1||n>8*1024*1024||n%188!=0){invalid(env,"native TS size");return NULL;}
    const size_t sc=128,pc=100000;
    elite_ts_stream *streams=calloc(sc,sizeof(*streams));elite_ts_pes *packets=calloc(pc,sizeof(*packets));uint8_t *arena=malloc((size_t)n),*encoded=NULL;jbyte *data=NULL;jbyteArray result=NULL;bool bad=false,oom=false;
    if(streams==NULL||packets==NULL||arena==NULL){oom=true;goto cleanup;}
    data=(*env)->GetByteArrayElements(env,media,NULL);if(data==NULL)goto cleanup;
    size_t ns=0,np=0,na=0;
    int rc=elite_ts_demux((const uint8_t *)data,(size_t)n,streams,sc,packets,pc,arena,(size_t)n,&ns,&np,&na);
    (*env)->ReleaseByteArrayElements(env,media,data,JNI_ABORT);data=NULL;
    if(rc!=ELITE_TS_OK||ns>sc||np>pc||na>(size_t)n){bad=true;goto cleanup;}
    size_t len=16+ns*8+np*32+na;encoded=malloc(len);if(encoded==NULL){oom=true;goto cleanup;}
    uint8_t *at=encoded;write32(&at,0x31535445U);write32(&at,(uint32_t)ns);write32(&at,(uint32_t)np);write32(&at,(uint32_t)na);
    for(size_t i=0;i<ns;i++){write32(&at,streams[i].pid);write32(&at,streams[i].stream_type);}
    for(size_t i=0;i<np;i++){write32(&at,packets[i].pid);write32(&at,packets[i].stream_type);write32(&at,packets[i].size);write32(&at,packets[i].finish_phase);write64(&at,(uint64_t)packets[i].pts90k);write64(&at,packets[i].payload_offset);}
    memcpy(at,arena,na);at+=na;
    if((size_t)(at-encoded)!=len){bad=true;goto cleanup;}
    result=(*env)->NewByteArray(env,(jsize)len);if(result!=NULL)(*env)->SetByteArrayRegion(env,result,0,(jsize)len,(const jbyte *)encoded);
cleanup:
    if(data!=NULL)(*env)->ReleaseByteArrayElements(env,media,data,JNI_ABORT);
    free(encoded);free(arena);free(packets);free(streams);
    if(oom){jclass c=(*env)->FindClass(env,"java/lang/OutOfMemoryError");if(c!=NULL)(*env)->ThrowNew(env,c,"native TS buffers");return NULL;}
    if(bad){invalid(env,"native TS demux");return NULL;}
    return result;
}

// Explicit opt-in PCM16 conversion, with separate legacy WAV and Matroska IMA
// rounding. Full-depth 24/32-bit and partial valid-bit PCM stay in Java.
#include "elite_original_audio.h"
_Static_assert(_Generic((jshort)0,int16_t:1,default:0),"JNI jshort and C int16_t must be compatible");
JNIEXPORT jshortArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_audioNative
 (JNIEnv *env,jclass cls,jbyteArray bytes,jint op,jint param,jint extra,jintArray coefficients){
    (void)cls;
    if(bytes==NULL){invalid(env,"native PCM input");return NULL;}
    jsize n=(*env)->GetArrayLength(env,bytes);
    if(n<0||n>4*1024*1024){invalid(env,"native PCM size");return NULL;}
    size_t cap=0,rows=0;int32_t coef[512];
    switch(op){
    case 0:
        if((param!=8&&param!=16&&param!=24&&param!=32)||(extra!=0&&extra!=1)||n%(param/8)!=0){invalid(env,"native PCM geometry");return NULL;}
        cap=(size_t)n/(unsigned)(param/8);break;
    case 1:
        if(param!=0&&param!=1){invalid(env,"native G711 mode");return NULL;}cap=(size_t)n;break;
    case 2:
        if(param<1||param>2||(extra!=0&&extra!=1)||n<4*param||(n-4*param)%(4*param)!=0){invalid(env,"native IMA geometry");return NULL;}
        cap=(size_t)param+(size_t)(n-4*param)*2;break;
    case 3:
        if(param<1||param>2||n<7*param||coefficients==NULL){invalid(env,"native MS ADPCM geometry");return NULL;}
        {jsize cn=(*env)->GetArrayLength(env,coefficients);if(cn<2||cn>512||cn%2!=0){invalid(env,"native MS ADPCM coefficients");return NULL;}
         rows=(size_t)cn/2;(*env)->GetIntArrayRegion(env,coefficients,0,cn,coef);if((*env)->ExceptionCheck(env))return NULL;}
        cap=(size_t)(2*param)+(size_t)(n-7*param)*2;break;
    case 4:
        if((param!=32&&param!=64)||extra<1||extra>8||n<1||n%((param/8)*extra)!=0){invalid(env,"native float PCM geometry");return NULL;}
        cap=(size_t)n/(unsigned)(param/8);break;
    default:invalid(env,"native PCM operation");return NULL;
    }
    if(cap>8U*1024U*1024U){invalid(env,"native PCM output bound");return NULL;}
    int16_t *out=malloc((cap?cap:1)*sizeof(*out));if(out==NULL){jclass e=(*env)->FindClass(env,"java/lang/OutOfMemoryError");if(e!=NULL)(*env)->ThrowNew(env,e,"native PCM output");return NULL;}
    jbyte *p=NULL;uint8_t empty=0;const uint8_t *data=&empty;
    if(n!=0){p=(*env)->GetByteArrayElements(env,bytes,NULL);if(p==NULL){free(out);return NULL;}data=(const uint8_t *)p;}
    size_t count=0;int rc;
    switch(op){
    case 0:rc=elite_audio_pcm(data,(size_t)n,(uint32_t)param,(uint32_t)extra,out,cap,&count);break;
    case 1:rc=elite_audio_g711(data,(size_t)n,(uint32_t)param,out,cap,&count);break;
    case 2:rc=elite_audio_ima(data,(size_t)n,(uint32_t)param,(uint32_t)extra,out,cap,&count);break;
    case 3:rc=elite_audio_ms(data,(size_t)n,(uint32_t)param,coef,rows,out,cap,&count);break;
    default:rc=elite_audio_float(data,(size_t)n,(uint32_t)param,(uint32_t)extra,out,cap,&count);break;
    }
    if(p!=NULL)(*env)->ReleaseByteArrayElements(env,bytes,p,JNI_ABORT);
    if(rc!=ELITE_AUDIO_OK||count!=cap){free(out);invalid(env,"native PCM malformed packet");return NULL;}
    jshortArray result=(*env)->NewShortArray(env,(jsize)count);
    if(result!=NULL&&count!=0)(*env)->SetShortArrayRegion(env,result,0,(jsize)count,out);
    free(out);return result;
}
