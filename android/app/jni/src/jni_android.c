
//-----------------------------------------------------------------------------
// Copyright (C) 2020-2022 by Jaime Ita Passos.
// Copyright (C) 1997-2022 by Sam "Slouken" Lantinga.
//

// terms of the GNU General Public License, version 2.

//-----------------------------------------------------------------------------



#include "jni_android.h"
#include <SDL3/SDL.h>
#include <SDL3/SDL_system.h>
#include "../../../../src/screen.h"
#include "../../../../src/g_input.h"
#include "../../../../src/w_wad.h"
#include "../../../../src/z_zone.h"
#include "../../../../src/lua_script.h"
#include "../../../../src/netcode/d_clisrv.h"
#include "../../../../src/lua_hook.h"
#include "../../../../src/lua_libs.h"

static JavaVM *jvm = NULL;
static JNIEnv *jniEnv = NULL;

static jclass activityClass;
static SDL_AtomicInt displayRefreshRate;
static SDL_AtomicInt frameRateLimit;

char *JNI_DeviceInfo[JNIDeviceInfo_Size];

JNI_DeviceInfoReference_t JNI_DeviceInfoReference[JNIDeviceInfo_Size + 1] =
{
	{"BRAND", "Brand", JNIDeviceInfo_Brand},
	{"DEVICE", "Device", JNIDeviceInfo_Device},
	{"MANUFACTURER", "Manufacturer", JNIDeviceInfo_Manufacturer},
	{"MODEL", "Model", JNIDeviceInfo_Model},
	{NULL, NULL, 0},
};

char **JNI_ABIList = NULL;
int JNI_ABICount = 0;

void JNI_Startup(void)
{
	CONS_Printf("%s()...\n", __FUNCTION__);
	JNI_SetupActivity();
	JNI_SetupDeviceInfo();
}

void JNI_SetupActivity(void)
{
	jobject activityObject;
	jclass localClass;

	jniEnv = (JNIEnv *)SDL_GetAndroidJNIEnv();
	(*jniEnv)->GetJavaVM(jniEnv, &jvm);

	activityObject = (jobject)SDL_GetAndroidActivity();
	localClass = (*jniEnv)->GetObjectClass(jniEnv, activityObject);
	activityClass = (*jniEnv)->NewGlobalRef(jniEnv, localClass);
	(*jniEnv)->DeleteLocalRef(jniEnv, localClass);
}

void JNI_SetupDeviceInfo(void)
{
	INT32 i;

	CONS_Printf("Device info:\n");

	for (i = 0; JNI_DeviceInfoReference[i].info; i++)
	{
		JNI_DeviceInfoReference_t *ref = &JNI_DeviceInfoReference[i];
		JNI_DeviceInfo_t info_e = ref->info_enum;
		JNI_DeviceInfo[info_e] = JNI_GetDeviceInfo(ref->info);
		CONS_Printf("%s: %s\n", ref->display_info, JNI_DeviceInfo[info_e]);
	}

	JNI_SetupABIList();

	if (JNI_ABICount)
	{
		CONS_Printf("Supported ABIs: ");
		for (i = 0; i < JNI_ABICount; i++)
		{
			CONS_Printf("%s", JNI_ABIList[i]);
			if (i == JNI_ABICount-1)
				CONS_Printf("\n");
			else
				CONS_Printf(", ");
		}
	}
}

static JNIEnv *JNI_GetEnv(void)
{
	JNIEnv *env;
	int status = (*jvm)->AttachCurrentThread(jvm, &env, NULL);
	if (status < 0)
		return jniEnv;
	return env;
}

#define JNI_ENV(returnarg) \
{ \
	env = JNI_GetEnv(); \
	if (!LocalReferenceHolder_Init(&refs, env)) \
	{ \
		LocalReferenceHolder_Cleanup(&refs); \
		return returnarg; \
	} \
}

#define JNI_CONTEXT context = (jobject)SDL_GetAndroidActivity();




static int s_active = 0;
struct LocalReferenceHolder
{
	JNIEnv *m_env;
	const char *m_func;
};

static struct LocalReferenceHolder LocalReferenceHolder_Setup(const char *func)
{
	struct LocalReferenceHolder refholder;
	refholder.m_env = NULL;
	refholder.m_func = func;
	return refholder;
}

static int LocalReferenceHolder_Init(struct LocalReferenceHolder *refholder, JNIEnv *env)
{
	const int capacity = 16;
	if ((*env)->PushLocalFrame(env, capacity) < 0) {
		I_Error("%s: Failed to allocate enough JVM local references", __FUNCTION__);
		return 0;
	}
	++s_active;
	refholder->m_env = env;
	return 1;
}

static void LocalReferenceHolder_Cleanup(struct LocalReferenceHolder *refholder)
{
	if (refholder->m_env) {
		JNIEnv* env = refholder->m_env;
		(*env)->PopLocalFrame(env, NULL);
		--s_active;
	}
}

static int LocalReferenceHolder_IsActive(void)
{
	return (s_active > 0);
}

#define LOCALREF struct LocalReferenceHolder refs = LocalReferenceHolder_Setup(__FUNCTION__);
#define CLEANREF LocalReferenceHolder_Cleanup(&refs);

const char *JNI_SharedStorage = NULL;
boolean JNI_StoragePermission = false;


char *JNI_GetStorageDirectory(void)
{
	static char *storageDir = NULL;

	if (!storageDir)
	{
		LOCALREF
		JNIEnv *env;
		jmethodID method;
		jclass envClass;
		jobject fileObject;
		jstring pathString;
		const char *path;

		JNI_ENV(NULL);

		envClass = (*env)->FindClass(env, "android/os/Environment");
		if (!envClass)
		{
			CLEANREF
			return NULL;
		}

		method = (*env)->GetStaticMethodID(env, envClass, "getExternalStorageDirectory", "()Ljava/io/File;");
		if (!method)
		{
			CLEANREF
			return NULL;
		}


		fileObject = (*env)->CallStaticObjectMethod(env, envClass, method);
		if (!fileObject)
		{
			CLEANREF
			return NULL;
		}


		method = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, fileObject), "getAbsolutePath", "()Ljava/lang/String;");
		pathString = (jstring)(*env)->CallObjectMethod(env, fileObject, method);

		path = (*env)->GetStringUTFChars(env, pathString, NULL);
		storageDir = malloc(strlen(path) + 1);
		strcpy(storageDir, path);
		(*env)->ReleaseStringUTFChars(env, pathString, path);

		CLEANREF
	}

	return storageDir;
}


static char *JNI_RemovableStorage = NULL;
char *JNI_RemovableStoragePath(void)
{
	LOCALREF
	JNIEnv *env;
	jmethodID method;
	jobject context;
	jobject fileObject;
	jobjectArray pathArray;
	jsize arraySize;
	jstring pathString;
	const char *path;

	JNI_ENV(NULL);
	JNI_CONTEXT;

#define NULLREMSTORAGE \
	if (JNI_RemovableStorage) \
	{ \
		free(JNI_RemovableStorage); \
		JNI_RemovableStorage = NULL; \
	}

	method = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, context), "getExternalFilesDirs", "(Ljava/lang/String;)[Ljava/io/File;");
	if (!method)
	{
		CLEANREF
		NULLREMSTORAGE
		return NULL;
	}


	fileObject = (*env)->CallObjectMethod(env, context, method, NULL);
	if (!fileObject)
	{
		CLEANREF
		NULLREMSTORAGE
		return NULL;
	}

	pathArray = (jobjectArray)fileObject;
	arraySize = (jsize)(*env)->GetArrayLength(env, pathArray);
	if (arraySize < 2)
	{
		CLEANREF
		NULLREMSTORAGE
		return NULL;
	}


	fileObject = (jobject)(*env)->GetObjectArrayElement(env, pathArray, 1);
	if (fileObject == NULL)
	{
		CLEANREF
		NULLREMSTORAGE
		return NULL;
	}


	method = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, fileObject), "getAbsolutePath", "()Ljava/lang/String;");
	if (!method)
	{
		CLEANREF
		NULLREMSTORAGE
		return NULL;
	}

	pathString = (jstring)(*env)->CallObjectMethod(env, fileObject, method);
	path = (*env)->GetStringUTFChars(env, pathString, NULL);

	JNI_RemovableStorage = realloc(JNI_RemovableStorage, strlen(path) + 1);
	strcpy(JNI_RemovableStorage, path);

	(*env)->ReleaseStringUTFChars(env, pathString, path);

	CLEANREF

#undef NULLREMSTORAGE

	return JNI_RemovableStorage;
}



char *JNI_GetDeviceInfo(const char *info)
{
	LOCALREF
	JNIEnv *env;

	jclass build;
	jfieldID id;
	jstring str;
	const char *deviceInfo_ref = NULL;
	char *deviceInfo = NULL;

	JNI_ENV(NULL);

	build = (*env)->FindClass(env, "android/os/Build");
	id = (*env)->GetStaticFieldID(env, build, info, "Ljava/lang/String;");
	str = (jstring)(*env)->GetStaticObjectField(env, build, id);
	deviceInfo_ref = (*env)->GetStringUTFChars(env, str, NULL);

	deviceInfo = malloc(strlen(deviceInfo_ref) + 1);
	strcpy(deviceInfo, deviceInfo_ref);
	(*env)->ReleaseStringUTFChars(env, str, deviceInfo_ref);

	CLEANREF

	return deviceInfo;
}


void JNI_SetupABIList(void)
{
	LOCALREF
	JNIEnv *env;
	jmethodID method;
	jobject context;

	jclass build;
	jfieldID id;
	jobjectArray array;
	jstring str;
	const char *ABI;
	int i;

	JNI_ENV();
	JNI_CONTEXT;

	build = (*env)->FindClass(env, "android/os/Build");
	id = (*env)->GetStaticFieldID(env, build, "SUPPORTED_ABIS", "[Ljava/lang/String;");
	array = (jobjectArray)(*env)->GetStaticObjectField(env, build, id);

	JNI_ABICount = (*env)->GetArrayLength(env, array);
	if (JNI_ABICount < 1)
		return;

	JNI_ABIList = malloc(sizeof(char **) * JNI_ABICount);
	if (!JNI_ABIList)
		return;

	for (i = 0; i < JNI_ABICount; i++)
	{
		str = (jstring)((*env)->GetObjectArrayElement(env, array, i));
		ABI = (*env)->GetStringUTFChars(env, str, NULL);
		JNI_ABIList[i] = malloc(strlen(ABI) + 1);
		strcpy(JNI_ABIList[i], ABI);
		(*env)->ReleaseStringUTFChars(env, str, ABI);
	}

	CLEANREF
}

boolean JNI_CheckPermission(const char *permission)
{
	JNIEnv *env = JNI_GetEnv();
	jstring permissionString = (*env)->NewStringUTF(env, permission);
	jmethodID method = (*env)->GetStaticMethodID(env, activityClass, "checkPermission", "(Ljava/lang/String;)Z");
	jboolean granted = (*env)->CallStaticBooleanMethod(env, activityClass, method, permissionString);
	return (granted == JNI_TRUE);
}

boolean JNI_CheckStoragePermission(void)
{
	return JNI_CheckPermission(JNI_GetWriteExternalStoragePermission());
}

boolean JNI_StoragePermissionGranted(void)
{
	return JNI_StoragePermission;
}

const char *JNI_GetWriteExternalStoragePermission(void)
{
	return "android.permission.WRITE_EXTERNAL_STORAGE";
}

void JNI_DisplayToast(const char *text)
{
	SDL_ShowAndroidToast(text, 1, -1, 0, 0);
}

int JNI_GetGameWidth(void)
{
	return vid.width;
}

int JNI_GetGameHeight(void)
{
	return vid.height;
}

int JNI_GetGameDup(void)
{
	return vid.dup;
}

JNIEXPORT jint JNICALL Java_org_stjr_srb2_SRB2Game_nativeGetGameWidth(JNIEnv* env, jclass cls)
{
	return vid.width;
}

JNIEXPORT jint JNICALL Java_org_stjr_srb2_SRB2Game_nativeGetGameHeight(JNIEnv* env, jclass cls)
{
	return vid.height;
}

JNIEXPORT jint JNICALL Java_org_stjr_srb2_SRB2Game_nativeGetGameDup(JNIEnv* env, jclass cls)
{
	return vid.dup;
}

int JNI_GetDisplayRefreshRate(void)
{
	return SDL_GetAtomicInt(&displayRefreshRate);
}

JNIEXPORT void JNICALL Java_org_stjr_srb2_SRB2Game_nativeSetDisplayRefreshRate(
	JNIEnv *env, jclass cls, jint refreshRate)
{
	(void)env;
	(void)cls;
	SDL_SetAtomicInt(&displayRefreshRate, refreshRate);
}

void JNI_SetFrameRateLimit(int limit)
{
	SDL_SetAtomicInt(&frameRateLimit, limit);
}

JNIEXPORT jint JNICALL Java_org_stjr_srb2_SRB2Game_nativeGetFrameRateLimit(JNIEnv *env, jclass cls)
{
	(void)env;
	(void)cls;
	return SDL_GetAtomicInt(&frameRateLimit);
}

JNIEXPORT void JNICALL Java_org_stjr_srb2_SRB2Game_nativeTouchAction(
	JNIEnv *env, jclass cls, jstring name, jboolean down)
{
	(void)cls;
	if (name)
	{
		const char *utf = (*env)->GetStringUTFChars(env, name, NULL);
		if (utf)
		{
			const INT32 action = G_TouchActionForName(utf);
			(*env)->ReleaseStringUTFChars(env, name, utf);
			if (action != GC_NULL)
			{
				SDL_Event event = {0};
				event.type = SDL_EVENT_USER;
				event.user.code = down ? action : -action;
				SDL_PushEvent(&event);
			}
		}
	}
}

JNIEXPORT jboolean JNICALL Java_org_stjr_srb2_SRB2Game_nativeOnTouchDown(JNIEnv *env, jclass cls, jint id, jfloat x, jfloat y)
{
	return JNI_OnTouchDown(id, x, y) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_org_stjr_srb2_SRB2Game_nativeOnTouchUp(JNIEnv *env, jclass cls, jint id, jfloat x, jfloat y)
{
	return JNI_OnTouchUp(id, x, y) ? JNI_TRUE : JNI_FALSE;
}

void JNI_ResetBorder(void *data, size_t size)
{
	JNIEnv *env = JNI_GetEnv();
	jclass srb2GameClass = (*env)->FindClass(env, "org/stjr/srb2/SRB2Game");
	if (srb2GameClass)
	{
		jmethodID mid = (*env)->GetStaticMethodID(env, srb2GameClass, "resetBorder", "()V");
		if (mid)
		{
			(*env)->CallStaticVoidMethod(env, srb2GameClass, mid);
		}
		(*env)->DeleteLocalRef(env, srb2GameClass);
	}
}

boolean JNI_IsInMultiWindowMode(void)
{
	JNIEnv *env = JNI_GetEnv();
	jmethodID method = (*env)->GetStaticMethodID(env, activityClass, "inMultiWindowMode", "()Z");
	jboolean multiwindow = (*env)->CallStaticBooleanMethod(env, activityClass, method);
	return (multiwindow == JNI_TRUE);
}

static jobject JNI_GetMasterControls(JNIEnv *env, jclass *controlsClass)
{
	jfieldID field = (*env)->GetStaticFieldID(env, activityClass,
											  "masterTouchClass", "Lorg/stjr/srb2/touch/MasterControls;");
	if (field)
	{
		jobject obj = (*env)->GetStaticObjectField(env, activityClass, field);
		if (obj)
		{
			*controlsClass = (*env)->GetObjectClass(env, obj);
			return obj;
		}
	}
	return NULL;
}

const char *JNI_GetGameDirectory(void)
{
	LOCALREF
	JNIEnv *env;
	jmethodID method;
	jobject context;
	jstring directory;
	static char *path;

	if (path)
		return path;
	JNI_ENV(NULL);
	JNI_CONTEXT;
	method = (*env)->GetMethodID(env, activityClass, "getGameDirectory", "()Ljava/lang/String;");
	directory = (*env)->CallObjectMethod(env, context, method);
	if (directory)
	{
		const char *utf = (*env)->GetStringUTFChars(env, directory, NULL);
		if (utf)
		{
			path = SDL_strdup(utf);
			(*env)->ReleaseStringUTFChars(env, directory, utf);
		}
	}
	CLEANREF
	return path;
}

void JNI_EditTouchLayout(void)
{
	LOCALREF
	JNIEnv *env;
	jmethodID method;
	jobject context;

	JNI_ENV();
	JNI_CONTEXT;
	method = (*env)->GetMethodID(env, activityClass, "editTouchLayout", "()V");
	if (method)
		(*env)->CallVoidMethod(env, context, method);
	CLEANREF
}

void JNI_SetTouchLayout(const char *layoutName)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "setLayoutByName", "(Ljava/lang/String;)V");
		if (mid)
		{
			jstring jstr = (*env)->NewStringUTF(env, layoutName);
			(*env)->CallVoidMethod(env, controlsObj, mid, jstr);
			(*env)->DeleteLocalRef(env, jstr);
		}
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
}

void JNI_SetTouchVisible(boolean visible)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "setControlsVisible", "(Z)V");
		if (mid)
		{
			(*env)->CallVoidMethod(env, controlsObj, mid, (jboolean)visible);
		}
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
}

void JNI_SetTouchButtonLook(boolean newLook)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "setButtonLook", "(Z)V");
		if (mid)
			(*env)->CallVoidMethod(env, controlsObj, mid, (jboolean)newLook);
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
}

void JNI_SetTouchButtonSize(INT32 percent)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "setButtonSize", "(I)V");
		if (mid)
			(*env)->CallVoidMethod(env, controlsObj, mid, (jint)percent);
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
}

boolean JNI_GetTouchVisible(void)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);
	jboolean visible = JNI_FALSE;

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "getControlsVisible", "()Z");
		if (mid)
		{
			visible = (*env)->CallBooleanMethod(env, controlsObj, mid);
		}
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
	return (visible == JNI_TRUE);
}

const char *JNI_GetTouchLayout(void)
{
	JNIEnv *env = JNI_GetEnv();
	jclass controlsClass;
	jobject controlsObj = JNI_GetMasterControls(env, &controlsClass);
	static char layoutName[64];

	layoutName[0] = '\0';

	if (controlsObj)
	{
		jmethodID mid = (*env)->GetMethodID(env, controlsClass, "getLayoutName", "()Ljava/lang/String;");
		if (mid)
		{
			jstring jstr = (*env)->CallObjectMethod(env, controlsObj, mid);
			if (jstr)
			{
				const char *str = (*env)->GetStringUTFChars(env, jstr, NULL);
				strncpy(layoutName, str, sizeof(layoutName) - 1);
				layoutName[sizeof(layoutName) - 1] = '\0';
				(*env)->ReleaseStringUTFChars(env, jstr, str);
				(*env)->DeleteLocalRef(env, jstr);
			}
		}
		(*env)->DeleteLocalRef(env, controlsClass);
		(*env)->DeleteLocalRef(env, controlsObj);
	}
	return layoutName;
}

static char currentBorder[64] = "";

int JNI_SetLetterboxBorder(const char *name)
{
	INT32 i;
	size_t size = 0;
	void *data;
	boolean borderGraphic = false;

	for (i = numwadfiles - 1; i >= 0; i--)
	{
		UINT16 lump = W_CheckNumForFullNamePK3(name, (UINT16)i, 0);
		if (lump != INT16_MAX)
		{
			data = (void *) W_CacheLumpNumPwad((UINT16)i, lump, PU_CACHE);
			size = W_LumpLengthPwad((UINT16) i, lump);
			borderGraphic = true;
			break;
		}
	}
	if (!borderGraphic)
		return false;

	JNIEnv *env = JNI_GetEnv();
	if (env)
	{
		jclass srb2GameClass = (*env)->FindClass(env, "org/stjr/srb2/SRB2Game");

		jmethodID mid = (*env)->GetStaticMethodID(env, srb2GameClass, "updateBorderImage", "(Ljava/lang/String;[B)V");
		if (mid)
		{
			jstring jname = (*env)->NewStringUTF(env, name);
			jbyteArray jdata = (*env)->NewByteArray(env, size);
			(*env)->SetByteArrayRegion(env, jdata, 0, size, (jbyte *)data);

			(*env)->CallStaticVoidMethod(env, srb2GameClass, mid, jname, jdata);

			(*env)->DeleteLocalRef(env, jname);
			(*env)->DeleteLocalRef(env, jdata);

			strncpy(currentBorder, name, sizeof(currentBorder) - 1);
			currentBorder[sizeof(currentBorder) - 1] = '\0';
		}
		(*env)->DeleteLocalRef(env, srb2GameClass);
	}
	return true;
}

const char *JNI_GetLetterboxBorder(void)
{
	return currentBorder;
}

void JNI_ResetLetterboxBorder(void)
{
	JNIEnv *env = JNI_GetEnv();
	jclass srb2GameClass = (*env)->FindClass(env, "org/stjr/srb2/SRB2Game");
	if (srb2GameClass)
	{
		jmethodID mid = (*env)->GetStaticMethodID(env, srb2GameClass, "resetBorder", "()V");
		if (mid)
		{
			(*env)->CallStaticVoidMethod(env, srb2GameClass, mid);
			currentBorder[0] = '\0';
		}
		(*env)->DeleteLocalRef(env, srb2GameClass);
	}
}

int JNI_OnTouchDown(int id, float x, float y)
{
	return LUA_HookTouchDown(id, x, y);
}

int JNI_OnTouchUp(int id, float x, float y)
{
	return LUA_HookTouchUp(id, x, y);
}
