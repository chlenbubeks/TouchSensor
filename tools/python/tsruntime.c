// One private VM on the scripting worker. No Android objects are exposed to Python.
#include "py/compile.h"
#include "py/runtime.h"
#include "py/gc.h"
#include "py/stackctrl.h"
#include "port/micropython_embed.h"
#include <string.h>
#include <time.h>
#include <stdint.h>
#include <stdlib.h>

MP_REGISTER_ROOT_POINTER(mp_obj_t ts_code[18]);
MP_REGISTER_ROOT_POINTER(mp_obj_t ts_source[18]);
static uint64_t deadline;
static unsigned ticks, next_slot;
static uint64_t millis(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}
void ts_poll(void) {
    if ((++ticks & 511) == 0 && millis() >= deadline)
        mp_raise_msg(&mp_type_RuntimeError, MP_ERROR_TEXT("Python time limit"));
}
static char transcript[16384];
static size_t logged;
void mp_hal_stdout_tx_strn_cooked(const char *str, size_t len) {
    if (len > sizeof(transcript)-logged) len=sizeof(transcript)-logged;
    memcpy(transcript+logged,str,len);
    logged+=len;
}
static mp_obj_t compiled(const char *source, size_t len, int slot, const char *title) {
    int start = slot < 0 ? 2 : slot, end = slot < 0 ? 18 : slot+1;
    for (int i=start;i<end;i++) {
        mp_obj_t prev = MP_STATE_VM(ts_source)[i];
        if (prev == MP_OBJ_NULL) continue;
        size_t n;
        const char *s = mp_obj_str_get_data(prev,&n);
        if (n==len && !memcmp(s,source,n)) return MP_STATE_VM(ts_code)[i];
    }
    if (slot < 0) slot = 2 + next_slot++ % 16;
    mp_lexer_t *lex = mp_lexer_new_from_str_len(qstr_from_str(title),source,len,0);
    qstr filename = lex->source_name;
    mp_parse_tree_t ast=mp_parse(lex,MP_PARSE_FILE_INPUT);
    mp_obj_t func=mp_compile(&ast,filename,false);
    MP_STATE_VM(ts_source)[slot]=mp_obj_new_str(source,len);
    MP_STATE_VM(ts_code)[slot]=func;
    return func;
}

#ifndef NO_QSTR
#include <jni.h>
// A failed VM is reset before its next request. The host process never loads this library.
static union { uint64_t alignment; uint8_t data[4*1024*1024]; } arena;
static int initialized, restart;
JNIEXPORT jbyteArray JNICALL Java_com_nodeframe_mobile_PyNative_execute(
        JNIEnv *env,jclass klass,jbyteArray bootstrap,jbyteArray script,jbyteArray input,jbyteArray finish,jint budget) {
    int anchor;
    if (initialized && restart) {
        mp_stack_set_top(&anchor);
        mp_embed_deinit();
        initialized=restart=0;
    }
    if (!initialized) {
        memset(&mp_state_ctx,0,sizeof(mp_state_ctx));
        mp_embed_init(arena.data,sizeof(arena.data),&anchor);
        initialized=1;
    }
    mp_stack_set_top(&anchor);
    mp_stack_set_limit(192*1024);
    jbyteArray args[4]={bootstrap,script,input,finish};
    char *data[4];
    int len[4];
    for (int i=0;i<4;i++) {
        len[i]=(*env)->GetArrayLength(env,args[i]);
        data[i]=(char*)(*env)->GetByteArrayElements(env,args[i],NULL);
        if (!data[i]) {
            for(int k=0;k<i;k++)(*env)->ReleaseByteArrayElements(env,args[k],(jbyte*)data[k],JNI_ABORT);
            return NULL;
        }
    }
    deadline=millis()+budget;
    logged=0;
    nlr_buf_t nlr;
    const char *body;
    size_t size;
    uint8_t error;
    if (nlr_push(&nlr)==0) {
        mp_obj_dict_t *globals = &MP_STATE_VM(dict_main);
        mp_globals_set(globals);
        mp_locals_set(globals);
        mp_map_clear(&globals->map);
        mp_store_global(MP_QSTR___name__,MP_OBJ_NEW_QSTR(MP_QSTR___main__));
        mp_store_global(qstr_from_str("_packet"),mp_obj_new_str(data[2],len[2]));
        mp_call_function_0(compiled(data[0],len[0],0,"touchsensor.py"));
        mp_call_function_0(compiled(data[1],len[1],-1,"script.py"));
        mp_call_function_0(compiled(data[3],len[3],1,"result.py"));
        mp_obj_t result=mp_load_global(qstr_from_str("_response"));
        if (!mp_obj_is_str(result)) mp_raise_ValueError(MP_ERROR_TEXT("Expected JSON"));
        body=mp_obj_str_get_data(result,&size);
        if (size>196608) mp_raise_ValueError(MP_ERROR_TEXT("Too many edits"));
        error=0;
        nlr_pop();
    } else {
        restart=1;
        if (logged>8192) logged=8192;
        mp_obj_print_exception(&mp_plat_print,(mp_obj_t)nlr.ret_val);
        body=""; size=0; error=1;
    }
    uint8_t header[]={error,logged>>8,logged&255};
    jbyteArray out=(*env)->NewByteArray(env,3+logged+size);
    if(out) {
        (*env)->SetByteArrayRegion(env,out,0,3,(jbyte*)header);
        (*env)->SetByteArrayRegion(env,out,3,logged,(jbyte*)transcript);
        if(size) (*env)->SetByteArrayRegion(env,out,3+logged,size,(jbyte*)body);
    }
    for(int i=0;i<4;i++)(*env)->ReleaseByteArrayElements(env,args[i],(jbyte*)data[i],JNI_ABORT);
    return out;
}
#endif
