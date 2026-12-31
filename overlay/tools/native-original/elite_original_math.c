// Original integer HEVC inverse-transform kernel, opt-in validation only.
#include <jni.h>
#include <stdint.h>
#include <stdbool.h>
#include <string.h>

static const int16_t t4[4][4]={{64,64,64,64},{83,36,-36,-83},{64,-64,-64,64},{36,-83,83,-36}};
static const int16_t t8[8][8]={{64,64,64,64,64,64,64,64},{89,75,50,18,-18,-50,-75,-89},{83,36,-36,-83,-83,-36,36,83},{75,-18,-89,-50,50,89,18,-75},{64,-64,-64,64,64,-64,-64,64},{50,-89,18,75,-75,-18,89,-50},{36,-83,83,-36,-36,83,-83,36},{18,-50,75,-89,89,-75,50,-18}};
static const int16_t dst4[4][4]={{29,55,74,84},{74,74,0,-74},{84,-29,-74,55},{55,-84,74,-29}};
static const int16_t cos_table[33]={90,90,90,90,89,88,87,85,83,82,80,78,75,73,70,67,64,61,57,54,50,46,43,38,36,31,25,22,18,13,9,4,0};

static int32_t rounded(int64_t v,int shift){
    const int64_t div=(int64_t)1<<shift;v+=div/2;
    // Java signed right shift = floor division, independent of C signed shift rules.
    int64_t q=v>=0?v/div:-((-v+div-1)/div);
    return (int32_t)(q<-32768?-32768:q>32767?32767:q);
}
static void matrix(int n,bool dst,int16_t basis[32][32]){
    for(int k=0;k<n;k++)for(int x=0;x<n;x++){
        if(dst){basis[k][x]=dst4[k][x];continue;}
        if(n==4){basis[k][x]=t4[k][x];continue;}
        if(n==8){basis[k][x]=t8[k][x];continue;}
        if(k==0){basis[k][x]=64;continue;}
        int a=(k*(2*x+1)*(32/n))%128;if(a>64)a=128-a;
        basis[k][x]=a<=32?cos_table[a]:-cos_table[64-a];
    }
}
static void invalid(JNIEnv *env,const char *why){
    jclass cls=(*env)->FindClass(env,"java/lang/IllegalArgumentException");
    if(cls!=NULL)(*env)->ThrowNew(env,cls,why);
}
JNIEXPORT jintArray JNICALL Java_com_freeview_tv_proprietary_OriginalHevcNativeMath_inverseNative
  (JNIEnv *env,jclass cls,jintArray input,jint n,jint depth,jboolean dst){
    (void)cls;
    if((n!=4&&n!=8&&n!=16&&n!=32)||(depth!=8&&depth!=10)||(dst&&n!=4)||input==NULL||
       (*env)->GetArrayLength(env,input)!=n*n){invalid(env,"HEVC native transform");return NULL;}
    jint coeff[1024],out[1024];int32_t tmp[1024];int16_t basis[32][32];
    (*env)->GetIntArrayRegion(env,input,0,n*n,coeff);if((*env)->ExceptionCheck(env))return NULL;
    int nz=0;for(int i=0;i<n*n;i++){if(coeff[i]<-32768||coeff[i]>32767){invalid(env,"coefficient range");return NULL;}nz+=coeff[i]!=0;}
    memset(out,0,(size_t)n*n*sizeof(out[0]));
    if(nz!=0){
        if(!dst&&nz==1&&coeff[0]!=0){int32_t dc=rounded(64LL*coeff[0],7);for(int i=0;i<n*n;i++)out[i]=rounded(64LL*dc,20-depth);}
        else{
            memset(tmp,0,(size_t)n*n*sizeof(tmp[0]));matrix(n,dst!=0,basis);
            for(int k=0;k<n;k++)for(int x=0;x<n;x++){int32_t v=coeff[k*n+x];if(v==0)continue;for(int y=0;y<n;y++)tmp[x*n+y]+=(int32_t)basis[k][y]*v;}
            for(int i=0;i<n*n;i++)tmp[i]=rounded(tmp[i],7);
            for(int k=0;k<n;k++)for(int y=0;y<n;y++){int32_t v=tmp[k*n+y];if(v==0)continue;for(int x=0;x<n;x++)out[y*n+x]+=(int32_t)basis[k][x]*v;}
            for(int i=0;i<n*n;i++)out[i]=rounded(out[i],20-depth);
        }
    }
    jintArray result=(*env)->NewIntArray(env,n*n);if(result==NULL)return NULL;
    (*env)->SetIntArrayRegion(env,result,0,n*n,out);return result;
}
