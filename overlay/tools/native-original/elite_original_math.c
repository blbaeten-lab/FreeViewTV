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
