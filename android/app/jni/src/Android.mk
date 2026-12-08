LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)

ANDROID := 1

LOCAL_MODULE := main



SRB2_PATH := ../../../..

SRC_JNI := .
SRC_MAIN := $(SRB2_PATH)/src

SRC_HWR := $(SRC_MAIN)/hardware/
SRC_SDL := $(SRC_MAIN)/sdl/
SRC_MINIUPNPC := $(SRB2_PATH)/libs/miniupnpc

SRC_APK := $(SRC_MAIN)/android/
SRC_XTRA := $(SRC_MAIN)/xtra/

ifeq ($(OS),Windows_NT)
WINDOWSHELL=1
endif

MAKE_DIR := $(LOCAL_PATH)/$(SRC_MAIN)/Makefile.d
XTRA_MAKE_DIR := $(LOCAL_PATH)/$(SRC_XTRA)/Makefile.d




LOCAL_CFLAGS += -DUNIXCOMMON -DLINUX \
				-DHAVE_SDL -DHAVE_MIXER -DHAVE_SDL3_MIDI \
				-DHWRENDER -DNOTHAVE_GLES -DNOTHAVE_GLES2 -DZ7_PPMD_SUPPORT -DZ7_EXTRACT_ONLY \
				-DTOUCHINPUTS -DDIRECTFULLSCREEN \
				-DHAVE_ZLIB -DHAVE_PNG -DHAVE_CURL \
				-DHAVE_MINIUPNPC -DMINIUPNP_STATICLIB \
				-DMINIUPNPC_SET_SOCKET_TIMEOUT -D_BSD_SOURCE -D_DEFAULT_SOURCE -D_XOPEN_SOURCE=600 \
				-DHAVE_WHANDLE -DHAVE_THREADS -DLOGCAT -DCOMPVERSION \
				-DNONX86 -DNOASM -DNOMUMBLE -DNOEXECINFO -DANDROID \
				-DLUA_ANDROID



List = $(addprefix $(dir $(1)),$(file <$(strip $(1))))

LOCAL_C_INCLUDES += $(LOCAL_PATH) \
	$(LOCAL_PATH)/$(SRC_MINIUPNPC) \
	$(LOCAL_PATH)/$(SRC_MINIUPNPC)/include \
	$(LOCAL_PATH)/$(SRC_MINIUPNPC)/include/miniupnpc \
	$(LOCAL_PATH)/$(SRC_MINIUPNPC)/src



LOCAL_SRC_FILES := $(call List,$(LOCAL_PATH)/$(SRC_JNI)/Sourcefile)


LOCAL_SRC_FILES += $(call List,$(LOCAL_PATH)/$(SRC_MAIN)/Sourcefile)
LOCAL_SRC_FILES += $(call List,$(LOCAL_PATH)/$(SRC_MAIN)/blua/Sourcefile)
LOCAL_SRC_FILES += $(call List,$(LOCAL_PATH)/$(SRC_MAIN)/netcode/Sourcefile)
LOCAL_SRC_FILES += $(call List,$(LOCAL_PATH)/$(SRC_HWR)/Sourcefile)
LOCAL_SRC_FILES += $(call List,$(LOCAL_PATH)/$(SRC_SDL)/Sourcefile)

LOCAL_SRC_FILES += $(SRC_SDL)/mixer_sound.c $(SRC_SDL)/i_threads.c


LOCAL_SRC_FILES += $(SRC_SDL)/ogl_sdl.c
LOCAL_SRC_FILES += $(SRC_MAIN)/comptime.c $(SRC_MAIN)/md5.c $(SRC_MAIN)/apng.c
LOCAL_SRC_FILES += $(SRC_MINIUPNPC)/src/igd_desc_parse.c \
	$(SRC_MINIUPNPC)/src/miniupnpc.c \
	$(SRC_MINIUPNPC)/src/minixml.c \
	$(SRC_MINIUPNPC)/src/minisoap.c \
	$(SRC_MINIUPNPC)/src/minissdpc.c \
	$(SRC_MINIUPNPC)/src/miniwget.c \
	$(SRC_MINIUPNPC)/src/upnpcommands.c \
	$(SRC_MINIUPNPC)/src/upnpdev.c \
	$(SRC_MINIUPNPC)/src/upnpreplyparse.c \
	$(SRC_MINIUPNPC)/src/upnperrors.c \
	$(SRC_MINIUPNPC)/src/connecthostport.c \
	$(SRC_MINIUPNPC)/src/portlistingparse.c \
	$(SRC_MINIUPNPC)/src/receivedata.c \
	$(SRC_MINIUPNPC)/src/addr_is_reserved.c



LOCAL_SHARED_LIBRARIES := SDL3 SDL3_mixer
LOCAL_STATIC_LIBRARIES := libcurl libpng
LOCAL_LDLIBS := -lGLESv1_CM -lEGL -llog -lz

include $(BUILD_SHARED_LIBRARY)
