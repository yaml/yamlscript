#!/usr/bin/env ys-0

# The !ys-1 tags and the YS_USE_UNSTABLE_VERSION gate in the ys CLI. A v0 build
# (YS_API_VERSION=0) rejects the tags and a v1 build (YS_API_VERSION=1) runs
# them and gives untagged -e code the !ys-1 tag. The make test targets
# export YS_API_VERSION, and YS_USE_UNSTABLE_VERSION for an alpha track.

use ys::taptest: :all

API =: ENV.YS_API_VERSION || '0'

v0-tests =::
- name: A v0 build rejects the !ys-1 tag
  cmnd: "ys -e '!ys-1' -e 'say: 123'"
  what: err
  have: "'!ys-1' needs a v1 build of ys"

- name: 'A v0 build rejects the !ys-1: tag'
  cmnd: "ys -e '!ys-1:' -e 'foo: 123'"
  what: err
  have: "'!ys-1:' needs a v1 build of ys"

- name: A v0 build rejects a v1 shebang
  cmnd: |-
    bash -c 'printf "%s\n" "#!/usr/bin/env ys-1" "say: 123" | ys -'
  what: err
  have: "'!ys-1' needs a v1 build of ys"

- name: Untagged -e code is v0 code
  cmnd: "ys -T clj -e 'say: 123'"
  have: |
    (ns main (:require ys.v0))

- name: A v0 build rejects the v1 umbrella import
  cmnd: "ys -e 'use: v1'"
  what: err
  have: v1 is not supported by this ys

- name: A release build refuses a stale setting of its own major
  cmnd: "env YS_USE_UNSTABLE_VERSION=0.3.8-alpha.0 ys -e 'say: 123'"
  what: err
  have: is not an alpha release

- name: A release build ignores a setting for another major
  cmnd: "env YS_USE_UNSTABLE_VERSION=1.0.0-alpha.0 ys -e 'say: 123'"
  want: '123'

- name: A release build still prints its version with a stale setting
  cmnd: env YS_USE_UNSTABLE_VERSION=0.3.8-alpha.0 ys --version
  have: YS (YAMLScript)

- name: A release build still prints its help with a stale setting
  cmnd: env YS_USE_UNSTABLE_VERSION=0.3.8-alpha.0 ys --help
  have: ys - The YS Command Line Tool

- name: A bare ys prints its help with a stale setting
  cmnd: env YS_USE_UNSTABLE_VERSION=0.3.8-alpha.0 ys
  have: ys - The YS Command Line Tool

v1-tests =::
- name: An alpha build refuses to run without YS_USE_UNSTABLE_VERSION
  cmnd: "env -u YS_USE_UNSTABLE_VERSION ys -e 'say: 123'"
  what: err
  have: is an alpha release

- name: An alpha build refuses to run with the wrong YS_USE_UNSTABLE_VERSION
  cmnd: "env YS_USE_UNSTABLE_VERSION=0.0.0 ys -e 'say: 123'"
  what: err
  have: is an alpha release

- name: An alpha build prints its version without YS_USE_UNSTABLE_VERSION
  cmnd: env -u YS_USE_UNSTABLE_VERSION ys --version
  have: YS (YAMLScript)

- name: An alpha build prints its help without YS_USE_UNSTABLE_VERSION
  cmnd: env -u YS_USE_UNSTABLE_VERSION ys --help
  have: ys - The YS Command Line Tool

- name: A bare ys prints its help without YS_USE_UNSTABLE_VERSION
  cmnd: env -u YS_USE_UNSTABLE_VERSION ys
  have: ys - The YS Command Line Tool

- name: An alpha build runs with YS_USE_UNSTABLE_VERSION set to its version
  cmnd: "ys -e 'say: 123'"
  want: '123'

- name: A v1 build runs !ys-1 code
  cmnd: "ys -e '!ys-1' -e 'say: 123'"
  want: '123'

- name: 'A v1 build runs !ys-1: data'
  cmnd: "ys -Y -e '!ys-1:' -e 'foo:: 1 + 2'"
  want: 'foo: 3'

- name: A v1 build runs a v1 shebang
  cmnd: |-
    bash -c 'printf "%s\n" "#!/usr/bin/env ys-1" "say: 123" | ys -'
  want: '123'

- name: A v1 build still runs !ys-0 code
  cmnd: "ys -e '!ys-0' -e 'say: 123'"
  want: '123'

- name: Untagged -e code is v1 code
  cmnd: "ys -T clj -e 'say: 123'"
  have: |
    (ns main (:require ys.v1))

- name: Tagged -e code keeps its own major version
  cmnd: "ys -T clj -e '!ys-0' -e 'say: 123'"
  have: |
    (ns main (:require ys.v0))

- name: str is automatic under !ys-1
  cmnd: "ys -e '!ys-1' -e 'say: str/join(\", \", [1, 2])'"
  want: '1, 2'

- name: core is automatic under !ys-1
  cmnd: "ys -e '!ys-1' -e 'say: core/str(1, 2)'"
  want: '12'

- name: json needs a use under !ys-1
  cmnd: "ys -e '!ys-1' -e 'say: json/dump({})'"
  what: err
  have: 'Could not resolve symbol: json/dump'

- name: 'use: json works under !ys-1'
  cmnd: "ys -e '!ys-1' -e 'use: json' -e 'say: json/dump({})'"
  want: '{}'

- name: json is still automatic under !ys-0
  cmnd: "ys -e '!ys-0' -e 'say: json/dump({})'"
  want: '{}'

- name: The v0 umbrella import still works in a v1 build
  cmnd: "ys -e '!ys-0' -e 'use: v0' -e 'say: json/dump({})'"
  want: '{}'

- name: Later major versions are still invalid
  cmnd: "ys -e '!ys-2' -e 'say: 123'"
  what: err
  have: 'Invalid tag: !ys-2'

test:
  if (API == '1'):
    then: v1-tests
    else: v0-tests

done:
