include $(COMMON)/vars-libys.mk

test:: $(LIBYS-SO-FQNP)

$(LIBYS-SO-FQNP):
ifdef YS_RELEASE_USE_INSTALLED_LIBYS
	test -f $@
else
	$(MAKE) -C $(ROOT)/libys build
endif

build-doc:: $(YS)

clean::
	$(RM) *.tmp

# mdys is a ys-0 script. Run it under the ys that Makes provides: a v1
# release build only puts ys-1 on PATH.
ReadMe.md: $(COMMON)/readme.md $(wildcard doc/*.md) $(ROOT-MAKE)/util/mdys \
  $(YS)
	$(YS) $(ROOT-MAKE)/util/mdys $< > $@.tmp
	mv $@.tmp $@
