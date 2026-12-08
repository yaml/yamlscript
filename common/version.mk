# The released `ys` that runs the internal tasks (see `make bump`). This has
# to be a published release, so `make bump` moves it to the version being
# replaced, the newest release there is when the next release is prepared.
YAMLSCRIPT-VERSION := 0.3.9

DATA-JSON-VERSION := 2.4.0
MUSL-VERSION ?= 1.2.4
ZLIB-VERSION := 1.2.13
