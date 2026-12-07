SHELL := bash

ROOT := $(shell \
	cd '$(abspath $(dir $(lastword $(MAKEFILE_LIST))))' && pwd -P)

# The release tarballs pin these two at the top of their Makefile copy
# of this file (see the root Makefile); the defaults are the v0 track:
YAMLSCRIPT_VERSION ?= 0.3.8
YS_API_VERSION ?= 0
YS-NS := ys.v$(YS_API_VERSION)

YS-FILES := $(filter-out %-build-report.html,\
	$(wildcard ys ys.exe ys-[0-9]*))
YS := $(firstword $(YS-FILES))
LIBYS := $(firstword $(wildcard libys.so* libys.dylib* libys.dll))
LIBYS-FILES := $(wildcard libys.so* libys.dylib* libys.dll)

PREFIX ?= /usr/local

# Set M2=0 to skip installing the bundled $(YS-NS) jars into ~/.m2
M2 ?= 1

install:
ifneq (,$(YS))
	mkdir -p $(PREFIX)/bin
	cp -pP $(YS-FILES) $(PREFIX)/bin/
	@echo 'Installed $(PREFIX)/bin/$(YS)' \
		'- version $(YAMLSCRIPT_VERSION)'
ifneq (,$(wildcard m2/repository))
ifneq (0,$(M2))
	@if [[ $$(id -u) == 0 ]]; then \
	  echo "Not installing the $(YS-NS) jars into ~/.m2 (running as root)."; \
	  echo "Run 'ys --install-m2' as a normal"; \
	  echo "user to enable java free 'ys -T bb' scripts."; \
	else \
	  mkdir -p $$HOME/.m2/repository; \
	  cp -pR m2/repository/. $$HOME/.m2/repository/; \
	  jar=$$HOME/.m2/repository/org/yamlscript/$(YS-NS); \
	  jar=$$jar/$(YAMLSCRIPT_VERSION)/$(YS-NS)-$(YAMLSCRIPT_VERSION).jar; \
	  if [[ ! -e $$jar.d ]] && command -v unzip >/dev/null; then \
	    unzip -o -q $$jar -d $$jar.d; \
	  fi; \
	  echo "Installed the $(YS-NS) jars into ~/.m2/repository"; \
	fi
endif
endif
else ifneq (,$(LIBYS))
	mkdir -p $(PREFIX)/lib
	cp -pP $(LIBYS-FILES) $(PREFIX)/lib/
	mkdir -p $(PREFIX)/include/libys-$(YAMLSCRIPT_VERSION)
	cp -pP *.h $(PREFIX)/include/libys-$(YAMLSCRIPT_VERSION)/
	@echo 'Installed $(PREFIX)/lib/$(LIBYS)' \
		'- version $(YAMLSCRIPT_VERSION)'
else
	$(error Weird! Nothing to install in this directory.)
endif
