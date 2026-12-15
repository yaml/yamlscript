#!/usr/bin/env ys-0

use ys::taptest: :all

test::
- code: +"".split()
  want: []

- name: Interpolation with nested double quotes
  code: +"x $("y" * 3) z"
  want: x yyy z
- name: Interpolation with deeply nested parens
  code: +"a $(str("(" inc(inc(inc(inc(inc(inc(1)))))) ")")) b"
  want: a (7) b

done:
