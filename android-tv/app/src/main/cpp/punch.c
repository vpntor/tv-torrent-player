#define _FILE_OFFSET_BITS 64
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <linux/falloc.h>
#include <sys/types.h>

/* Use 64-bit offsets on both ABIs for files larger than 2 GiB. */
JNIEXPORT jint JNICALL
Java_org_tvtorrentplayer_tv_playback_PlayedPieceEvictor_punchHole(
        JNIEnv *env, jclass clazz, jobject fd_obj, jlong offset, jlong length) {
    (void) clazz;
    jclass fd_class = (*env)->GetObjectClass(env, fd_obj);
    jfieldID descriptor = (*env)->GetFieldID(env, fd_class, "descriptor", "I");
    if (descriptor == NULL) {
        (*env)->ExceptionClear(env);
        return EINVAL;
    }
    int fd = (*env)->GetIntField(env, fd_obj, descriptor);
    if (fallocate64(fd, FALLOC_FL_PUNCH_HOLE | FALLOC_FL_KEEP_SIZE,
                    (off64_t) offset, (off64_t) length) != 0) {
        return errno;
    }
    return 0;
}
