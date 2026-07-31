#include <jni.h>
#include <string>

#include "scanner.h"

extern "C"
JNIEXPORT jstring JNICALL
Java_com_openscansa_app_camera_NativeScanner_decodePDF417(
        JNIEnv* env,
        jobject,
        jbyteArray imageData,
        jint width,
        jint height)
{
    if (imageData == nullptr)
        return nullptr;

    jbyte* bytes = env->GetByteArrayElements(imageData, nullptr);

    std::string result = DecodePDF417(
            reinterpret_cast<uint8_t*>(bytes),
            width,
            height);

    env->ReleaseByteArrayElements(imageData, bytes, JNI_ABORT);

    if (result.empty())
        return nullptr;

    return env->NewStringUTF(result.c_str());
}