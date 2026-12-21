include ../common/base.mk
include $(COMMON)/java.mk
include $(COMMON)/clojure.mk
include $(COMMON)/native.mk
include $(COMMON)/vars-cli.mk
include $(COMMON)/docker.mk
include $(COMMON)/glojure.mk

include $(MAKES)/perl.mk
ifneq (,$(filter test-compile-real,$(MAKECMDGOALS)))
export UV_CACHE_DIR := $(LOCAL-CACHE)/uv
export UV_PYTHON_INSTALL_BIN := 0
include $(MAKES)/python.mk
include $(MAKES)/node.mk
include $(MAKES)/wasmtime.mk
endif

include $(MAKES)/shell.mk

YS_COMPILE_REAL_GLOAT ?= $(abspath $(GLOAT-BIN)/gloat)

BPAN-LOCAL := .bpan
BPAN-REPO-URL := https://github.com/bpan-org/bpan

ifeq ($(OS-NAME),windows)
PROVE-PATH := $(shell command -v prove)
PERL-CMD := $(dir $(PROVE-PATH))perl
PROVE := $(PERL-CMD) $(PROVE-PATH)
PROVE-YS := $(PROVE) --exec "bash $(ROOT)/util/prove-exec \
  $(abspath $(CLI-BIN))"
PROVE-BASH := $(PROVE) --exec bash
else
PROVE := prove
PROVE-YS := $(PROVE) --exec $(abspath $(CLI-BIN))
PROVE-BASH := $(PROVE)
endif

test := test/
TEST-RUN-BASH := test/taptest-failures.t
TEST-RUN-YS := $(filter-out $(TEST-RUN-BASH),$(wildcard test/*.t))

YSJ-TMP := .cache/tmp/ysj
YSJ-BIN-DIR := $(YSJ-TMP)/bin
YSJ-BIN := $(YSJ-BIN-DIR)/ys
YSJ-API-BIN := $(YSJ-BIN-DIR)/ys-$(YS_API_VERSION)
YSJ-DOCKER-CONFIG := $(YSJ-TMP)/docker

test-run: export PATH := $(abspath bin):$(PATH)


#------------------------------------------------------------------------------
build:: $(CLI-DEPS)

build-glojure:
	$(MAKE) build YAMLSCRIPT_ENGINE=glojure

build-graalvm:
	$(MAKE) build YAMLSCRIPT_ENGINE=graalvm

install: $(CLI-DEPS)
	mkdir -p $(PREFIX)/bin
	install -m 755 $(CLI-BIN) $(PREFIX)/bin/
ifneq ($(OS-NAME),windows)
	ln -fs $(notdir $(CLI-BIN)) \
	  $(PREFIX)/$(CLI-BIN:%-$(YS_VERSION)=%-$(YS_API_VERSION))
	ln -fs $(notdir $(CLI-BIN)) \
	  $(PREFIX)/$(CLI-BIN:%-$(YS_VERSION)=%)
endif
# The -T bb/clj/clj+ compile targets need the ys.v0 and data.json
# jars in ~/.m2:
	$(MAKE) -C $(ROOT)/v0 install

jar: $(CLI-JAR)

test: test-run test-snapshots

test-all: test-unit test-run test-snapshots

ifdef YS_RELEASE_USE_INSTALLED_YS
SNAPSHOT-TEST-DEPS := $(LEIN)
else
SNAPSHOT-TEST-DEPS := $(CLI-DEPS) $(LEIN)
endif

test-snapshots: $(SNAPSHOT-TEST-DEPS)
	test -f $(CLI-BIN)
	YS_SNAPSHOT_TEST_BIN=$(abspath $(CLI-BIN)) \
	  $(MAKE) -C $(ROOT)/core shell \
	  YS=$(abspath $(CLI-BIN)) \
	  CMD='lein test yamlscript.snapshots-test'

test-unit: $(LEIN) $(CORE-INSTALLED)
	lein test $(lein-test)

test-compile: $(CLI-DEPS) $(LEIN) $(CORE-INSTALLED)
	YS_COMPILE_TEST_BIN=$(abspath $(CLI-BIN)) \
	  lein test yamlscript.compile-test

test-expression: $(CLI-DEPS) $(LEIN) $(CORE-INSTALLED)
	YS_EXPRESSION_TEST_BIN=$(abspath $(CLI-BIN)) \
	  lein test yamlscript.expression-test

test-compile-real: $(CLI-DEPS) $(LEIN) $(CORE-INSTALLED) \
    $(GLOAT) $(PYTHON) $(NODE) $(WASMTIME)
	YS_COMPILE_TEST_BIN=$(abspath $(CLI-BIN)) \
	  YS_COMPILE_REAL_GLOAT=$(YS_COMPILE_REAL_GLOAT) \
	  YS_COMPILE_PYTHON=$(PYTHON) \
	  YS_COMPILE_NODE=$(NODE) YS_COMPILE_WASMTIME=$(WASMTIME) \
	  lein test :only yamlscript.compile-test/real-gloat-artifacts

test-install: $(CLI-DEPS) $(LEIN) $(CORE-INSTALLED)
ifeq ($(YAMLSCRIPT_ENGINE),graalvm)
	$(MAKE) build-glojure
endif
	YS_INSTALL_TEST_BIN=$(abspath $(CLI-BIN)) \
	  lein test yamlscript.util-test yamlscript.install-cli-test

test-glojure-build-inputs: $(CLI-DEPS) $(PERL)
	YS_TEST_GO='$(abspath $(GO))' \
	  YS_TEST_CLI='$(abspath $(CLI-BIN-GLOJURE))' \
	  YS_TEST_VERSION='$(YS_VERSION)' \
	  YS_TEST_GLJ_VERSION='$(GLOJURE-VERSION)' \
	  YS_TEST_RUNTIME_REF='$(YS-GLJ-REF)' \
	  YS_TEST_API_VERSION='$(YS_API_VERSION)' \
	  bash test/glojure-build-inputs.bash

ifdef YS_RELEASE_USE_INSTALLED_YS
TEST-RUN-DEPS := $(PERL) $(BPAN-LOCAL)
else
TEST-RUN-DEPS := $(PERL) $(CLI-DEPS) $(BPAN-LOCAL)
endif

test-run: $(TEST-RUN-DEPS)
ifdef YS_RELEASE_USE_INSTALLED_YS
	test -f $(CLI-BIN)
endif
	$(PROVE-YS) \
	  $${TEST_VERBOSE:+'-v'} $(TEST-RUN-YS)
	$(PROVE-BASH) $${TEST_VERBOSE:+'-v'} $(TEST-RUN-BASH)

test-ysj: export DOCKER_CONFIG := $(abspath $(YSJ-DOCKER-CONFIG))
test-ysj: export PATH := $(abspath $(YSJ-BIN-DIR)):$(PATH)
test-ysj: export YS_BIN_DIR := $(abspath $(YSJ-BIN-DIR))
test-ysj: $(PERL) $(YSJ-BIN) $(YSJ-API-BIN) $(YSJ-DOCKER-CONFIG) \
	  $(BPAN-LOCAL)
	$(PROVE) $${TEST_VERBOSE:+'-v'} $(test)

repl-deps:: $(CORE-INSTALLED)

clean::
	$(RM) -r .cpcache/
	$(RM) $(YS-BUILD-LOG)

realclean::
	$(RM) -r bin lib $(BPAN-LOCAL)

distclean::
	$(RM) -r tui/.cache/

$(BPAN-LOCAL):
	git clone --depth=1 $(BPAN-REPO-URL) $@

$(YSJ-BIN): $(ROOT)/util/ysj
	mkdir -p $(dir $@)
	printf '%s\n' \
	  '#!/usr/bin/env bash' \
	  'exec $(abspath $<) "$$@"' > $@
	chmod 755 $@

$(YSJ-API-BIN): $(YSJ-BIN)
	ln -fs ys $@

$(YSJ-DOCKER-CONFIG):
	mkdir -p $@

ifeq ($(YAMLSCRIPT_ENGINE),graalvm)
ifndef PROPER-BUILD-ENV
$(CLI-BIN-GRAALVM): $(DOCKER-RUN-FILE)
	$(DOCKER-EXEC) make -C cli $@
else

$(CLI-BIN-GRAALVM): $(CLI-JAR) $(REFLECTION-JSON)
ifneq (true,$(LIBZ))
	$(error *** \
	  The 'libz.$(SO)' library is required by native-image but not installed)
endif
	mkdir -p $(dir $@)
	# The next command may take a long time (a minute or so)
	( set -x && \
	  $(TIME) \
	  $(NATIVE-ENV) \
	  $(NATIVE-IMAGE) \
	    -H:ConfigurationFileDirectories=config/ \
	    $(NATIVE-OPTS) \
	    -jar $< \
	    -o $(CLI-OUT) \
	) 2>&1 | tee $(YS-BUILD-LOG)
	test -f $@
	touch $@
endif

else ifeq ($(YAMLSCRIPT_ENGINE),glojure)

# Gloat copies one extra Go tree. Stage the terminal adapter alongside
# the parser for CLI builds only; libys uses the original parser tree.
TUI-PACKAGE := $(ROOT)/.cache/ys-tui/$(if $(GLOAT-WASI-TARGET),wasi,native)/goyamlparser
TUI-SOURCES := $(wildcard tui/*.go) tui/climit.yaml
GLOAT-CLI-OUTPUT := $(CLI-BIN-GLOJURE)

ifeq (,$(GLOAT-WASI-TARGET))
TUI-DEPS-ENV := GLOAT_GLJDEPS=$(abspath tui/gljdeps.edn)
ifneq ($(CLIMIT-LOCAL-DIR),)
# Generate the module first so the local CLImiT replacement can be added
# before the Go build.
TUI-GO-DIR := $(ROOT)/.cache/ys-tui/native/cli-go
GLOAT-CLI-OUTPUT := $(TUI-GO-DIR)/
TUI-GO-PLATFORM := $(subst /, ,$(GLOAT_PLATFORM))
endif
endif

GLOAT-CLI-SRCS := \
  $(GLOJURE-SRCS) \
  src/yamlscript/util/install.clj \
  src/yamlscript/util/compile.clj \
  gloat/src/yamlscript/util_platform.clj \
  gloat/src/yamlscript/cli.clj

$(CLI-BIN-GLOJURE): \
  $(GLOAT-RUN-DEPS) $(GLOJURE-PREPARED-STAMP) $(GLOAT-CLI-SRCS) \
  $(YS-GLJ-PREPARED) $(TUI-SOURCES) tui/gljdeps.edn $(if $(TUI-GO-DIR),$(GO))
	+$(GLOAT-PINNED-MAKE) _build-glojure-cli

_build-glojure-cli:
	mkdir -p $(dir $(CLI-BIN-GLOJURE))
	mkdir -p $(TUI-PACKAGE)
	cp $(GO-YAML-GENERATED-DIR)/*.go $(if $(GLOAT-WASI-TARGET),tui/tui_wasi.go,$(TUI-SOURCES)) $(TUI-PACKAGE)/
	</dev/null env -u GOROOT -u ROOT \
	  CGO_ENABLED=0 \
	  GLOAT_YS_RUNTIME=all \
	  GLOAT_MODULE=github.com/yaml/yamlscript \
	  $(TUI-DEPS-ENV) \
	  GLOAT_EXTRA_GO_DIR=$(TUI-PACKAGE) \
	  GLOAT_ENGINE=$(GLOAT-ENGINE) \
	  $(GLOAT-RUN) --force $(GLOAT-PLATFORM-OPT) \
	  $(GLOAT-CLI-SRCS) -o "$(GLOAT-CLI-OUTPUT)"
ifneq ($(TUI-GO-DIR),)
	cd "$(TUI-GO-DIR)" && GOWORK=off "$(GO)" mod edit \
	  -replace='github.com/climit-cc/climit=$(abspath $(CLIMIT-LOCAL-DIR))'
	+CGO_ENABLED=0 GOWORK=off $(MAKE) --no-print-directory -C "$(TUI-GO-DIR)" \
	  M="$(M)" GO-VERSION="$(GO-VERSION)" BINARY="$(abspath $(CLI-BIN-GLOJURE))" \
	  $(if $(TUI-GO-PLATFORM),GOOS=$(word 1,$(TUI-GO-PLATFORM)) GOARCH=$(word 2,$(TUI-GO-PLATFORM))) build
endif
	test -x $(CLI-BIN-GLOJURE)
ifeq (,$(GLOAT-WINDOWS-TARGET)$(GLOAT-WASI-TARGET))
	ln -fs $(notdir $(CLI-BIN-GLOJURE)) \
	  $(CLI-BIN-GLOJURE:%-$(YS_VERSION)=%-$(YS_API_VERSION))
	ln -fs $(notdir $(CLI-BIN-GLOJURE)) \
	  $(CLI-BIN-GLOJURE:%-$(YS_VERSION)=%)
endif

else
$(error Unknown YAMLSCRIPT_ENGINE '$(YAMLSCRIPT_ENGINE)')
endif

$(CLI-JAR): $(LEIN) $(CLI-JAR-DEPS)
	lein uberjar

$(CORE-INSTALLED): $(CORE-JAR)
	$(MAKE) -C $(CORE-DIR) $@

$(CORE-JAR):
	$(MAKE) -C $(CORE-DIR)
