#!/usr/bin/env ys-0

use ys::taptest: :all

hash =::
  FOO: 1
  FOO_BAR: 2

test::
- code: hash.FOO:B
- code: hash.FOO_BAR:B

- code: (1 .. 5).map(\(_:inc))
  want: [2, 3, 4, 5, 6]

- code: |
    (1 .. 3):rest
      :count:inc
  want: 3
- code: (1 .. 3):rest :count.++
  want: 3
- code: 2 + (1 .. 3):count * 2
  want: 8

done: 6
