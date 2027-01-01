#!/usr/bin/env python3
"""Applies Lektornia's changes to a chiaki-ng 1.10.1 source tree. Usage: patch.py <tree>

Every replacement must match exactly once, so a different chiaki-ng version fails loudly.
"""
import pathlib, sys

root = pathlib.Path(sys.argv[1])

def edit(path, *pairs):
    f = root / path
    s = f.read_text(encoding="utf-8")
    for old, new in pairs:
        n = s.count(old)
        if n != 1:
            sys.exit(f"{path}: expected one match, found {n}:\n{old}")
        s = s.replace(old, new)
    f.write_text(s, encoding="utf-8", newline="\n")
    print("patched", path)

CPP = "android/app/src/main/cpp/"

# 1. TLS roots: Android has no CA bundle that the bundled curl/OpenSSL can find by itself.
edit("lib/src/remote/holepunch.c", (
'static ChiakiErrorCode make_oauth2_header(char** out, const char* token);\n',
'''static char ca_file_path[512];

CHIAKI_EXPORT void chiaki_holepunch_set_ca_file(const char *path)
{
    snprintf(ca_file_path, sizeof(ca_file_path), "%s", path ? path : "");
}

CHIAKI_EXPORT const char *chiaki_holepunch_get_ca_file(void)
{
    return ca_file_path[0] ? ca_file_path : NULL;
}

static CURL *curl_easy_init_with_ca(void)
{
    CURL *curl = (curl_easy_init)();
    if(curl && ca_file_path[0])
        curl_easy_setopt(curl, CURLOPT_CAINFO, ca_file_path);
    return curl;
}
#define curl_easy_init() curl_easy_init_with_ca()

static ChiakiErrorCode make_oauth2_header(char** out, const char* token);
'''), (
# curl reports its built-in default here, never the file set with CURLOPT_CAINFO.
'''                CURLcode ca_info_res = curl_easy_getinfo(curl, CURLINFO_CAINFO, &ca_path);
''',
'''                CURLcode ca_info_res = curl_easy_getinfo(curl, CURLINFO_CAINFO, &ca_path);
                if(chiaki_holepunch_get_ca_file())
                    ca_path = chiaki_holepunch_get_ca_file();
'''))
# Sony's push servers leave out their intermediate certificate. chiaki fetches it, but needs the same roots to check it.
edit("lib/src/aia_openssl.c", (
'#include "aia.h"\n', '#include "aia.h"\n\nconst char *chiaki_holepunch_get_ca_file(void); // chiaki/remote/holepunch.h\n'), (
'''	if((!file && !path) || X509_STORE_load_locations(store, file, path) != 1)
''',
'''	if(chiaki_holepunch_get_ca_file())
		file = chiaki_holepunch_get_ca_file();
	if((!file && !path) || X509_STORE_load_locations(store, file, path) != 1)
'''))
edit("lib/include/chiaki/remote/holepunch.h", (
'#define CHIAKI_DUID_STR_SIZE 49\n',
'''#define CHIAKI_DUID_STR_SIZE 49

/** PEM file with trusted root certificates for all PSN requests. Call before any other function. */
CHIAKI_EXPORT void chiaki_holepunch_set_ca_file(const char *path);
/** The file set above, or NULL. */
CHIAKI_EXPORT const char *chiaki_holepunch_get_ca_file(void);
'''))

# 2. Video decoder: removing the surface locked the same mutex twice and never returned.
edit(CPP + "video-decoder.c", (
'''	if(!surface)
	{
		if(decoder->codec)
		{
			kill_decoder(decoder);
''',
'''	if(!surface)
	{
		bool running = decoder->codec != NULL;
		chiaki_mutex_unlock(&decoder->codec_mutex); // kill_decoder() takes it itself
		if(running)
		{
			kill_decoder(decoder);
'''), (
'''	if(!decoder->codec)
	{
		CHIAKI_LOGE(decoder->log, "Received video data''',
'''	if(!decoder->codec || decoder->shutdown_output)
	{
		CHIAKI_LOGV(decoder->log, "Received video data'''))

# A PSN session never resolves a host name, and freeing NULL is not safe everywhere.
edit("lib/src/session.c", (
"	freeaddrinfo(session->connect_info.host_addrinfos);\n",
"	if(session->connect_info.host_addrinfos)\n		freeaddrinfo(session->connect_info.host_addrinfos);\n"))

# 3. Game volume, so the game can step back while the narrator speaks.
edit(CPP + "audio-output.h", (
'void android_chiaki_audio_output_free(void *audio_output);\n',
'''void android_chiaki_audio_output_free(void *audio_output);
/** 0..1, reached smoothly. Safe to call from any thread. */
void android_chiaki_audio_output_set_gain(void *audio_output, float gain);
'''))
edit(CPP + "audio-output.cpp", (
'#include <oboe/Oboe.h>\n', '#include <oboe/Oboe.h>\n\n#include <atomic>\n'), (
'''	AudioBuffer buf;

	AudioOutput()''',
'''	AudioBuffer buf;
	std::atomic<float> gain_target { 1.0f };
	float gain = 1.0f; // audio thread only

	AudioOutput()'''), (
'extern "C" void android_chiaki_audio_output_settings(',
'''extern "C" void android_chiaki_audio_output_set_gain(void *audio_output, float gain)
{
	if(audio_output)
		reinterpret_cast<AudioOutput *>(audio_output)->gain_target.store(gain, std::memory_order_relaxed);
}

extern "C" void android_chiaki_audio_output_settings('''), (
'''		memset(buf + buf_size_delivered, 0, buf_size_requested - buf_size_delivered);
	}
''',
'''		memset(buf + buf_size_delivered, 0, buf_size_requested - buf_size_delivered);
	}

	float target = audio_output->gain_target.load(std::memory_order_relaxed);
	if(target != 1.0f || audio_output->gain != 1.0f)
	{
		// A full swing takes about 120 ms, which is quick but does not click.
		float step = 1.0f / (0.12f * static_cast<float>(stream->getSampleRate()));
		int32_t channels = stream->getChannelCount();
		auto samples = reinterpret_cast<int16_t *>(audio_data);
		float gain = audio_output->gain;
		for(int32_t i = 0; i < num_frames; i++)
		{
			if(gain < target)
				gain = gain + step < target ? gain + step : target;
			else if(gain > target)
				gain = gain - step > target ? gain - step : target;
			for(int32_t c = 0; c < channels; c++)
				samples[i * channels + c] = static_cast<int16_t>(samples[i * channels + c] * gain);
		}
		audio_output->gain = gain;
	}
'''), (
# A failed open left a null stream that was started anyway.
'''		CHIAKI_LOGE(ao->log, "Audio Output failed to open Oboe stream: %s", oboe::convertToText(result));
''',
'''	{
		CHIAKI_LOGE(ao->log, "Audio Output failed to open Oboe stream: %s", oboe::convertToText(result));
		return;
	}
'''))

# 4. JNI: PSN connection over the internet, pairing without a PIN, game volume.
edit(CPP + "chiaki-jni.c", (
'''	jmethodID java_session_event_rumble_meth;
	jfieldID''',
'''	jmethodID java_session_event_rumble_meth;
	jmethodID java_session_event_regist_meth;
	jclass java_target_class;
	jclass java_regist_host_class;
	jmethodID java_regist_host_ctor;
	jfieldID'''), (
'''	void *audio_output;
} AndroidChiakiSession;
''',
'''	void *audio_output;
} AndroidChiakiSession;

#define REGIST_HOST_CTOR_SIG "(" \\
	"L"BASE_PACKAGE"/Target;" \\
	"Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;" \\
	"[BLjava/lang/String;[BI[B)V"

static jobject regist_host_to_java(JNIEnv *env, jclass host_class, jmethodID ctor, jclass target_class, const ChiakiRegisteredHost *host)
{
	jmethodID target_meth = E->GetStaticMethodID(env, target_class, "fromValue", "(I)L"BASE_PACKAGE"/Target;");
	return E->NewObject(env, host_class, ctor,
			E->CallStaticObjectMethod(env, target_class, target_meth, (jint)host->target),
			jnistr_from_ascii(env, host->ap_ssid),
			jnistr_from_ascii(env, host->ap_bssid),
			jnistr_from_ascii(env, host->ap_key),
			jnistr_from_ascii(env, host->ap_name),
			jnibytearray_create(env, host->server_mac, sizeof(host->server_mac)),
			jnistr_from_ascii(env, host->server_nickname),
			jnibytearray_create(env, (const uint8_t *)host->rp_regist_key, sizeof(host->rp_regist_key)),
			(jint)host->rp_key_type,
			jnibytearray_create(env, host->rp_key, sizeof(host->rp_key)));
}
'''), (
'''							  (jint)event->rumble.right);
			break;
		default:''',
'''							  (jint)event->rumble.right);
			break;
		case CHIAKI_EVENT_REGIST:
			E->CallVoidMethod(env, session->java_session,
							  session->java_session_event_regist_meth,
							  regist_host_to_java(env, session->java_regist_host_class, session->java_regist_host_ctor,
									  session->java_target_class, &event->host));
			break;
		default:'''), (
'''	ChiakiConnectInfo connect_info = { 0 };
	connect_info.ps5 = ps5;
''',
'''	ChiakiConnectInfo connect_info = { 0 };
	connect_info.ps5 = ps5;
	connect_info.auto_regist = E->GetBooleanField(env, connect_info_obj, E->GetFieldID(env, connect_info_class, "registOnly", "Z"));
	jstring psn_token_string = E->GetObjectField(env, connect_info_obj, E->GetFieldID(env, connect_info_class, "psnToken", "Ljava/lang/String;"));
	jbyteArray psn_account_id_array = E->GetObjectField(env, connect_info_obj, E->GetFieldID(env, connect_info_class, "psnAccountId", "[B"));
'''), (
'''	err = chiaki_session_init(&session->session, &connect_info, log);
''',
'''	if(psn_token_string)
	{
		if(!psn_account_id_array || E->GetArrayLength(env, psn_account_id_array) != sizeof(connect_info.psn_account_id))
			err = CHIAKI_ERR_INVALID_DATA;
		else
		{
			E->GetByteArrayRegion(env, psn_account_id_array, 0, sizeof(connect_info.psn_account_id), (jbyte *)connect_info.psn_account_id);
			const char *psn_token = E->GetStringUTFChars(env, psn_token_string, NULL);
			connect_info.holepunch_session = chiaki_holepunch_session_init(psn_token, log);
			E->ReleaseStringUTFChars(env, psn_token_string, psn_token);
			if(!connect_info.holepunch_session)
				err = CHIAKI_ERR_MEMORY;
		}
	}

	if(err == CHIAKI_ERR_SUCCESS)
		err = chiaki_session_init(&session->session, &connect_info, log);
'''), (
'''"eventRumble", "(II)V");
''',
'''"eventRumble", "(II)V");
	session->java_session_event_regist_meth = E->GetMethodID(env, session->java_session_class, "eventRegist", "(L"BASE_PACKAGE"/RegistHost;)V");
	// Looked up here because native threads cannot find the app's classes.
	session->java_target_class = E->NewGlobalRef(env, E->FindClass(env, BASE_PACKAGE"/Target"));
	session->java_regist_host_class = E->NewGlobalRef(env, E->FindClass(env, BASE_PACKAGE"/RegistHost"));
	session->java_regist_host_ctor = E->GetMethodID(env, session->java_regist_host_class, "<init>", REGIST_HOST_CTOR_SIG);
'''), (
'''	E->DeleteGlobalRef(env, session->java_session_class);
''',
'''	E->DeleteGlobalRef(env, session->java_session_class);
	E->DeleteGlobalRef(env, session->java_target_class);
	E->DeleteGlobalRef(env, session->java_regist_host_class);
'''), (
'JNIEXPORT jint JNICALL JNI_FCN(sessionStart)(',
'''JNIEXPORT void JNICALL JNI_FCN(setCaFile)(JNIEnv *env, jobject obj, jstring path_string)
{
	const char *path = E->GetStringUTFChars(env, path_string, NULL);
	chiaki_holepunch_set_ca_file(path);
	E->ReleaseStringUTFChars(env, path_string, path);
}

/** Blocks until the console answers through PSN, which can take half a minute. Call before sessionStart. */
JNIEXPORT jint JNICALL JNI_FCN(sessionConnectPsn)(JNIEnv *env, jobject obj, jlong ptr, jbyteArray duid_array)
{
	AndroidChiakiSession *session = (AndroidChiakiSession *)ptr;
	ChiakiHolepunchSession hp = session->session.holepunch_session;
	uint8_t duid[32];
	if(!hp || E->GetArrayLength(env, duid_array) != sizeof(duid))
		return CHIAKI_ERR_INVALID_DATA;
	E->GetByteArrayRegion(env, duid_array, 0, sizeof(duid), (jbyte *)duid);

	ChiakiErrorCode err = chiaki_holepunch_upnp_discover(hp);
	if(err == CHIAKI_ERR_SUCCESS)
		err = chiaki_holepunch_session_create(hp);
	if(err == CHIAKI_ERR_SUCCESS)
		err = holepunch_session_create_offer(hp);
	if(err == CHIAKI_ERR_SUCCESS)
		err = chiaki_holepunch_session_start(hp, duid, CHIAKI_HOLEPUNCH_CONSOLE_TYPE_PS5);
	if(err == CHIAKI_ERR_SUCCESS)
		err = chiaki_holepunch_session_punch_hole(hp, CHIAKI_HOLEPUNCH_PORT_TYPE_CTRL);
	CHIAKI_LOGI(session->log, "PSN connection: %s", chiaki_error_string(err));
	return err;
}

JNIEXPORT void JNICALL JNI_FCN(sessionCancelPsn)(JNIEnv *env, jobject obj, jlong ptr)
{
	AndroidChiakiSession *session = (AndroidChiakiSession *)ptr;
	if(session->session.holepunch_session)
		chiaki_holepunch_main_thread_cancel(session->session.holepunch_session, true);
}

JNIEXPORT void JNICALL JNI_FCN(sessionSetAudioGain)(JNIEnv *env, jobject obj, jlong ptr, jfloat gain)
{
	AndroidChiakiSession *session = (AndroidChiakiSession *)ptr;
	android_chiaki_audio_output_set_gain(session->audio_output, gain);
}

JNIEXPORT jint JNICALL JNI_FCN(sessionStart)('''))
