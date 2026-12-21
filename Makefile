# A release or version bump works on the track of its new version
# (v=... or YS_RELEASE_VERSION_NEW): api=0 for 0.x.y, api=1 for 1.x.y
# and the 1.0.0 alphas. An explicit api= must agree with it.
RELEASE-VERSION := $(or $v,$(YS_RELEASE_VERSION_NEW))
ifneq (,$(findstring .,$(RELEASE-VERSION)))
RELEASE-API := $(firstword $(subst ., ,$(RELEASE-VERSION)))
ifeq (,$(api))
api := $(RELEASE-API)
else ifneq ($(api),$(RELEASE-API))
$(error api=$(api) does not match the major version of $(RELEASE-VERSION))
endif
endif

include common/base.mk
include $(COMMON)/vars-cli.mk
include $(COMMON)/vars-libys.mk
include $(COMMON)/java.mk
include $(COMMON)/docker.mk

include $(MAKES)/gh.mk
include $(MAKES)/perl.mk
include $(MAKES)/wasmtime.mk
include $(COMMON)/speed-diff.mk
ifdef CROSS_CC_TARGET
include $(MAKES)/zig.mk
export CC := $(ZIG) cc -target $(CROSS_CC_TARGET)
endif
# Languages whose release credential helpers may use CLI authentication.
# These are only installed by explicit helper targets, not by every
# secrets-update run.
SECRETS-LANGS := raku
SHELL-LANGS += $(SECRETS-LANGS)
include $(SHELL-LANGS:%=$(MAKES)/%.mk)
include $(MAKES)/shell.mk

FEZ := $(RAKU-SITE-BIN)/fez
SECRETS-TOOLS := $(FEZ)

BINDINGS := \
    ada \
    clojure \
    common-lisp \
    crystal \
    csharp \
    d \
    dart \
    delphi \
    dyalog \
    elixir \
    erlang \
    fsharp \
    fortran \
    go \
    haskell \
    java \
    julia \
    kotlin \
    lua \
    moonbit \
    nim \
    nodejs \
    perl \
    perl-alien \
    php \
    powershell \
    prolog \
    python \
    r \
    raku \
    ruby \
    rust \
    scala \
    swift \
    v0 \
    v1 \
    zig \

RELEASE-BINDING-LANGS := \
    ada \
    clojure \
    crystal \
    csharp \
    d \
    dart \
    delphi \
    dyalog \
    elixir \
    erlang \
    fsharp \
    fortran \
    go \
    haskell \
    java \
    julia \
    kotlin \
    lua \
    moonbit \
    nim \
    nodejs \
    perl \
    php \
    powershell \
    python \
    r \
    raku \
    ruby \
    rust \
    scala \
    swift \
    zig \

DIRS := \
    core \
    libys \
    $(BINDINGS) \
    cli \

BUILD-DIRS := \
    libys \
    ada \
    d \
    dart \
    delphi \
    dyalog \
    elixir \
    erlang \
    fsharp \
    fortran \
    go \
    haskell \
    kotlin \
    moonbit \
    nim \
    nodejs \
    powershell \
    prolog \
    python \
    r \
    ruby \
    rust \
    common-lisp \
    scala \
    swift \
    zig \
    cli \

INSTALL-DIRS := \
    libys \
    cli \

BUILD := $(BUILD-DIRS:%=build-%)
BUILD-DOC := $(BINDINGS:%=build-doc-%)
INSTALL := $(INSTALL-DIRS:%=install-%)
TEST := $(DIRS:%=test-%) test-www
TEST-BINDINGS := $(BINDINGS:%=test-%)
PUBLISH := $(DIRS:%=publish-%)
CLEAN := $(DIRS:%=clean-%)
REALCLEAN := $(DIRS:%=realclean-%)
DISTCLEAN := $(DIRS:%=distclean-%)

# The bindings are released from the v0 track until 1.0.0 (see
# .version.ys) and load the libys of their own version, so their tests
# only make sense in a build of that track:
BINDINGS-API-VERSION := 0
ifneq ($(BINDINGS-API-VERSION),$(YS_API_VERSION))
TEST := $(filter-out $(TEST-BINDINGS),$(TEST))
TEST-BINDINGS :=
endif
ifdef YS_RELEASE_SKIP_HASKELL_TESTS
TEST := $(filter-out test-haskell,$(TEST))
TEST-BINDINGS := $(filter-out test-haskell,$(TEST-BINDINGS))
endif
ifdef YS_RELEASE_SKIP_CORE_TESTS
TEST := $(filter-out test-core,$(TEST))
endif
ifdef YS_RELEASE_SKIP_LIBYS_TESTS
TEST := $(filter-out test-libys,$(TEST))
endif
ifneq (,$(YS_RELEASE_BINDINGS))
TEST := $(filter $(YS_RELEASE_BINDINGS:%=test-%),$(TEST))
TEST-BINDINGS := $(filter $(YS_RELEASE_BINDINGS:%=test-%),$(TEST-BINDINGS))
endif
ifneq (,$(YS_RELEASE_BINDINGS_SKIP))
TEST := $(filter-out $(YS_RELEASE_BINDINGS_SKIP:%=test-%),$(TEST))
TEST-BINDINGS := \
    $(filter-out $(YS_RELEASE_BINDINGS_SKIP:%=test-%),$(TEST-BINDINGS))
endif
# The dyalog binding tests need docker and the linux/amd64 only
# dyalog/dyalog image:
ifneq (linux-int64,$(OS-ARCH))
TEST := $(filter-out test-dyalog,$(TEST))
TEST-BINDINGS := $(filter-out test-dyalog,$(TEST-BINDINGS))
endif

# Ensure these reach child processes (e.g. util/release-yamlscript)
# even when set as make command line variables:
export YS_RELEASE_BINDINGS
export YS_RELEASE_BINDINGS_SKIP

export HEAD := $(shell git rev-parse HEAD)

LYS-JAR-RELEASE := libys-$(YS_VERSION)-standalone.jar
YS-JAR-RELEASE := yamlscript.cli-$(YS_VERSION)-standalone.jar
# The lein jars are built under the v0 version (CORE_VERSION) and
# released under the track's version:
LYS-JAR-PATH := libys/target/libys-$(CORE_VERSION)-standalone.jar
YS-JAR-PATH := \
    cli/target/uberjar/yamlscript.cli-$(CORE_VERSION)-SNAPSHOT-standalone.jar

# The m2 jars bundled into the ys release package so that `make install`
# can place them in the user's ~/.m2 for java free `ys -c --deps=+bb`:
MAKES-M2 := .cache/.local/home/.m2/repository
RELEASE-M2 := $(or $(RELEASE_M2_SOURCE),$(MAKES-M2))
YS-NS := ys.v$(YS_API_VERSION)
YS-M2-DIR := $(RELEASE-M2)/org/yamlscript/$(YS-NS)/$(YS_VERSION)
DATA-JSON-M2-DIR := \
    $(RELEASE-M2)/org/clojure/data.json/$(DATA-JSON-VERSION)

YS-RELEASE := $(RELEASE-YS-NAME).$(RELEASE-EXT)
LYS-RELEASE := $(RELEASE-LYS-NAME).$(RELEASE-EXT)

JAR-ASSETS := \
    $(LYS-JAR-RELEASE) \
    $(YS-JAR-RELEASE) \

# The Makefile in a release tarball is common/install.mk with the
# track's versions pinned at the top:
define install-mk
( \
  echo 'YAMLSCRIPT_VERSION := $(YS_VERSION)'; \
  echo 'YS_API_VERSION := $(YS_API_VERSION)'; \
  cat common/install.mk; \
) > $</Makefile
endef

RELEASE-JAR-DIR := release-jars

ifndef JAR_ONLY
RELEASE-ASSETS := \
    $(LYS-RELEASE) \
    $(YS-RELEASE)
endif

RELEASE-ASSETS += \
    $(JAR-ASSETS) \

RELEASE-LOG := release-$v.log
RELEASE-SECRETS := $(wildcard $(HOME)/.yamlscript-secrets.yaml)
RELEASE-AUTH := \
    $(strip $(GH_TOKEN)$(GITHUB_TOKEN)$(RELEASE-SECRETS))

ifdef PREFIX
override PREFIX := $(abspath $(PREFIX))
endif

ifdef a
export YS_RELEASE_ALLOW_BRANCH := 1
endif
ifdef d
export YS_RELEASE_DRYRUN := 1
endif
ifdef l
export YS_RELEASE_LAST_STEP := $l
endif
ifdef v
export YS_RELEASE_VERSION_NEW := $v
endif
ifdef o
export YS_OLD_TAG := $o
export YS_RELEASE_VERSION_OLD := $o
endif

default::

env::
	@env | sort | less -FRX

chown::
	sudo chown -R $(USER):$(USER) .

ys-files:
	@( \
	  find . -name '*.ys' | cut -c3-; \
	  ag -asl --hidden '^#!/usr/bin/env ys-(0|1a?)$$' .; \
	) | grep -Ev '(^note/)' | \
	LC_ALL=C sort | uniq

# Regenerate the Codex AI skill from the canonical Claude skill.
ai-skill-generator: $(YS)
	cd ai && $(YS) bin/gen.ys

nrepl nrepl-stop nrepl+:
	$(MAKE) -C core $@

$(BUILD):
build:: $(BUILD)
build-%: %
	$(MAKE) -C $< build

# Per track builds: make build-cli-1 is make build-cli api=1.
TRACKS := 0 1
$(TRACKS:%=build-cli-%): build-cli-%:
	$(MAKE) build-cli api=$*
$(TRACKS:%=build-libys-%): build-libys-%:
	$(MAKE) build-libys api=$*

force:

$(BUILD-DOC):
build-doc: force $(BUILD-DOC)
	@:
build-doc-%: %
	$(MAKE) -C $< build-doc

$(INSTALL):
install: $(INSTALL)
install-%: % build-%
	-$(MAKE) -C $< install PREFIX=$(PREFIX)

$(TEST):
test:
	$(TIME) $(MAKE) test-all
test-all: $(TEST) test-release-resume
	@echo
	@echo 'ALL TESTS PASSED!'
test-core:
	@echo
	@echo "=== Testing 'core' ==="
	@echo
	$(TIME) $(MAKE) -C core test v=$v
test-cli:
	@echo
	@echo "=== Testing the ys CLI ==="
	@echo
	$(TIME) $(MAKE) -C cli test v=$v GRAALVM-O=b
test-ysj:
	@echo
	@echo "=== Testing the ys CLI with 'util/ysj' ==="
	@echo
	$(TIME) $(MAKE) -C cli test-ysj v=$v
test-%: %
	@echo
	@echo "=== Testing '$<' ==="
	@echo
	$(TIME) $(MAKE) -C $< test v=$v GRAALVM-O=b
test-unit:
	$(TIME) $(MAKE) -C core test v=$v
	$(TIME) $(MAKE) -C cli test v=$v
test-bindings: $(TEST-BINDINGS)

serve: serve-www

serve-www:
	$(MAKE) -C www serve

publish-www:
	$(MAKE) -C www publish

RELEASE-BINDINGS := $(RELEASE-BINDING-LANGS:%=release-%)
RELEASE-CHECK-BINDINGS := $(RELEASE-BINDING-LANGS)

release-binding-version-check:
ifndef v
	$(error Binding release targets require v=VERSION)
endif

$(RELEASE-BINDINGS): release-binding-version-check $(GH)
	$(MAKE) -C $(@:release-%=%) release

# Use a=1 to release from any branch and d=1 to preview release actions.
ifneq (,$(or $s,$(YS_RELEASE_ID),$(YS_RELEASE_NO_CHECK)))
release: _release-yamlscript
else ifdef d
release: release-check _release-yamlscript
else
release: release-check realclean release-pull _release-yamlscript
endif

release-check:
ifndef YS_RELEASE_NO_CHECK
ifneq (main,$(shell git rev-parse --abbrev-ref HEAD))
ifndef YS_RELEASE_ALLOW_BRANCH
	$(error Must be on branch 'main' to release)
endif
endif
ifndef d
ifeq (,$(RELEASE-AUTH))
	$(error YS release requires GH_TOKEN or $(SECRETS) file)
endif
endif
endif
ifndef d
ifndef RELEASE-ID
ifndef YS_RELEASE_VERSION_OLD
	$(error 'make release' needs the 'o' variable set to the old version)
endif
ifndef YS_RELEASE_VERSION_NEW
	$(error 'make release' needs the 'v' variable set to the new version)
endif
endif
endif

release-pull:
ifndef d
	( \
	  set -ex; \
	  git pull --rebase; \
	  if [[ $$(git rev-parse HEAD) != $$HEAD ]]; then \
	    echo "Pulled new changes. Please re-run 'make release'."; \
	    exit 1; \
	  fi \
	)
endif

ifdef IS-LINUX
ifdef IS-INTEL
docker-build := YS_BUILD_IN_DOCKER=1
endif
endif

_release-yamlscript: $(YS) $(GH)
	($(TIME) $(docker-build) \
	  ys $(ROOT)/util/release-yamlscript release $o $v $s) 2>&1 | \
	  tee -a $(RELEASE-LOG)

release-assets: $(RELEASE-ASSETS)
	release-assets $^

release-build: release-build-cli release-build-libys

release-build-cli: $(YS-RELEASE)

release-build-libys: $(if $(CROSS_CC_TARGET),$(ZIG)) $(LYS-RELEASE)

release-stage-jars: release-build-cli jars
	$(RM) -r $(RELEASE-JAR-DIR)
	mkdir -p $(RELEASE-JAR-DIR)/m2/repository/org/yamlscript/$(YS-NS) \
	  $(RELEASE-JAR-DIR)/m2/repository/org/clojure/data.json
	cp -p $(JAR-ASSETS) $(RELEASE-JAR-DIR)/
	cp -pR $(YS-M2-DIR) \
	  $(RELEASE-JAR-DIR)/m2/repository/org/yamlscript/$(YS-NS)/
	cp -pR $(DATA-JSON-M2-DIR) \
	  $(RELEASE-JAR-DIR)/m2/repository/org/clojure/data.json/

release-target-info:
	@printf '%s\n' \
	  'gloat-platform=$(GLOAT_PLATFORM)' \
	  'release-platform=$(RELEASE_PLATFORM)' \
	  'target-os=$(TARGET-OS)' \
	  'cross=$(GLOAT-CROSS)' \
	  'cc=$(CC)' \
	  'cli=$(CLI-BIN)' \
	  'libys=$(LIBYS-SO-ENGINE)' \
	  'archive=$(RELEASE-EXT)'

release-targets-dry-run:
	$(MAKE) --dry-run release-target-info RELEASE_PLATFORM=linux-x64
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=linux/arm64 \
	  RELEASE_PLATFORM=linux-aarch64 \
	  CROSS_CC_TARGET=aarch64-linux-gnu.2.31
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=windows/amd64 \
	  RELEASE_PLATFORM=windows-x64 CROSS_CC_TARGET=x86_64-windows-gnu
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=freebsd/amd64 \
	  RELEASE_PLATFORM=freebsd-x64 CROSS_CC_TARGET=x86_64-freebsd
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=windows/arm64 \
	  RELEASE_PLATFORM=windows-arm64 CROSS_CC_TARGET=aarch64-windows-gnu
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=wasip1/wasm \
	  RELEASE_PLATFORM=wasm-p1
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=darwin/arm64 \
	  RELEASE_PLATFORM=macos-arm64 CC='clang -arch arm64'
	$(MAKE) --dry-run release-target-info GLOAT_PLATFORM=darwin/amd64 \
	  RELEASE_PLATFORM=macos-x64 CC='clang -arch x86_64'

#------------------------------------------------------------------------------
# Interactive Release Workflow - Individual Step Targets
#------------------------------------------------------------------------------

# Show all release steps
release-list: $(YS)
	$(YS) $(ROOT)/util/release-yamlscript list

# Step 1: Sanity checks
release-sanity-check: $(YS)
ifndef o
	$(error 'make release-sanity-check' requires o=OLD_VERSION v=NEW_VERSION)
endif
ifndef v
	$(error 'make release-sanity-check' requires o=OLD_VERSION v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript sanity-check $(o) $(v)

# Step 2: Credential updates
release-secrets-update: $(YS) $(GH) $(SECRETS-TOOLS)
	$(YS) $(ROOT)/util/release-yamlscript secrets-update

# Step 3: Credential status
release-secrets-list: $(YS)
	$(YS) $(ROOT)/util/release-yamlscript secrets-list

# Step 4: Publish credentials
release-secrets-publish: $(YS) $(GH)
	$(YS) $(ROOT)/util/release-yamlscript secrets-publish

# Step 5: Version bump
release-version-bump: $(YS)
	$(YS) $(ROOT)/util/release-yamlscript version-bump

# Step 6: Changelog
release-changelog: $(YS)
ifndef o
	$(error 'make release-changelog' requires o=OLD_VERSION v=NEW_VERSION)
endif
ifndef v
	$(error 'make release-changelog' requires o=OLD_VERSION v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript changelog $(o) $(v)

# Step 4 (legacy): Test (kept for backwards compatibility)
release-test:
	@echo "Note: Tests now run automatically in GitHub Actions"
	@echo "Use 'gh workflow run test-all.yaml' to trigger manually"

# The t= platform list accepts spaces or commas:
#   t='macos linux'  or  t=macos,linux
#   t=aarch64
comma := ,

# Build and test only the platforms in t= (default: all four),
# skipping the release and publish jobs. Example:
#   make release-tests t='linux aarch64'
release-tests: t ?= linux aarch64 macos windows
release-tests: v ?= $(YS_VERSION)
release-tests: $(GH)
	@set -e; \
	  branch=$$(git branch --show-current); \
	  git push origin HEAD:$$branch; \
	  gh workflow run release.yaml \
	    --repo yaml/yamlscript --ref $$branch -f version=$(v) \
	    -f tests_only='$(subst $(comma), ,$(t))'; \
	  sleep 5; \
	  run_id=$$(gh run list --workflow=release.yaml \
	    --repo yaml/yamlscript --branch $$branch --limit=1 \
	    --json databaseId --jq '.[0].databaseId'); \
	  mkdir -p .cache; \
	  printf '%s\n' "$$run_id" > .cache/release-tests-run-id; \
	  gh run watch $$run_id --repo yaml/yamlscript \
	    --exit-status --interval=10

# Rerun tests for the platforms in t= using build artifacts from a
# prior run (r=RUN_ID, default: the last release-tests run). Example:
#   make release-tests-retry v=0.2.0 t=macos r=12345678
release-tests-retry: t ?= linux aarch64 macos windows
release-tests-retry: v ?= $(YS_VERSION)
release-tests-retry: $(GH)
	@set -e; \
	  branch=$$(git branch --show-current); \
	  artifact_run_id='$(r)'; \
	  if [[ -z "$$artifact_run_id" && \
	        -f .cache/release-tests-run-id ]]; then \
	    artifact_run_id=$$(cat .cache/release-tests-run-id); \
	  fi; \
	  if [[ -z "$$artifact_run_id" ]]; then \
	    artifact_run_id=$$(gh run list --workflow=release.yaml \
	      --repo yaml/yamlscript --branch $$branch --limit=1 \
	      --json databaseId --jq '.[0].databaseId'); \
	  fi; \
	  test -n "$$artifact_run_id"; \
	  gh run view $$artifact_run_id --repo yaml/yamlscript \
	    --json databaseId --jq .databaseId > /dev/null || { \
	    echo "ERROR: run id '$$artifact_run_id' not found"; exit 1; }; \
	  echo "Using build artifacts from run $$artifact_run_id"; \
	  git push origin HEAD:$$branch; \
	  gh workflow run release.yaml \
	    --repo yaml/yamlscript --ref $$branch -f version=$(v) \
	    -f tests_only='$(subst $(comma), ,$(t))' \
	    -f test_artifacts_run_id=$$artifact_run_id; \
	  sleep 5; \
	  run_id=$$(gh run list --workflow=release.yaml \
	    --repo yaml/yamlscript --branch $$branch --limit=1 \
	    --json databaseId --jq '.[0].databaseId'); \
	  gh run watch $$run_id --repo yaml/yamlscript \
	    --exit-status --interval=10

# Step 7: Binding changelogs
release-binding-changelogs: $(YS)
	$(YS) $(ROOT)/util/release-yamlscript binding-changelogs

# Step 8: Commit
release-commit: $(YS)
ifndef v
	$(error 'make release-commit' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript commit $(v)

# Step 9: Tag
release-tag: $(YS)
ifndef v
	$(error 'make release-tag' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript tag $(v)

# Step 10: Push
release-push: $(YS)
ifndef v
	$(error 'make release-push' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript push $(v)

# Step 11: Trigger GitHub Actions
release-build-github: $(YS)
ifndef v
	$(error 'make release-build-github' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript build-github $(v)

# Retry a failed release by deleting its GitHub release, moving the existing
# tag to HEAD, and redispatching the GitHub release workflow.
release-retry: $(YS) $(GH)
ifndef v
	$(error 'make release-retry' requires v=NEW_VERSION)
endif
	@if gh release view $(v) --repo yaml/yamlscript >/dev/null 2>&1; then \
	  echo "Deleting existing GitHub release $(v)"; \
	  gh release delete $(v) --repo yaml/yamlscript --yes; \
	fi
	git push origin HEAD:$$(git branch --show-current)
	git tag -f $(v) HEAD
	git push -f origin $(v)
	$(MAKE) release-build-github v=$(v)

# Rerun failed jobs and their downstream jobs in an existing release run.
# A rerun keeps the workflow file of the original run, so a fix to
# release.yaml needs a fresh run: use release-retry instead.
# Successful build jobs keep their artifacts, while the version tag moves to
# HEAD so the rerun test and publish jobs check out the fixes. Example:
#   make release-rerun v=0.3.0 r=12345678
release-rerun: $(GH)
ifndef v
	$(error 'make release-rerun' requires v=NEW_VERSION)
endif
	@set -e; \
	  branch=$$(git branch --show-current); \
	  run_id='$(r)'; \
	  if [[ -z "$$run_id" ]]; then \
	    run_id=$$(gh run list --workflow=release.yaml \
	      --repo yaml/yamlscript --branch $$branch --limit=1 \
	      --json databaseId --jq '.[0].databaseId'); \
	  fi; \
	  test -n "$$run_id"; \
	  gh run view $$run_id --repo yaml/yamlscript \
	    --json databaseId --jq .databaseId > /dev/null || { \
	    echo "ERROR: run id '$$run_id' not found"; exit 1; }; \
	  git push --force-with-lease origin HEAD:$$branch; \
	  git tag -f $(v) HEAD; \
	  git push -f origin $(v); \
	  echo "Rerunning failed jobs of run $$run_id"; \
	  gh run rerun $$run_id --failed --repo yaml/yamlscript; \
	  gh run watch $$run_id --repo yaml/yamlscript \
	    --exit-status --interval=10

# Resume a release with build artifacts from r=RUN_ID. Reuse successful
# checks from rt=RUN_ID when supplied, and rerun any missing checks before
# automatically continuing publication. Use the
# release-resume-untested target to skip platform test requirements.
# Example: make release-resume v=0.3.7 r=41377415509
# Successful binary builds and Python wheels are not rebuilt.
release-resume-untested: skip_release_tests := true
release-resume-untested: release-resume

release-resume: $(GH) $(PERL)
ifndef v
	$(error 'make release-resume' requires v=NEW_VERSION)
endif
ifndef r
	$(error 'make release-resume' requires r=ARTIFACT_RUN_ID)
endif
	@set -e; \
	  branch=$$(git branch --show-current); \
	  test -n "$$branch"; \
	  if [[ -n $$(git status --porcelain) ]]; then \
	    echo 'ERROR: commit changes before resuming the release'; exit 1; \
	  fi; \
	  skip=$(if $(filter true,$(skip_release_tests)),true,false); \
	  validation_run='$(rt)'; \
	  pending=$$($(PERL) $(ROOT)/util/release-resume \
	    platforms '$(v)' '$(r)' "$$validation_run" "$$skip"); \
	  platforms=$$($(PERL) $(ROOT)/util/release-resume \
	    retry-platforms '$(v)' '$(r)' "$$validation_run" "$$skip"); \
	  wheels=$$($(PERL) $(ROOT)/util/release-resume \
	    wheels '$(v)' '$(r)' "$$validation_run" "$$skip"); \
	  git push --force-with-lease origin HEAD:"$$branch"; \
	  git tag -f $(v) HEAD; \
	  git push -f origin $(v); \
	  if [[ -n "$$pending" ]]; then \
	    echo "Validating existing artifacts: $$platforms"; \
	    gh workflow run release.yaml \
	      --repo yaml/yamlscript --ref "$$branch" -f version=$(v) \
	      -f test_artifacts_run_id=$(r) -f tests_only="$$platforms" \
	      -f python_wheels_run_id="$$wheels"; \
	    sleep 5; \
	    validation_run=$$(gh run list --workflow=release.yaml \
	      --repo yaml/yamlscript --branch "$$branch" --limit=1 \
	      --json databaseId --jq '.[0].databaseId'); \
	    test -n "$$validation_run"; \
	    test "$$validation_run" != '$(r)'; \
	    mkdir -p .cache; \
	    printf '%s\n' "$$validation_run" > \
	      .cache/release-resume-tests-run-id; \
	    gh run watch "$$validation_run" --repo yaml/yamlscript \
	      --exit-status --interval=10; \
	  fi; \
	  validation_run=$${validation_run:-$(r)}; \
	  $(PERL) $(ROOT)/util/release-resume verify \
	    '$(v)' '$(r)' "$$validation_run" "$$skip"; \
	  echo 'Checks passed; continuing release publication'; \
	  gh workflow run release.yaml \
	    --repo yaml/yamlscript --ref "$$branch" -f version=$(v) \
	    -f test_artifacts_run_id=$(r) \
	    -f release_tests_run_id="$$validation_run" \
	    -f skip_release_tests="$$skip"; \
	  sleep 5; \
	  run_id=$$(gh run list --workflow=release.yaml \
	    --repo yaml/yamlscript --branch "$$branch" --limit=1 \
	    --json databaseId --jq '.[0].databaseId'); \
	  gh run watch "$$run_id" --repo yaml/yamlscript \
	    --exit-status --interval=10

test-release-resume: $(PERL)
	$(PERL) test/release-resume.t

# Step 12: Release bindings
release-bindings: $(if $(YS_RELEASE_CI),,$(YS))
ifndef v
	$(error 'make release-bindings' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/release-yamlscript bindings $(v)

release-check-binding:
ifndef b
	$(error 'make release-check-binding' requires b=BINDING)
endif
ifndef v
	$(error 'make release-check-binding' requires v=VERSION)
endif
	@util/release-binding-published $(b) $(v) || true

release-check-bindings:
ifndef v
	$(error 'make release-check-bindings' requires v=VERSION)
endif
	@for binding in $(RELEASE-CHECK-BINDINGS); do \
	  status=0; \
	  timeout 10 util/release-binding-published $$binding $(v) || \
	    status=$$?; \
	  if [[ $$status -eq 124 ]]; then \
	    echo "Timed out: $$binding $(v)"; \
	  fi; \
	done

# Step 13: Publish Homebrew tap
release-homebrew: $(if $(YS_RELEASE_CI),,$(YS))
ifndef v
	$(error 'make release-homebrew' requires v=NEW_VERSION)
endif
	$(YS) $(ROOT)/util/brew-update $(v)

# Step 14: Publish website
release-website: $(YS)
	$(YS) $(ROOT)/util/release-yamlscript website

release-publish-bindings: $(GH)
ifndef v
	$(error 'make release-publish-bindings' requires v=NEW_VERSION)
endif
	@set -e; \
	  branch=$$(git branch --show-current); \
	  git push origin HEAD:$$branch; \
	  gh workflow run release.yaml \
	    --repo yaml/yamlscript --ref $$branch -f version=$(v) \
	    -f publish_bindings_only=true \
	    -f bindings='$(YS_RELEASE_BINDINGS)' \
	    -f bindings_skip='$(YS_RELEASE_BINDINGS_SKIP)'; \
	  sleep 5; \
	  run_id=$$(gh run list --workflow=release.yaml \
	    --repo yaml/yamlscript --branch $$branch --limit=1 \
	    --json databaseId --jq '.[0].databaseId'); \
	  gh run watch $$run_id --repo yaml/yamlscript \
	    --exit-status --interval=10

publish-python-wheels: $(GH)
ifndef v
	$(error 'make publish-python-wheels' requires v=VERSION)
endif
	rm -fr python/dist
	mkdir -p python/dist/release-assets
	gh release download $(v) \
	  --repo yaml/yamlscript \
	  --pattern 'libys-$(v)-*.tar.xz' \
	  --pattern 'libys-$(v)-*.zip' \
	  --dir python/dist/release-assets
	$(MAKE) -C python wheels-from-release v=$(v)
	$(MAKE) -C python publish-wheels

#------------------------------------------------------------------------------
# Release Credentials Management
#------------------------------------------------------------------------------

# Install Fez locally for manual Raku credential refresh when needed.
$(FEZ): $(RAKU)
	zef install fez
	touch $@

# Refresh due publishing credentials (or a forced list like
# SECRETS=npm,clojars)
secrets-update: $(YS) $(GH)
	$(YS) $(ROOT)/util/yamlscript-secrets --update=$(or $(SECRETS),all)

# List credential status: present (masked) and rotation due date
secrets-list: $(YS)
	$(YS) $(ROOT)/util/yamlscript-secrets --list

# Publish all stored credentials as GitHub repo secrets
secrets-publish: $(YS) $(GH)
	$(YS) $(ROOT)/util/yamlscript-secrets --publish

# Prepare a release: refresh credentials, bump versions, and update
# changelogs. Usage: make release-prep o=OLD v=NEW
release-prep: $(YS) $(GH)
ifndef o
	$(error 'make release-prep' requires o=OLD_VERSION v=NEW_VERSION)
endif
ifndef v
	$(error 'make release-prep' requires o=OLD_VERSION v=NEW_VERSION)
endif
	$(MAKE) secrets-update
	$(MAKE) secrets-list
	$(MAKE) secrets-publish
	$(MAKE) release-version-bump
	$(MAKE) release-changelog o=$(o) v=$(v)
	$(MAKE) release-binding-changelogs

#------------------------------------------------------------------------------

jars: $(JAR-ASSETS)

$(YS-RELEASE): \
  $(RELEASE-YS-NAME) \
  build-cli \
  common/install.mk
	$(RM) -r $<
	mkdir -p $<
	cp -p $(CLI-BIN:%=cli/%) $</
ifeq (,$(findstring wasm,$(RELEASE_PLATFORM)))
ifneq (,$(findstring windows,$(RELEASE_PLATFORM)))
	cp -p $(CLI-BIN:%=cli/%) $</ys-$(YS_API_VERSION).exe
	cp -p $(CLI-BIN:%=cli/%) $</ys.exe
else
	ln -fs $(notdir $(CLI-BIN)) $</ys-$(YS_API_VERSION)
	ln -fs $(notdir $(CLI-BIN)) $</ys
endif
else
	cp -p $(CLI-BIN:%=cli/%) $</ys.wasm
endif
	$(install-mk)
ifeq (,$(findstring windows,$(RELEASE_PLATFORM)))
ifeq (,$(findstring wasm,$(RELEASE_PLATFORM)))
ifndef RELEASE_M2_SOURCE
	$(MAKE) -C v$(YS_API_VERSION) install YS=$(abspath cli/$(CLI-BIN))
endif
	mkdir -p $</m2/repository/org/yamlscript/$(YS-NS) \
	  $</m2/repository/org/clojure/data.json
	cp -pR $(YS-M2-DIR) $</m2/repository/org/yamlscript/$(YS-NS)/
	cp -pR $(DATA-JSON-M2-DIR) $</m2/repository/org/clojure/data.json/
endif
endif
ifneq (,$(findstring windows,$(RELEASE_PLATFORM)))
	$(TIME) zip -r $@ $<
else
ifeq (true,$(IS-MACOS))
	$(TIME) tar -J -cf $@ $<
else
	$(TIME) tar -I'xz -0' -cf $@ $<
endif
endif

$(LYS-RELEASE): \
  $(RELEASE-LYS-NAME) \
  build-libys \
  common/install.mk
	$(RM) -r $<
	mkdir -p $<
	cp -p $(LIBYS-SO-ENGINE) $</
ifneq (,$(findstring windows,$(RELEASE_PLATFORM)))
	cp -p $(LIBYS-SO-ENGINE) $</libys.$(SO)
else
	ln -fs $(notdir $(LIBYS-SO-ENGINE)) $</libys.$(SO)
	ln -fs $(notdir $(LIBYS-SO-ENGINE)) $</libys.$(SO).$(YS_API_VERSION)
	ln -fs $(notdir $(LIBYS-SO-ENGINE)) \
	  $</libys.$(SO).$(YAMLSCRIPT_VERSION)
endif
	cp -pPR libys/lib/*.h $</
ifneq (,$(findstring windows,$(RELEASE_PLATFORM)))
	cp -p $(LIBYS-API-HEADER) $</libys.h
endif
	$(install-mk)
ifneq (,$(findstring windows,$(RELEASE_PLATFORM)))
	$(TIME) zip -r $@ $<
else
ifeq (true,$(IS-MACOS))
	$(TIME) tar -J -cf $@ $<
else
	$(TIME) tar -I'xz -0' -cf $@ $<
endif
endif

$(RELEASE-YS-NAME): build-cli

$(RELEASE-LYS-NAME): build-libys

$(LYS-JAR-RELEASE): $(LYS-JAR-PATH)
	cp $< $@

$(YS-JAR-RELEASE): $(YS-JAR-PATH)
	cp $< $@

$(LYS-JAR-PATH):
	$(MAKE) -C libys jar

$(YS-JAR-PATH):
	$(MAKE) -C cli jar

delete-tag:
	-git tag --delete $(YS_VERSION)
	-git push --delete origin $(YS_VERSION)

bump: $(YS)
	$< $(ROOT)/util/version-bump

# A clean target recurses into each directory once, with the deepest
# clean level of this run. realclean and distclean set a flag that their
# clean-% prerequisites inherit, so make distclean does not run clean,
# realclean and distclean in every directory.
CLEAN-LEVEL = $(or $(DISTCLEAN-RUN),$(REALCLEAN-RUN),clean)

$(CLEAN):
clean:: $(CLEAN)
	$(RM) -r $(MAVEN-REPOSITORY)/yamlscript
	$(RM) -r $(MAVEN-REPOSITORY)/org/yamlscript
	$(RM) -r libys/lib cli/bin
	$(RM) -r libys-0* ys-0*
	$(RM) -r yamlscript.cli-*.jar
	$(RM) -r sample/advent/hearsay-rust/target/
	$(RM) -r homebrew-yamlscript
	$(RM) .swift-version CLAUDE.md
	$(RM) NO-NAME release*.log release-changes.txt release-id.txt
clean-%: %
	$(MAKE) -C $< $(CLEAN-LEVEL)

ifdef d
realclean::
else
$(REALCLEAN):
realclean:: REALCLEAN-RUN := realclean
realclean::
	$(MAKE) -C www $(CLEAN-LEVEL)
	$(RM) $(DOCKER-FILE)
realclean-%: %
	$(MAKE) -C $< realclean
endif

$(DISTCLEAN):
distclean:: DISTCLEAN-RUN := distclean
distclean::
	$(RM) -r bin/ lib/ website/
	$(RM) -r .calva/ .clj-kondo/.cache .lsp/
	$(RM) .ys-tui.yaml
	$(RM) -r $(ROOT)/.cache/
distclean-%: %
	$(MAKE) -C $< distclean

sysclean:: realclean
	$(RM) -r $(ROOT)/.cache/
	$(RM) -r $(ROOT)/.clj-kondo/.cache/
