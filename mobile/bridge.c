#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "_cgo_export.h"

/* Use UTF-8 byte arrays on both sides. JNI modified UTF-8 corrupts emoji. */
static char *argument(JNIEnv *env, jbyteArray input) {
    jsize n = (*env)->GetArrayLength(env, input);
    char *bytes = calloc((size_t)n + 1, 1);
    if (bytes) (*env)->GetByteArrayRegion(env, input, 0, n, (jbyte *)bytes);
    return bytes;
}
static jbyteArray result(JNIEnv *env, char *bytes) {
    if (!bytes) return NULL;
    jsize n = (jsize)strlen(bytes);
    jbyteArray out = (*env)->NewByteArray(env, n);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, n, (jbyte *)bytes);
    free(bytes);
    return out;
}
JNIEXPORT jbyteArray JNICALL Java_com_voidmsg_android_Core_start(JNIEnv *env, jclass type, jbyteArray input) {
    char *p = argument(env, input);
    if (!p) return NULL;
    char *v = voidcore_start(p);
    free(p);
    return result(env, v);
}
JNIEXPORT jbyteArray JNICALL Java_com_voidmsg_android_Core_invoke(JNIEnv *env, jclass type, jbyteArray input) {
    char *p = argument(env, input);
    if (!p) return NULL;
    char *v = voidcore_call(p);
    free(p);
    return result(env, v);
}
JNIEXPORT jbyteArray JNICALL Java_com_voidmsg_android_Core_event(JNIEnv *env, jclass type) { return result(env, voidcore_event()); }
