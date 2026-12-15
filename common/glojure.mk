# Development checkouts under repos/ take precedence over the pinned
# releases below, the way Gloat itself prefers its repos/ys-vN-glj.
# Only committed work counts: the runtime is fetched at the checkout's
# HEAD commit. Set GLOAT-LOCAL-DIR or YS-GLJ-LOCAL-DIR to empty on the
# make command line to build from the pins with the checkouts present.
GLOAT-LOCAL-DIR ?= $(wildcard $(ROOT)/repos/gloat)
ifneq ($(GLOAT-LOCAL-DIR),)
GLOAT-DIR ?= $(GLOAT-LOCAL-DIR)
endif

# Use CLImiT sources from a multi-repository development checkout.
CLIMIT-LOCAL-DIR ?= $(patsubst %/go.mod,%,$(firstword $(wildcard \
  $(ROOT)/repos/climit/go.mod \
  $(if $(filter repos,$(notdir $(abspath $(ROOT)/..))),$(ROOT)/../climit/go.mod))))

# GLOAT-VERSION := 0.1.97
include $(MAKES)/gloat.mk
# GLOJURE-VERSION := 0.7.25
include $(MAKES)/glojure.mk
GO-VERSION := 1.24.0
ifdef IS-MACOS
GO-VERSION := 1.25.7
endif
ifneq ($(filter cli www,$(notdir $(CURDIR))),)
GO-VERSION := 1.26.0
endif
include $(MAKES)/go.mk
include $(MAKES)/perl.mk

PERL-CMD := $(PERL)
ifeq ($(OS-NAME),windows)
# Makes uses $(PERL) as a system-Perl availability sentinel on Windows.
PERL-CMD := perl
endif

GLOAT-RUN-DEPS := $(GLOAT)
GLOAT-RUN := $(GLOAT-BIN)/gloat
ifeq ($(OS-NAME),windows)
# Gloat cannot find tools installed during its first Windows run.
# Populate its managed cache and prepare its Glojure binary for Windows.
GLOAT-WINDOWS-PATH-DEPS := $(GLOAT-DIR)/.cache/.windows-path-deps
GLOAT-RUN-DEPS += $(GLOAT-WINDOWS-PATH-DEPS)
GLOAT-RUN := \
  PATH="$$(cat $(GLOAT-WINDOWS-PATH-DEPS)):/usr/bin:$$PATH" \
  /usr/bin/bash $(GLOAT-BIN)/gloat

$(GLOAT-WINDOWS-PATH-DEPS): $(GLOAT) $(ROOT)/common/glojure.mk
	TAR_OPTIONS=--force-local \
	  $(GLOAT-PINNED-MAKE) --quiet -C $(GLOAT-DIR) \
	  path-bb path-go path-glj >/dev/null
	gloat_dir=$$(cd $(GLOAT-DIR) && pwd -P); \
	  cache_path=; \
	  for bin_dir in "$$gloat_dir"/.cache/local/*/bin; do \
	    [[ -d "$$bin_dir" ]] || continue; \
	    if [[ -f "$$bin_dir/glj" ]]; then \
	      cp -p "$$bin_dir/glj" "$$bin_dir/glj.exe"; \
	    fi; \
	    cache_path=$${cache_path:+$$cache_path:}$$bin_dir; \
	  done; \
	  [[ $$cache_path ]]; \
	  printf '%s\n' "$$cache_path" > $@
endif

GLOAT-ENGINE ?= glj
GLOAT-PLATFORM-OPT := \
  $(if $(GLOAT_PLATFORM),--platform=$(GLOAT_PLATFORM))
GLOAT-WINDOWS-TARGET := $(filter windows/%,$(GLOAT_PLATFORM))
GLOAT-WASI-TARGET := $(filter wasip1/wasm,$(GLOAT_PLATFORM))

GO-YAML-REF ?= 14f6a7261be3104f473c4ca93e3abf304c29a740
GO-YAML-REPO ?= https://github.com/yaml/go-yaml
GO-YAML-SRC-DIR := $(ROOT)/.cache/glojure-parser/go-yaml-$(GO-YAML-REF)
GO-YAML-STAMP := $(GO-YAML-SRC-DIR)/.fetched
GO-YAML-GENERATED-DIR := $(ROOT)/internal/goyamlparser
GO-YAML-GENERATED-STAMP := $(GO-YAML-GENERATED-DIR)/.generated
# The prepare scripts are YS programs. They run under the released ys that
# Makes installs as YS (common/vars.mk), not under the ys being built.
GO-YAML-PREPARE := $(ROOT)/core/gloat/prepare-go-yaml-parser

GLOJURE-SRC-DIR := $(ROOT)/.cache/glojure-src
GLOJURE-PREPARED-STAMP := $(GLOJURE-SRC-DIR)/.prepared
GLOJURE-SRC-PREPARE := $(ROOT)/core/gloat/prepare-clojure-source
GLOJURE-REF ?= v$(GLOJURE-VERSION)
GLOJURE-REPO ?= https://github.com/glojurelang/glojure
GLOJURE-UPSTREAM-DIR := \
  $(ROOT)/.cache/glojure-source/glojure-$(GLOJURE-VERSION)
GLOJURE-UPSTREAM-STAMP := $(GLOJURE-UPSTREAM-DIR)/.fetched
GLOJURE-STDLIB-DIR := $(GLOJURE-UPSTREAM-DIR)/pkg/stdlib

# Always prepare the runtime from this YAMLScript checkout. This picks up
# the version bump performed by make release without needing a published JAR.
# The runtime module is ys-v$(YS_API_VERSION)-glj; each track pins its own ref.
# ys-v0-glj v0.1.12 and ys-v1-glj v0.1.2:
YS-V0-GLJ-REF := a925835869a0c124466d5b833b4092f008c97957
YS-V1-GLJ-REF := 1eae8625d445aab0c281e905e4112a635ecd12b0
YS-GLJ-LOCAL-DIR ?= $(wildcard $(ROOT)/repos/ys-v$(YS_API_VERSION)-glj)
ifneq ($(YS-GLJ-LOCAL-DIR),)
YS-GLJ-REPO ?= $(YS-GLJ-LOCAL-DIR)
YS-GLJ-REF := $(shell git -C '$(YS-GLJ-LOCAL-DIR)' rev-parse HEAD)
else
YS-GLJ-REF := $(YS-V$(YS_API_VERSION)-GLJ-REF)
endif
YS-GLJ-REPO ?= https://github.com/gloathub/ys-v$(YS_API_VERSION)-glj
GLOAT-BUILD-REF := $(if $(GLOAT-LOCAL-DIR),$(shell \
  git -C '$(GLOAT-LOCAL-DIR)' rev-parse HEAD),$(GLOAT-VERSION))
YS-SOURCE ?= $(ROOT)/core/lib
GLOJURE-BUILD-DIR := $(or $(GLOJURE_DIR),$(GLOJURE-UPSTREAM-DIR))
GLOJURE-BUILD-REF := $(if $(GLOJURE_DIR),$(shell \
  git -C '$(GLOJURE_DIR)' rev-parse HEAD),$(GLOJURE-VERSION))
GLOJURE-BUILD-GLJ := $(or $(wildcard \
  $(GLOJURE_DIR)/bin/$(subst /,_,$(HOST-GLOAT-PLATFORM))/glj \
  $(GLOJURE_DIR)/bin/$(subst /,_,$(HOST-GLOAT-PLATFORM))/glj.exe),$(GLJ))
YS-GLJ-CACHE-KEY := $(YS-GLJ-REF)-$(YS_VERSION)-$(GLOJURE-BUILD-REF)
YS-GLJ-DIR ?= $(ROOT)/.cache/ys-v$(YS_API_VERSION)-glj/$(YS-GLJ-CACHE-KEY)
YS-GLJ-FETCHED := $(YS-GLJ-DIR)/.fetched
YS-GLJ-PREPARED := $(YS-GLJ-DIR)/.prepared
YS-SOURCES := \
  $(wildcard $(YS-SOURCE)/ys/*.clj*) \
  $(wildcard $(YS-SOURCE)/ys/v[0-9]*/*.clj*) \
  $(wildcard $(YS-SOURCE)/yamlscript/*.clj*) \
  $(wildcard $(YS-SOURCE)/yamlscript/v[0-9]*/*.clj*)

# Explicit command-line variables are inherited by Gloat's own make process.
# Keep these overrides on the compiler invocation, not on unrelated submakes.
GLOAT-PINNED-MAKE = $(MAKE) --no-print-directory \
  GLOJURE-VERSION=$(GLOJURE-VERSION) \
  GLOJURE_DIR='$(GLOJURE-BUILD-DIR)' \
  YS-API=$(YS_API_VERSION) \
  YS-GLJ-DIR='$(YS-GLJ-DIR)' \
  YS-GLJ-DEV-DIR='$(YS-GLJ-DIR)'

$(YS-GLJ-FETCHED):
	$(if $(YS-GLJ-REF),,$(error YS-V$(YS_API_VERSION)-GLJ-REF is not set))
	rm -rf '$(YS-GLJ-DIR).tmp'
	mkdir -p '$(dir $(YS-GLJ-DIR))'
	git init '$(YS-GLJ-DIR).tmp'
	git -C '$(YS-GLJ-DIR).tmp' fetch --depth=1 \
	  '$(YS-GLJ-REPO)' '$(YS-GLJ-REF)'
	test "$$(git -C '$(YS-GLJ-DIR).tmp' rev-parse FETCH_HEAD)" \
	  = '$(YS-GLJ-REF)'
	git -C '$(YS-GLJ-DIR).tmp' checkout --detach FETCH_HEAD
	rm -rf '$(YS-GLJ-DIR)'
	mv '$(YS-GLJ-DIR).tmp' '$(YS-GLJ-DIR)'
	touch '$@'

$(YS-GLJ-PREPARED): $(YS-GLJ-FETCHED) $(YS-SOURCES) \
  $(GLOJURE-UPSTREAM-STAMP) $(GLOJURE-BUILD-GLJ) $(GO) $(PERL) \
  $(ROOT)/Meta $(ROOT)/common/glojure.mk
	cd '$(YS-GLJ-DIR)' && env -u GOROOT -u ROOT \
	  GLJ='$(abspath $(GLOJURE-BUILD-GLJ))' \
	  GLOJURE_SRC='$(GLOJURE-BUILD-DIR)' \
	  GO='$(abspath $(GO))' PERL='$(PERL-CMD)' \
	  YS_API_VERSION='$(YS_API_VERSION)' YS_VERSION='$(YS_VERSION)' \
	  YS_SOURCE='$(YS-SOURCE)' \
	  bash script/generate
	printf '%s\n' 'gloat=$(GLOAT-BUILD-REF)' \
	  'glojure=$(GLOJURE-VERSION)' 'ys-v$(YS_API_VERSION)-glj=$(YS-GLJ-REF)' \
	  'yamlscript=$(YS_VERSION)' > '$@'

prepare-glojure-runtime: $(YS-GLJ-PREPARED)

glojure-build-info: $(YS-GLJ-PREPARED)
	@cat '$(YS-GLJ-PREPARED)'
	@printf '%s\n' 'runtime-dir=$(YS-GLJ-DIR)' \
	  'glojure-dir=$(GLOJURE-BUILD-DIR)' \
	  'gloat-dir=$(GLOAT-DIR)'

TOOLS-CLI-VERSION := 1.0.219
TOOLS-CLI-JAR := \
  $(LOCAL-CACHE)/tools.cli-$(TOOLS-CLI-VERSION).jar
TOOLS-CLI-MAVEN := \
  https://repo1.maven.org/maven2/org/clojure/tools.cli
TOOLS-CLI-FILE := tools.cli-$(TOOLS-CLI-VERSION).jar
TOOLS-CLI-URL := \
  $(TOOLS-CLI-MAVEN)/$(TOOLS-CLI-VERSION)/$(TOOLS-CLI-FILE)
GLOJURE-TOOLS-CLI-CLJC := \
  $(GLOJURE-SRC-DIR)/vendor/clojure/tools/cli.cljc
GLOJURE-TOOLS-CLI-SRC := \
  $(GLOJURE-SRC-DIR)/vendor/clojure/tools/cli.clj
GLOJURE-COMPILER-NAMES := \
  lex ast composer resolver references lexer ysreader builder transformers \
  transformer constructor printer
GLOJURE-COMPILER-SRCS := \
  $(GLOJURE-COMPILER-NAMES:%=$(GLOJURE-SRC-DIR)/yamlscript/%.clj)
GLOJURE-IPC-SRC := $(GLOJURE-SRC-DIR)/yamlscript/ipc.clj
GLOJURE-REFERENCE-SRC := $(GLOJURE-SRC-DIR)/yamlscript/reference.clj
GLOJURE-GLOBAL-SRC := $(GLOJURE-SRC-DIR)/yamlscript/global.clj
GLOJURE-PPRINT-SRC := $(GLOJURE-SRC-DIR)/yamlscript/pprint.clj
GLOJURE-TAPTEST-SRC := \
  $(GLOJURE-SRC-DIR)/yamlscript/module/taptest.clj
GLOJURE-VERSION-SRC := $(GLOJURE-SRC-DIR)/yamlscript/version.clj
GLOJURE-API-VERSION-STAMP := \
  $(GLOJURE-SRC-DIR)/yamlscript/.api-version-$(YS_API_VERSION)
GLOJURE-DEPS-CLJC-NAMES := \
  grenadine/version \
  grenadine/gitlibs \
  grenadine/xml_tree \
  grenadine/lock \
  grenadine/repo \
  grenadine/coordinate \
  grenadine/expander \
  grenadine/graph \
  grenadine/pom \
  grenadine/basis \
  grenadine/core \
  grenadine/runtime \
  grenadine/require_deps \
  grenadine/xml \
  clojurestar/deps
GLOJURE-DEPS-CLJC-SRCS := \
  $(GLOJURE-DEPS-CLJC-NAMES:%=$(GLOJURE-SRC-DIR)/vendor/%.clj)
GLOJURE-DEPS-FACADE := \
  $(GLOJURE-SRC-DIR)/vendor/glojure/deps.clj
GLOJURE-DEPS-SRCS := \
  $(GLOJURE-DEPS-CLJC-SRCS) \
  $(GLOJURE-DEPS-FACADE)

GLOJURE-SRCS := \
  $(GLOJURE-TOOLS-CLI-SRC) \
  $(GLOJURE-DEPS-SRCS) \
  $(GLOJURE-GLOBAL-SRC) \
  $(GLOJURE-IPC-SRC) \
  $(GLOJURE-REFERENCE-SRC) \
  $(GLOJURE-PPRINT-SRC) \
  $(GLOJURE-TAPTEST-SRC) \
  $(ROOT)/core/glj/yamlscript/module/csv.clj \
  $(ROOT)/core/glj/yamlscript/module/fs.clj \
  $(ROOT)/core/glj/yamlscript/module/http.clj \
  $(ROOT)/core/glj/yamlscript/module/io.clj \
  $(ROOT)/core/glj/yamlscript/module/pprint.clj \
  $(ROOT)/core/glj/yamlscript/module/pods.clj \
  $(ROOT)/core/glj/yamlscript/engine.clj \
  $(ROOT)/core/glj/yamlscript/parser.clj \
  $(ROOT)/core/glj/yamlscript/process.clj \
  $(ROOT)/core/glj/yamlscript/regex.clj \
  $(GLOJURE-VERSION-SRC) \
  $(GLOJURE-COMPILER-SRCS) \
  $(ROOT)/core/glj/yamlscript/compiler.clj \
  $(ROOT)/core/lib/yamlscript/imports.clj \
  $(ROOT)/core/glj/yamlscript/runtime.clj

$(GLOJURE-UPSTREAM-STAMP):
	rm -rf '$(GLOJURE-UPSTREAM-DIR).tmp'
	mkdir -p $(dir $(GLOJURE-UPSTREAM-DIR))
	git init '$(GLOJURE-UPSTREAM-DIR).tmp'
	git -C '$(GLOJURE-UPSTREAM-DIR).tmp' fetch --depth=1 \
	  '$(GLOJURE-REPO)' '$(GLOJURE-REF)'
	git -C '$(GLOJURE-UPSTREAM-DIR).tmp' checkout --detach FETCH_HEAD
	rm -rf '$(GLOJURE-UPSTREAM-DIR)'
	mv '$(GLOJURE-UPSTREAM-DIR).tmp' '$(GLOJURE-UPSTREAM-DIR)'
	touch '$@'

$(GO-YAML-STAMP):
	rm -rf '$(GO-YAML-SRC-DIR).tmp'
	mkdir -p $(dir $(GO-YAML-SRC-DIR))
	git init '$(GO-YAML-SRC-DIR).tmp'
	git -C '$(GO-YAML-SRC-DIR).tmp' fetch --depth=1 \
	  '$(GO-YAML-REPO)' '$(GO-YAML-REF)'
	git -C '$(GO-YAML-SRC-DIR).tmp' checkout --detach FETCH_HEAD
	rm -rf '$(GO-YAML-SRC-DIR)'
	mv '$(GO-YAML-SRC-DIR).tmp' '$(GO-YAML-SRC-DIR)'
	touch '$@'

$(GO-YAML-GENERATED-STAMP): \
  $(GO-YAML-STAMP) $(GO-YAML-PREPARE) $(YS)
	$(YS) $(GO-YAML-PREPARE) \
	  $(GO-YAML-SRC-DIR) $(GO-YAML-GENERATED-DIR)
	touch '$@'

$(GLOJURE-SRC-DIR)/yamlscript/%.clj: \
  $(ROOT)/core/src/yamlscript/%.clj $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-IPC-SRC): \
  $(ROOT)/core/lib/yamlscript/ipc.cljc $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-REFERENCE-SRC): \
  $(ROOT)/core/lib/yamlscript/reference.cljc $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-GLOBAL-SRC): \
  $(ROOT)/core/lib/yamlscript/global.clj $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-PPRINT-SRC): \
  $(ROOT)/core/lib/yamlscript/pprint.cljc $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-TAPTEST-SRC): \
  $(ROOT)/core/lib/yamlscript/taptest.clj $(GLOJURE-SRC-PREPARE) $(PERL) \
  $(ROOT)/common/glojure.mk
	mkdir -p $(dir $@)
	$(PERL-CMD) -pe \
	  's/^\(ns yamlscript\.taptest\b/(ns yamlscript.module.taptest/' \
	  $< > $@

# The API version (make var api=N) is baked into the Gloat builds here.
# The stamp file is named after it so that version.clj is regenerated (and
# the binaries rebuilt) when a build switches tracks.
$(GLOJURE-VERSION-SRC): \
  $(ROOT)/core/src/yamlscript/version.clj $(GLOJURE-API-VERSION-STAMP) \
  $(PERL) $(ROOT)/common/glojure.mk
	mkdir -p $(dir $@)
	$(PERL-CMD) -pe \
	  's/^(\(def api-version-default )\d+/$${1}$(YS_API_VERSION)/' \
	  $< > $@

$(GLOJURE-API-VERSION-STAMP):
	mkdir -p $(dir $@)
	$(RM) $(dir $@).api-version-*
	touch $@

$(GLOJURE-DEPS-CLJC-SRCS): \
  $(GLOJURE-SRC-DIR)/vendor/%.clj: \
  $(GLOJURE-UPSTREAM-STAMP) $(GLOJURE-SRC-PREPARE) $(YS) \
  $(ROOT)/common/glojure.mk
	test -f $(GLOJURE-STDLIB-DIR)/$*.cljc
	$(YS) $(GLOJURE-SRC-PREPARE) \
	  $(GLOJURE-STDLIB-DIR)/$*.cljc $@

$(GLOJURE-DEPS-FACADE): \
  $(GLOJURE-UPSTREAM-STAMP) $(GLOJURE-SRC-PREPARE) $(PERL) \
  $(ROOT)/common/glojure.mk
	test -f $(GLOJURE-STDLIB-DIR)/glojure/deps.clj
	mkdir -p $(dir $@)
	$(PERL-CMD) -0pe \
	  's/\s*\[glojure\.deps\.host :as host\]//' \
	  $(GLOJURE-STDLIB-DIR)/glojure/deps.clj | \
	  $(PERL-CMD) -pe 's/\bhost\//glojure.deps.host\//g' > $@

$(TOOLS-CLI-JAR):
	$(call need-curl)
	mkdir -p $(dir $@)
	$(CURL) -f $(TOOLS-CLI-URL) > $@

$(GLOJURE-TOOLS-CLI-CLJC): \
  $(TOOLS-CLI-JAR) $(ROOT)/common/glojure.mk $(PERL)
	mkdir -p $(dir $@)
	unzip -p $< clojure/tools/cli.cljc > $@
	$(PERL-CMD) -0pi -e \
	    's/\(ns\s+\^\{.*?\}\s+clojure\.tools\.cli/(ns clojure.tools.cli/s' \
	    $@

$(GLOJURE-TOOLS-CLI-SRC): \
  $(GLOJURE-TOOLS-CLI-CLJC) $(GLOJURE-SRC-PREPARE) $(YS)
	$(YS) $(GLOJURE-SRC-PREPARE) $< $@

$(GLOJURE-PREPARED-STAMP): \
  $(GLOJURE-SRCS) $(GO-YAML-GENERATED-STAMP)
	touch $@

prepare-glojure: $(GLOJURE-PREPARED-STAMP)
