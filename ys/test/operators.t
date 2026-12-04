#!/usr/bin/env ys-0

use ys::taptest: :all

test::
- name: Operator `==` for generic equality
  code: lc('Foo') == 'foo'
- name: Operator `!=` for generic inequality
  code: ('foo' != 'bar')
- code: 3 < 4 < 5
- code: 3 <= 4 <= 4
- code: 5 > 4 > 3
- code: 5 >= 4 >= 4

- name: Operator `=~` for regex match
  code: ('foo' =~ /.o/)
  want: fo

- name: Operator `!~` for regex does not match
  code: ('foo' !~ /.a/)

- code: eq({:a 1 :b 2} {:b 2 :a 1})
- code: ne({:a 1 :b 2} [:b 2 :a 1])
- code: gt(6 5)
- code: ge(6 5)
- code: ge(5 5)
- code: lt(5 6)
- code: le(5 5)
- code: le(5 6)

- code: 2 * 3 * 4
  want: 24
- code: 24 / 3 / 4
  want: 2
- code: 24 // 5
  want: 4
- code: -5 // 2
  want: -2
- code: 2 + 3 + 4
  want: 9
- code: 9 - 3 - 4
  want: 2
- code: ((2 ** 3) ** 4)
  want: 4096
- code: sqr(5)
  want: 25
- code: cube(5)
  want: 125
- code: sqrt(25)
  want: 5.0

- note: Operator precedence tests

- code: 2 + 3 * 4
  want: 14
- code: 2 * 3 + 4
  want: 10
- code: 2 + 3 * 4 * 5 - 6
  want: 56
- code: 20 - 6 / 2 + 1
  want: 18
- code: 2 * 3 ** 2
  want: 18
- code: 2 ** 3 ** 2
  want: 512
- code: 17 % 5 + 7 // 2
  want: 5
- code: (2 + 3) * 4
  want: 20
- code: 1 + 2 == 3
- code: 1 + 2 < 2 * 2
- code: (1 < 2) == (2 < 3)
- code: 1 < 2 <= 3
- code: 3 > 2 >= 2 < 5
- code: 1 < 1 + 1 <= 2
- code: 1 < inc(1) <= 2
- code: (1 < 3 <= 2) == false
- code: (1 < 2 <= 2 > 3) == false
- code: 1 == 1 != 2
- code: 1 != 2 != 1
- code: (1 != 2 != 2) == false
- code: (1 == 1 != 1) == false
- code: 1 + 1 == 2 != 3
- code: 1 != inc(1) == 2
- code: 1 < 2 != 3
  what: error
  want: "Can't mix relational and equality operators, use parentheses"
- code: 1 + 2 == 3 && 4 > 3
- code: 1 > 2 || 2 > 1 && 3 > 2
- code: +'foo' + 'bar' =~ /b.r/
  want: foobar
- code: 1 .. 2 + 2
  want:: 1 .. 4
- code: 1 + 1 .. 2 * 2
  want:: 2 .. 4

- note: add+ tests

- code: 2 + \\A
  want:: 67
- code: \\A + 2
  want:: \\C
- code: \\A + \\B
  want: AB
- code: (\\A + 2) + 3
  want:: \\F
- code: +{:a 1} + {:b 2} + {:c 3}
  want:: +{:a 1 :b 2 :c 3}
- code: +'J' + 5
  want: J5
- code: +'J' + \\5
  want: J5
- code: +'12' + \\3 + 4
  want: "1234"
- code: \{:a :b} + \{:b :c :d}
  want:: \{:a :b :c :d}
- name: add+ with hash-maps and array-maps
  code: +{:a 1} + {:b 2} + {:c 1 :d 1 :e 1 :f 1 :g 1 :h 1 :i 1 :j 1 :k 1 :l 1}
  want:: +{:a 1 :b 2 :c 1 :d 1 :e 1 :f 1 :g 1 :h 1 :i 1 :j 1 :k 1 :l 1}

- note: 'sub+ tests'

- code: \\C - 2
  want:: \\A
- code: \\C - \\A
  want: 2
- code: \\C - 2
  want:: \\A
- code: \\A - []
  what: error
  want: "Can't sub(\\A [])"
- code: +'foobarbazbar' - 'bar'
  want: foobaz
- code: nil - 2
  what: error
  want: "Can't sub+ to a nil value"
- code: 2 - nil
  what: error
  want: "Can't convert a nil value to a number"
- code: (1 .. 5) - 3 - 2
  want:: q(1 4 5)

- note: .-- and .++

- code: 2 .++
  want: 3
- code: 2 .--
  want: 1
- code: \\B.++
  want:: \\C
- code: \\B.--
  want:: \\A
- code: nil.++
  what: error
  want: "Can't convert a nil value to a number"
- code: +"B".++
  what: error
  want: 'Can''t inc+("B")'

- code: (1 ... 10).#.eq(9)
- code: (1 ... 0).#.eq(0)
- code: (1 ... 1).#.eq(0)
- code: (1 ... 2).--.eq(0)

- code: atom(42).@.eq(42)

done:
