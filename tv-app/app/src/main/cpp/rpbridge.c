// SPDX-License-Identifier: AGPL-3.0-only
// Leonida Companion: minimal JNI bridge between Kotlin and libchiaki (chiaki-ng).
// Video only: audio is disabled in the session, the decoded frames go to a Surface owned by Kotlin (ImageReader).
// Original code. The chiaki-ng API (session/regist) is used as a library.

#include <jni.h>
#include <string.h>
#include <stdlib.h>
#include <stdio.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <media/NdkMediaCodec.h>
#include <unistd.h>
#include <media/NdkMediaFormat.h>

#include <chiaki/common.h>
#include <chiaki/log.h>
#include <chiaki/session.h>
#include <chiaki/regist.h>
#include <chiaki/thread.h>

#define TAG "rpbridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static JavaVM *g_vm = NULL;

static void chiaki_log_cb(ChiakiLogLevel level, const char *msg, void *user)
{
	(void)user;
	int prio = (level == CHIAKI_LOG_ERROR || level == CHIAKI_LOG_WARNING) ? ANDROID_LOG_ERROR : ANDROID_LOG_INFO;
	__android_log_write(prio, "chiaki", msg);
}

static JNIEnv *attach(int *attached)
{
	JNIEnv *env = NULL;
	*attached = 0;
	if((*g_vm)->GetEnv(g_vm, (void **)&env, JNI_VERSION_1_6) == JNI_OK)
		return env;
	if((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) != JNI_OK)
		return NULL;
	*attached = 1;
	return env;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved)
{
	(void)reserved;
	g_vm = vm;
	ChiakiErrorCode err = chiaki_lib_init();
	LOGI("chiaki_lib_init: %s", chiaki_error_string(err));
	return JNI_VERSION_1_6;
}

/* ------------------------------------------------------------------ registration */

typedef struct
{
	ChiakiRegist regist;
	ChiakiLog log;
	jobject cb;          // global ref to RegistCallback
	jmethodID on_result; // (ZLjava/lang/String;[B[BLjava/lang/String;)V
	bool started;
} RpRegist;

static void regist_cb(ChiakiRegistEvent *event, void *user)
{
	RpRegist *r = user;
	int attached;
	JNIEnv *env = attach(&attached);
	if(!env)
		return;
	jboolean ok = event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS;
	jstring nick = NULL, msg = NULL;
	jbyteArray key = NULL, morning = NULL;
	if(ok && event->registered_host)
	{
		ChiakiRegisteredHost *h = event->registered_host;
		key = (*env)->NewByteArray(env, sizeof(h->rp_regist_key));
		(*env)->SetByteArrayRegion(env, key, 0, sizeof(h->rp_regist_key), (const jbyte *)h->rp_regist_key);
		morning = (*env)->NewByteArray(env, sizeof(h->rp_key));
		(*env)->SetByteArrayRegion(env, morning, 0, sizeof(h->rp_key), (const jbyte *)h->rp_key);
		char nb[0x21];
		memcpy(nb, h->server_nickname, 0x20);
		nb[0x20] = 0;
		nick = (*env)->NewStringUTF(env, nb);
	}
	else
	{
		msg = (*env)->NewStringUTF(env, event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_CANCELED ? "canceled" : "failed");
	}
	(*env)->CallVoidMethod(env, r->cb, r->on_result, ok, msg, key, morning, nick);
	if((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);
	if(attached)
		(*g_vm)->DetachCurrentThread(g_vm);
}

JNIEXPORT jlong JNICALL Java_app_gtavi_companion_remoteplay_Native_registStart(
	JNIEnv *env, jobject self, jstring host, jboolean ps5, jbyteArray account_id, jint pin, jobject cb)
{
	(void)self;
	if(!account_id || (*env)->GetArrayLength(env, account_id) != CHIAKI_PSN_ACCOUNT_ID_SIZE)
		return 0;
	RpRegist *r = calloc(1, sizeof(RpRegist));
	if(!r)
		return 0;
	chiaki_log_init(&r->log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_DEBUG, chiaki_log_cb, NULL);
	jclass cls = (*env)->GetObjectClass(env, cb);
	r->on_result = (*env)->GetMethodID(env, cls, "onResult", "(ZLjava/lang/String;[B[BLjava/lang/String;)V");
	r->cb = (*env)->NewGlobalRef(env, cb);

	const char *h = (*env)->GetStringUTFChars(env, host, NULL);
	char *host_copy = strdup(h);
	(*env)->ReleaseStringUTFChars(env, host, h);

	ChiakiRegistInfo info;
	memset(&info, 0, sizeof(info));
	info.target = ps5 ? CHIAKI_TARGET_PS5_1 : CHIAKI_TARGET_PS4_10;
	info.host = host_copy;
	info.broadcast = false;
	info.pin = (uint32_t)pin;
	(*env)->GetByteArrayRegion(env, account_id, 0, CHIAKI_PSN_ACCOUNT_ID_SIZE, (jbyte *)info.psn_account_id);

	ChiakiErrorCode err = chiaki_regist_start(&r->regist, &r->log, &info, regist_cb, r);
	free(host_copy); // chiaki_regist_start copies the host string
	if(err != CHIAKI_ERR_SUCCESS)
	{
		LOGE("regist start failed: %s", chiaki_error_string(err));
		(*env)->DeleteGlobalRef(env, r->cb);
		free(r);
		return 0;
	}
	r->started = true;
	return (jlong)(intptr_t)r;
}

JNIEXPORT void JNICALL Java_app_gtavi_companion_remoteplay_Native_registStop(JNIEnv *env, jobject self, jlong ptr)
{
	(void)self;
	RpRegist *r = (RpRegist *)(intptr_t)ptr;
	if(!r)
		return;
	chiaki_regist_stop(&r->regist);
	chiaki_regist_fini(&r->regist);
	(*env)->DeleteGlobalRef(env, r->cb);
	free(r);
}

/* ------------------------------------------------------------------ session */

typedef struct
{
	ChiakiSession session;
	ChiakiLog log;
	jobject cb;           // SessionCallback
	jmethodID on_connected; // ()V
	jmethodID on_quit;      // (ILjava/lang/String;)V
	jmethodID on_stats;     // (JJ)V   frames, bytes

	AMediaCodec *codec;
	ANativeWindow *window;
	ChiakiMutex codec_mutex;
	ChiakiThread out_thread;
	bool out_thread_started;
	bool shutdown;
	int64_t pts;
	int64_t frames;   // video samples received from the PS5
	int64_t bytes;
	int64_t decoded;  // pictures the decoder produced (rendered to the surface)
	int64_t codec_error; // last error the decoder reported while running (0 = none)
	bool session_inited;
} RpSession;

static void *codec_output_thread(void *user)
{
	RpSession *s = user;
	while(1)
	{
		AMediaCodecBufferInfo info;
		ssize_t st = AMediaCodec_dequeueOutputBuffer(s->codec, &info, 20000);
		if(st < 0 && st != AMEDIACODEC_INFO_TRY_AGAIN_LATER && st != AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED
			&& st != AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED)
		{
			// A decoder error returns at once: note it for the TV's self-check and don't spin a core.
			__atomic_store_n(&s->codec_error, (int64_t)st, __ATOMIC_RELAXED);
			usleep(10000);
		}
		if(st >= 0)
		{
			// render=true: push the frame to the Surface (ImageReader). Kotlin side samples it at its own pace.
			AMediaCodec_releaseOutputBuffer(s->codec, (size_t)st, info.size != 0);
			if(info.size != 0)
			{
				__atomic_add_fetch(&s->decoded, 1, __ATOMIC_RELAXED);
				__atomic_store_n(&s->codec_error, 0, __ATOMIC_RELAXED);  // working again: the old error no longer applies
			}
			if(info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM)
				break;
		}
		// Read without the mutex: the sample callback can hold it for a while waiting for an input buffer.
		if(__atomic_load_n(&s->shutdown, __ATOMIC_ACQUIRE))
			break;
	}
	return NULL;
}

static bool video_sample_cb(uint8_t *buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void *user)
{
	(void)frames_lost;
	(void)frame_recovered;
	RpSession *s = user;
	bool ok = true;
	size_t total = buf_size;
	chiaki_mutex_lock(&s->codec_mutex);
	if(!s->codec || s->shutdown)
	{
		chiaki_mutex_unlock(&s->codec_mutex);
		return true;
	}
	while(buf_size > 0)
	{
		// The first samples carry the stream header (SPS/PPS): chiaki does not resend it if it is dropped, and without it
		// the decoder never gives a picture. Wait longer for an input buffer for those.
		ssize_t idx = AMediaCodec_dequeueInputBuffer(s->codec, s->frames < 3 ? 300000 : 10000);
		if(idx < 0)
		{
			ok = false;
			break;
		}
		size_t cap;
		uint8_t *dst = AMediaCodec_getInputBuffer(s->codec, (size_t)idx, &cap);
		size_t n = buf_size < cap ? buf_size : cap;
		memcpy(dst, buf, n);
		// A frame bigger than one input buffer goes in pieces, marked as such, all with the frame's own time.
		uint32_t flags = n < buf_size ? 8u : 0u; // 8 = AMEDIACODEC_BUFFER_FLAG_PARTIAL_FRAME (API 26+)
		AMediaCodec_queueInputBuffer(s->codec, (size_t)idx, 0, n, (uint64_t)s->pts, flags);
		buf += n;
		buf_size -= n;
	}
	s->pts++;
	s->frames++;
	s->bytes += (int64_t)total;
	chiaki_mutex_unlock(&s->codec_mutex);
	return ok;
}

static void event_cb(ChiakiEvent *event, void *user)
{
	RpSession *s = user;
	int attached;
	JNIEnv *env;
	switch(event->type)
	{
		case CHIAKI_EVENT_CONNECTED:
			env = attach(&attached);
			if(!env)
				return;
			(*env)->CallVoidMethod(env, s->cb, s->on_connected);
			if((*env)->ExceptionCheck(env))
				(*env)->ExceptionClear(env);
			if(attached)
				(*g_vm)->DetachCurrentThread(g_vm);
			break;
		case CHIAKI_EVENT_QUIT:
		{
			env = attach(&attached);
			if(!env)
				return;
			jstring str = event->quit.reason_str ? (*env)->NewStringUTF(env, event->quit.reason_str) : NULL;
			(*env)->CallVoidMethod(env, s->cb, s->on_quit, (jint)event->quit.reason, str);
			if((*env)->ExceptionCheck(env))
				(*env)->ExceptionClear(env);
			if(attached)
				(*g_vm)->DetachCurrentThread(g_vm);
			break;
		}
		case CHIAKI_EVENT_LOGIN_PIN_REQUEST:
			// The console asks for a login passcode. Not supported: stop.
			chiaki_session_stop(&s->session);
			break;
		default:
			break;
	}
}

static bool codec_start(RpSession *s, JNIEnv *env, jobject surface, int w, int h, bool h265)
{
	s->window = ANativeWindow_fromSurface(env, surface);
	if(!s->window)
		return false;
	const char *mime = h265 ? "video/hevc" : "video/avc";
	// First with low latency (fewer frames held back) and a big input buffer; a decoder that doesn't support a setting
	// refuses the whole setup (the emulator's refuses low latency), so then without low latency, and last with only
	// type and size. A decoder that refused can't be reused: make a new one each time.
	media_status_t st = AMEDIA_ERROR_UNKNOWN;
	for(int attempt = 0; attempt < 3; attempt++)
	{
		s->codec = AMediaCodec_createDecoderByType(mime);
		if(!s->codec)
			return false;
		AMediaFormat *fmt = AMediaFormat_new();
		AMediaFormat_setString(fmt, AMEDIAFORMAT_KEY_MIME, mime);
		AMediaFormat_setInt32(fmt, AMEDIAFORMAT_KEY_WIDTH, w);
		AMediaFormat_setInt32(fmt, AMEDIAFORMAT_KEY_HEIGHT, h);
		if(attempt < 2)
			AMediaFormat_setInt32(fmt, AMEDIAFORMAT_KEY_MAX_INPUT_SIZE, w * h); // one whole 1080p key frame fits one buffer
		if(attempt == 0)
			AMediaFormat_setInt32(fmt, "low-latency", 1);
		st = AMediaCodec_configure(s->codec, fmt, s->window, NULL, 0);
		AMediaFormat_delete(fmt);
		if(st == AMEDIA_OK)
			break;
		LOGE("codec configure failed %d (attempt %d)", (int)st, attempt);
		AMediaCodec_delete(s->codec);
		s->codec = NULL;
	}
	if(st != AMEDIA_OK)
		return false;
	if(AMediaCodec_start(s->codec) != AMEDIA_OK)
		return false;
	return chiaki_thread_create(&s->out_thread, codec_output_thread, s) == CHIAKI_ERR_SUCCESS && (s->out_thread_started = true);
}

static void codec_stop(RpSession *s)
{
	chiaki_mutex_lock(&s->codec_mutex);
	__atomic_store_n(&s->shutdown, true, __ATOMIC_RELEASE);
	chiaki_mutex_unlock(&s->codec_mutex);
	if(s->out_thread_started)
	{
		chiaki_thread_join(&s->out_thread, NULL);
		s->out_thread_started = false;
	}
	if(s->codec)
	{
		AMediaCodec_stop(s->codec);
		AMediaCodec_delete(s->codec);
		s->codec = NULL;
	}
	if(s->window)
	{
		ANativeWindow_release(s->window);
		s->window = NULL;
	}
}

JNIEXPORT jlong JNICALL Java_app_gtavi_companion_remoteplay_Native_sessionStart(
	JNIEnv *env, jobject self, jstring host, jboolean ps5, jbyteArray regist_key, jbyteArray morning, jbyteArray account_id,
	jint width, jint height, jint fps, jint bitrate, jboolean h265, jobject surface, jobject cb)
{
	(void)self;
	if(!regist_key || (*env)->GetArrayLength(env, regist_key) != CHIAKI_SESSION_AUTH_SIZE)
		return 0;
	if(!morning || (*env)->GetArrayLength(env, morning) != 0x10)
		return 0;
	if(!account_id || (*env)->GetArrayLength(env, account_id) != CHIAKI_PSN_ACCOUNT_ID_SIZE)
		return 0;

	RpSession *s = calloc(1, sizeof(RpSession));
	if(!s)
		return 0;
	chiaki_log_init(&s->log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_DEBUG, chiaki_log_cb, NULL);
	chiaki_mutex_init(&s->codec_mutex, false);

	jclass cls = (*env)->GetObjectClass(env, cb);
	s->on_connected = (*env)->GetMethodID(env, cls, "onConnected", "()V");
	s->on_quit = (*env)->GetMethodID(env, cls, "onQuit", "(ILjava/lang/String;)V");
	s->cb = (*env)->NewGlobalRef(env, cb);

	if(!codec_start(s, env, surface, width, height, h265 && ps5))
	{
		LOGE("decoder start failed");
		codec_stop(s);
		goto fail;
	}

	ChiakiConnectInfo ci;
	memset(&ci, 0, sizeof(ci));
	ci.ps5 = ps5;
	const char *h = (*env)->GetStringUTFChars(env, host, NULL);
	ci.host = strdup(h);
	(*env)->ReleaseStringUTFChars(env, host, h);
	(*env)->GetByteArrayRegion(env, regist_key, 0, CHIAKI_SESSION_AUTH_SIZE, (jbyte *)ci.regist_key);
	(*env)->GetByteArrayRegion(env, morning, 0, 0x10, (jbyte *)ci.morning);
	(*env)->GetByteArrayRegion(env, account_id, 0, CHIAKI_PSN_ACCOUNT_ID_SIZE, (jbyte *)ci.psn_account_id);
	ci.video_profile.width = (unsigned)width;
	ci.video_profile.height = (unsigned)height;
	ci.video_profile.max_fps = (unsigned)fps;
	ci.video_profile.bitrate = (unsigned)bitrate;
	ci.video_profile.codec = (h265 && ps5) ? CHIAKI_CODEC_H265 : CHIAKI_CODEC_H264;
	ci.video_profile_auto_downgrade = true;
	ci.audio_video_disabled = CHIAKI_AUDIO_DISABLED;
	ci.enable_dualsense = false;
	ci.packet_loss_max = 0.05;
	ci.enable_idr_on_fec_failure = true;

	ChiakiErrorCode err = chiaki_session_init(&s->session, &ci, &s->log);
	free((void *)ci.host);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		LOGE("session init failed: %s", chiaki_error_string(err));
		codec_stop(s);
		goto fail;
	}
	s->session_inited = true;
	chiaki_session_set_event_cb(&s->session, event_cb, s);
	chiaki_session_set_video_sample_cb(&s->session, video_sample_cb, s);
	err = chiaki_session_start(&s->session);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		LOGE("session start failed: %s", chiaki_error_string(err));
		chiaki_session_fini(&s->session);
		s->session_inited = false;
		codec_stop(s);
		goto fail;
	}
	return (jlong)(intptr_t)s;

fail:
	(*env)->DeleteGlobalRef(env, s->cb);
	chiaki_mutex_fini(&s->codec_mutex);
	free(s);
	return 0;
}

JNIEXPORT jlongArray JNICALL Java_app_gtavi_companion_remoteplay_Native_sessionStats(JNIEnv *env, jobject self, jlong ptr)
{
	(void)self;
	RpSession *s = (RpSession *)(intptr_t)ptr;
	jlongArray arr = (*env)->NewLongArray(env, 4);
	jlong v[4] = {0, 0, 0, 0};
	if(s)
	{
		chiaki_mutex_lock(&s->codec_mutex);
		v[0] = s->frames;
		v[1] = s->bytes;
		chiaki_mutex_unlock(&s->codec_mutex);
		v[2] = __atomic_load_n(&s->decoded, __ATOMIC_RELAXED);
		v[3] = __atomic_load_n(&s->codec_error, __ATOMIC_RELAXED);
	}
	(*env)->SetLongArrayRegion(env, arr, 0, 4, v);
	return arr;
}

JNIEXPORT void JNICALL Java_app_gtavi_companion_remoteplay_Native_sessionStop(JNIEnv *env, jobject self, jlong ptr)
{
	(void)self;
	RpSession *s = (RpSession *)(intptr_t)ptr;
	if(!s)
		return;
	if(s->session_inited)
	{
		chiaki_session_stop(&s->session);
		chiaki_session_join(&s->session);
		chiaki_session_fini(&s->session);
		s->session_inited = false;
	}
	codec_stop(s);
	chiaki_mutex_fini(&s->codec_mutex);
	(*env)->DeleteGlobalRef(env, s->cb);
	free(s);
}
