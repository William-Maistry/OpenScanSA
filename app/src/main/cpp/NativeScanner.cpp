#include <jni.h>

extern "C"
JNIEXPORT jstring JNICALL
Java_com_openscansa_app_camera_NativeScanner_decodePDF417(
        JNIEnv* env,
        jobject,
        jbyteArray,
        jint,
        jint)
{
    return nullptr;
}