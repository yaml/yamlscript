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
- code: 5:take(1 .. 10)
  want:: 1 .. 5
- code: (1 .. 3):conj(9):count
  want: 4
- code: 2 + (1 .. 9):nth(3) * 2
  want: 10
- code: (1 .. 3):rest()
  what: error
  want: "Colon call ':rest()' needs arguments, use ':rest' or '.rest()'"
- code: 5:take(_ (1 .. 10))
  what: error
  want: "Can't use '_' in colon call ':take(...)', use '.take(...)'"

done: 11
