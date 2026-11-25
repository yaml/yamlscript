CORE-DIR := $(ROOT)/core
CORE-DIR-MAKE := $(ROOT-MAKE)/core
CORE-JAR := $(CORE-DIR-MAKE)/target/core-$(CORE_VERSION)-standalone.jar
CORE-DEPS := $(shell find $(CORE-DIR)/src \
  \( -name '*.clj' -o -name '*.cljc' \))
CORE-DEPS := $(CORE-DEPS:$(ROOT)/%=$(ROOT-MAKE)/%)

CORE-INSTALLED := \
  $(MAVEN-REPOSITORY)/yamlscript/core/$(CORE_VERSION)
CORE-INSTALLED := \
  $(CORE-INSTALLED)/core-$(CORE_VERSION).jar
