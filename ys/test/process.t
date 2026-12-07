#!/usr/bin/env ys-0

use:
  ipc: :all
  taptest: :all

env-update::
  FOO_BAR: BAZ

test::
- code: |
    sh-out:: bash -c 'echo $FOO_BAR'
  want: BAZ

- code: |
    sh-out {:dir '..'}:: bash -c 'echo $FOO_BAR'
  want: BAZ

- code: |
    sh("bash -c 'echo \$FOO_BAR'").out:chomp
  want: BAZ

- code: |
    sh({:dir '..'} 'bash' '-c' 'echo $FOO_BAR').out:chomp
  want: BAZ

- code: |
    sh('bash' '-c' 'printf "one\\r\\ntwo\\r\\n"').out
  want: "one\r\ntwo\r\n"

- code: |
    sh('bash' '-c' 'exit 3').exit
  want: 3

# The cmnd tests run the ys binary under test. In ys 0.3.8 the Go build
# replaced babashka.process with a capture only adapter at startup, so
# shell captured the output and never failed. These tests check that
# shell and exec inherit the terminal and that shell dies on failure.

- name: Shell inherits stdout
  cmnd: >-
    ys -e "ipc/shell: 'bash -c \"echo inherited\"'"
  want: inherited

- name: Shell inherits stdin
  cmnd: >-
    ys -e "ipc/shell: 'bash -c cat'"
  stdi: from stdin
  want: from stdin

- name: Shell inherits stderr
  cmnd: >-
    ys -e "ipc/shell: 'bash -c \"echo oops >&2\"'"
  what: err
  want: oops

- name: Shell dies on a nonzero exit
  cmnd: >-
    ys -e "ipc/shell: 'bash -c \"exit 3\"'"
  what: exit
  want: 1

- name: Shell reports the failed command
  cmnd: >-
    ys -e "ipc/shell: 'bash -c \"exit 3\"'"
  what: err
  like: '^Error: Command failed with exit 3'

- name: Shell with continue returns the result
  cmnd: >-
    ys -pe "ipc/shell({:continue true} 'bash -c \"exit 3\"').exit"
  want: '3'

- name: Shell captures output on request
  cmnd: >-
    ys -e "say: ipc/shell({:out :string} 'bash -c \"echo captured\"').out:chomp"
  want: captured

- name: Exec inherits stdout and exits with the command status
  cmnd: >-
    ys -e "ipc/exec: 'bash -c \"echo done; exit 4\"'"
  what: all
  want:
    exit: 4
    out: "done\n"
    err: ''

done: 14
