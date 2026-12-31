// Original integer HEVC inverse-transform kernel, opt-in validation only.
#include <jni.h>
#include <stdint.h>
#include <stdbool.h>
#include <string.h>

static const int16_t t4[16]={
    64,64,64,64,
    83,36,-36,-83,
    64,-64,-64,64,
    36,-83,83,-36
};
static const int16_t t8[64]={
    64,64,64,64,64,64,64,64,
    89,75,50,18,-18,-50,-75,-89,
    83,36,-36,-83,-83,-36,36,83,
    75,-18,-89,-50,50,89,18,-75,
    64,-64,-64,64,64,-64,-64,64,
    50,-89,18,75,-75,-18,89,-50,
    36,-83,83,-36,-36,83,-83,36,
    18,-50,75,-89,89,-75,50,-18
};
static const int16_t dst4[16]={
    29,55,74,84,
    74,74,0,-74,
    84,-29,-74,55,
    55,-84,74,-29
};
static const int16_t t16[256]={
    64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,
    90,87,80,70,57,43,25,9,-9,-25,-43,-57,-70,-80,-87,-90,
    89,75,50,18,-18,-50,-75,-89,-89,-75,-50,-18,18,50,75,89,
    87,57,9,-43,-80,-90,-70,-25,25,70,90,80,43,-9,-57,-87,
    83,36,-36,-83,-83,-36,36,83,83,36,-36,-83,-83,-36,36,83,
    80,9,-70,-87,-25,57,90,43,-43,-90,-57,25,87,70,-9,-80,
    75,-18,-89,-50,50,89,18,-75,-75,18,89,50,-50,-89,-18,75,
    70,-43,-87,9,90,25,-80,-57,57,80,-25,-90,-9,87,43,-70,
    64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,
    57,-80,-25,90,-9,-87,43,70,-70,-43,87,9,-90,25,80,-57,
    50,-89,18,75,-75,-18,89,-50,-50,89,-18,-75,75,18,-89,50,
    43,-90,57,25,-87,70,9,-80,80,-9,-70,87,-25,-57,90,-43,
    36,-83,83,-36,-36,83,-83,36,36,-83,83,-36,-36,83,-83,36,
    25,-70,90,-80,43,9,-57,87,-87,57,-9,-43,80,-90,70,-25,
    18,-50,75,-89,89,-75,50,-18,-18,50,-75,89,-89,75,-50,18,
    9,-25,43,-57,70,-80,87,-90,90,-87,80,-70,57,-43,25,-9
};
static const int16_t t32[1024]={
    64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,
    90,90,88,85,82,78,73,67,61,54,46,38,31,22,13,4,-4,-13,-22,-31,-38,-46,-54,-61,-67,-73,-78,-82,-85,-88,-90,-90,
    90,87,80,70,57,43,25,9,-9,-25,-43,-57,-70,-80,-87,-90,-90,-87,-80,-70,-57,-43,-25,-9,9,25,43,57,70,80,87,90,
    90,82,67,46,22,-4,-31,-54,-73,-85,-90,-88,-78,-61,-38,-13,13,38,61,78,88,90,85,73,54,31,4,-22,-46,-67,-82,-90,
    89,75,50,18,-18,-50,-75,-89,-89,-75,-50,-18,18,50,75,89,89,75,50,18,-18,-50,-75,-89,-89,-75,-50,-18,18,50,75,89,
    88,67,31,-13,-54,-82,-90,-78,-46,-4,38,73,90,85,61,22,-22,-61,-85,-90,-73,-38,4,46,78,90,82,54,13,-31,-67,-88,
    87,57,9,-43,-80,-90,-70,-25,25,70,90,80,43,-9,-57,-87,-87,-57,-9,43,80,90,70,25,-25,-70,-90,-80,-43,9,57,87,
    85,46,-13,-67,-90,-73,-22,38,82,88,54,-4,-61,-90,-78,-31,31,78,90,61,4,-54,-88,-82,-38,22,73,90,67,13,-46,-85,
    83,36,-36,-83,-83,-36,36,83,83,36,-36,-83,-83,-36,36,83,83,36,-36,-83,-83,-36,36,83,83,36,-36,-83,-83,-36,36,83,
    82,22,-54,-90,-61,13,78,85,31,-46,-90,-67,4,73,88,38,-38,-88,-73,-4,67,90,46,-31,-85,-78,-13,61,90,54,-22,-82,
    80,9,-70,-87,-25,57,90,43,-43,-90,-57,25,87,70,-9,-80,-80,-9,70,87,25,-57,-90,-43,43,90,57,-25,-87,-70,9,80,
    78,-4,-82,-73,13,85,67,-22,-88,-61,31,90,54,-38,-90,-46,46,90,38,-54,-90,-31,61,88,22,-67,-85,-13,73,82,4,-78,
    75,-18,-89,-50,50,89,18,-75,-75,18,89,50,-50,-89,-18,75,75,-18,-89,-50,50,89,18,-75,-75,18,89,50,-50,-89,-18,75,
    73,-31,-90,-22,78,67,-38,-90,-13,82,61,-46,-88,-4,85,54,-54,-85,4,88,46,-61,-82,13,90,38,-67,-78,22,90,31,-73,
    70,-43,-87,9,90,25,-80,-57,57,80,-25,-90,-9,87,43,-70,-70,43,87,-9,-90,-25,80,57,-57,-80,25,90,9,-87,-43,70,
    67,-54,-78,38,85,-22,-90,4,90,13,-88,-31,82,46,-73,-61,61,73,-46,-82,31,88,-13,-90,-4,90,22,-85,-38,78,54,-67,
    64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,64,-64,-64,64,
    61,-73,-46,82,31,-88,-13,90,-4,-90,22,85,-38,-78,54,67,-67,-54,78,38,-85,-22,90,4,-90,13,88,-31,-82,46,73,-61,
    57,-80,-25,90,-9,-87,43,70,-70,-43,87,9,-90,25,80,-57,-57,80,25,-90,9,87,-43,-70,70,43,-87,-9,90,-25,-80,57,
    54,-85,-4,88,-46,-61,82,13,-90,38,67,-78,-22,90,-31,-73,73,31,-90,22,78,-67,-38,90,-13,-82,61,46,-88,4,85,-54,
    50,-89,18,75,-75,-18,89,-50,-50,89,-18,-75,75,18,-89,50,50,-89,18,75,-75,-18,89,-50,-50,89,-18,-75,75,18,-89,50,
    46,-90,38,54,-90,31,61,-88,22,67,-85,13,73,-82,4,78,-78,-4,82,-73,-13,85,-67,-22,88,-61,-31,90,-54,-38,90,-46,
    43,-90,57,25,-87,70,9,-80,80,-9,-70,87,-25,-57,90,-43,-43,90,-57,-25,87,-70,-9,80,-80,9,70,-87,25,57,-90,43,
    38,-88,73,-4,-67,90,-46,-31,85,-78,13,61,-90,54,22,-82,82,-22,-54,90,-61,-13,78,-85,31,46,-90,67,4,-73,88,-38,
    36,-83,83,-36,-36,83,-83,36,36,-83,83,-36,-36,83,-83,36,36,-83,83,-36,-36,83,-83,36,36,-83,83,-36,-36,83,-83,36,
    31,-78,90,-61,4,54,-88,82,-38,-22,73,-90,67,-13,-46,85,-85,46,13,-67,90,-73,22,38,-82,88,-54,-4,61,-90,78,-31,
    25,-70,90,-80,43,9,-57,87,-87,57,-9,-43,80,-90,70,-25,-25,70,-90,80,-43,-9,57,-87,87,-57,9,43,-80,90,-70,25,
    22,-61,85,-90,73,-38,-4,46,-78,90,-82,54,-13,-31,67,-88,88,-67,31,13,-54,82,-90,78,-46,4,38,-73,90,-85,61,-22,
    18,-50,75,-89,89,-75,50,-18,-18,50,-75,89,-89,75,-50,18,18,-50,75,-89,89,-75,50,-18,-18,50,-75,89,-89,75,-50,18,
    13,-38,61,-78,88,-90,85,-73,54,-31,4,22,-46,67,-82,90,-90,82,-67,46,-22,-4,31,-54,73,-85,90,-88,78,-61,38,-13,
    9,-25,43,-57,70,-80,87,-90,90,-87,80,-70,57,-43,25,-9,-9,25,-43,57,-70,80,-87,90,-90,87,-80,70,-57,43,-25,9,
    4,-13,22,-31,38,-46,54,-61,67,-73,78,-82,85,-88,90,-90,90,-90,88,-85,82,-78,73,-67,61,-54,46,-38,31,-22,13,-4
};

// All sums are bounded by 32 * 32768 * 90 plus the rounding bias.
static inline int32_t rounded(int32_t v,unsigned shift){
    uint32_t bias=1U<<(shift-1);v+=(int32_t)bias;
    uint32_t mask=(bias<<1)-1U;
    // Portable floor shift without signed-shift or integer-division assumptions.
    int32_t q=v>=0?(int32_t)((uint32_t)v>>shift):-(int32_t)(((uint32_t)(-v)+mask)>>shift);
    return q<-32768?-32768:q>32767?32767:q;
}
// Constant width permits vectorization and removes variable row-stride branches.
#define TRANSFORM(N) \
static void transform##N(const jint *restrict coeff,jint *restrict out,const int16_t *restrict basis,unsigned shift){ \
    int32_t tmp[(N)*(N)]={0}; \
    for(int k=0;k<(N);k++)for(int x=0;x<(N);x++){int32_t v=coeff[k*(N)+x];if(v==0)continue;int32_t *row=tmp+x*(N);const int16_t *brow=basis+k*(N);for(int y=0;y<(N);y++)row[y]+=(int32_t)brow[y]*v;} \
    for(int i=0;i<(N)*(N);i++)tmp[i]=rounded(tmp[i],7); \
    for(int k=0;k<(N);k++)for(int y=0;y<(N);y++){int32_t v=tmp[k*(N)+y];if(v==0)continue;jint *row=out+y*(N);const int16_t *brow=basis+k*(N);for(int x=0;x<(N);x++)row[x]+=(int32_t)brow[x]*v;} \
    for(int i=0;i<(N)*(N);i++)out[i]=rounded(out[i],shift); \
}
TRANSFORM(4)
TRANSFORM(8)
TRANSFORM(16)
TRANSFORM(32)
#undef TRANSFORM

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
    (*env)->GetIntArrayRegion(env,input,0,n*n,coeff);if((*env)->ExceptionCheck(env))return NULL;
    int nz=0;for(int i=0;i<n*n;i++){if(coeff[i]<-32768||coeff[i]>32767){invalid(env,"coefficient range");return NULL;}nz+=coeff[i]!=0;}
    memset(out,0,(size_t)n*n*sizeof(out[0]));
    if(nz!=0){
        if(!dst&&nz==1&&coeff[0]!=0){int32_t dc=rounded(64*coeff[0],7);for(int i=0;i<n*n;i++)out[i]=rounded(64*dc,20-depth);}
        else{
            switch(n){
                case 4:transform4(coeff,out,dst?dst4:t4,20-depth);break;
                case 8:transform8(coeff,out,t8,20-depth);break;
                case 16:transform16(coeff,out,t16,20-depth);break;
                default:transform32(coeff,out,t32,20-depth);break;
            }
        }
    }
    jintArray result=(*env)->NewIntArray(env,n*n);if(result==NULL)return NULL;
    (*env)->SetIntArrayRegion(env,result,0,n*n,out);return result;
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
