MICROPYTHON_TOP = upstream
SRC_QSTR += upstream/extmod/modjson.c tsruntime.c
include $(MICROPYTHON_TOP)/ports/embed/embed.mk
