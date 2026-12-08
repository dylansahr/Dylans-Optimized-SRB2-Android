LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := SDL3
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/core/prefab/modules/SDL3-Headers/include
LOCAL_SRC_FILES := core/prefab/modules/SDL3-shared/libs/android.$(TARGET_ARCH_ABI)/libSDL3.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := SDL3_mixer
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/mixer/prefab/modules/SDL3_mixer-shared/include
LOCAL_SRC_FILES := mixer/prefab/modules/SDL3_mixer-shared/libs/android.$(TARGET_ARCH_ABI)/libSDL3_mixer.so
LOCAL_SHARED_LIBRARIES := SDL3
include $(PREBUILT_SHARED_LIBRARY)

