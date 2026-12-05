#!/usr/bin/env ys-0

use ys::taptest: :all

NIL =: nil

test::
- note: "Dot chain testing"

- code: nil.$NIL
  want: null
- code: nil.123
  want: null
- code: nil.foo
  want: null
- code: +{}.$NIL
  want: null
- code: +[].$NIL
  want: null
- code: true.foo
  want: null
- code: +"foo".foo
  want: null
- code: a({'y' false}.y)
  want:: false

- code: (1 .. 20).partition(3 5)
  want:: \'((1 2 3) (6 7 8) (11 12 13) (16 17 18))

- note: "Dot notation on sets - symbol access"

# Test that dot notation works consistently with get() method on sets
- code: \{'a' 'b' 'c'}.b
  want: "b"
- code: \{'a' 'b' 'c'}.get("b")
  want: "b"

# Test that both return nil for non-existent elements
- code: \{'a' 'b' 'c'}.d
  want:: nil
- code: \{'a' 'b' 'c'}.get("d")
  want:: nil

# Test with numeric access (should still work)
- code: \{5 4 3 2 1}.3
  want: 3
- code: \{5 4 3 2 1}.get(3)
  want: 3

# Test with different set contents
- code: \{'x' 'y' 'z'}.y
  want: "y"
- code: \{'x' 'y' 'z'}.get("y")
  want: "y"

# Test with mixed content sets
- code: \{1 'a' 2 'b'}.a
  want: "a"
- code: \{1 'a' 2 'b'}.get("a")
  want: "a"

# Test that numeric access still works on sets with numbers
- code: \{1 2 3}.1
  want: 1
- code: \{1 2 3}.get(1)
  want: 1

# Additional edge cases for dot notation on sets
- code: \{'a' 'b' 'c'}.a
  want: "a"
- code: \{'a' 'b' 'c'}.c
  want: "c"
- code: \{'a' 'b' 'c'}.get("a")
  want: "a"
- code: \{'a' 'b' 'c'}.get("c")
  want: "c"

# Test with empty set
- code: \{}.nonexistent
  want:: nil
- code: \{}.get("anything")
  want:: nil

# Test with single element set
- code: \{'single'}.single
  want: "single"
- code: \{'single'}.get("single")
  want: "single"

# Test with sets containing symbols vs strings
- code: \{\'a \'b \'c}.a
  want:: \'a
- code: \{\'a \'b \'c}.get(\'a)
  want:: \'a

# Test consistency across different set creation methods
- code: set(qw(a b c)).b
  want: "b"
- code: set(qw(a b c)).get("b")
  want: "b"

# Dwim argument placement
- code: +[1 2 3].map-indexed(vector)
  want:: +[[0 1] [1 2] [2 3]]
- code: +[5 6 7].keep-indexed(\(when(odd?(_1) _2)))
  want:: +[6]
- code: +[1 2 3 4].group-by(odd?)
  want:: +{true [1 3] false [2 4]}
- code: +[1 1 2 3 3].partition-by(odd?)
  want:: +[[1 1] [2] [3 3]]
- code: +[1 2 3].not-every?(odd?)
- code: (1 .. 6).take-nth(2)
  want:: +[1 3 5]
- code: (1 .. 5).partition-all(2)
  want:: +[[1 2] [3 4] [5]]
- code: (1 .. 5).partitionv-all(2)
  want:: +[[1 2] [3 4] [5]]
- code: (1 .. 4).partitionv(2)
  want:: +[[1 2] [3 4]]
- code: (1 .. 4).splitv-at(1)
  want:: +[[1] [2 3 4]]
- code: (1 .. 4).reductions(add)
  want:: +[1 3 6 10]
- code: (1 .. 4).reductions(add 10)
  want:: +[10 11 13 16 20]
- code: +{:a 1 :b 2}.reduce-kv(\(_1 + _3) 0)
  want: 3
- code: +[1 2 3].pmap(inc)
  want:: +[2 3 4]
- code: +{:a 1}.merge-with(add {:a 2 :b 3})
  want:: +{:a 3 :b 3}
- code: +[1 2 3].map(add [10 20 30])
  want:: +[11 22 33]
- code: +[1 2 3].mapv(add [10 20 30])
  want:: +[11 22 33]
- code: +[1 2].mapcat(vector [3 4])
  want:: +[1 3 2 4]
- code: +[1 2 3].sort-by(a gt)
  want:: +[3 2 1]
- code: +[1 2 3].nth(5 :none)
  want:: :none
- code: (1 .. 5).take(-2)
  want:: 4 .. 5
- code: (1 .. 5).drop(-2)
  want:: 1 .. 3
- code: (1 .. 5).take(-9)
  want:: 1 .. 5
- code: (1 .. 3).drop(-9)
  want:: +[]
- code: +[].take(-2)
  want:: nil
- code: (1 .. 10).drop(2).take(3)
  want:: 3 .. 5
- code: +[2 3 4].mul(*)
  want: 24

done:
