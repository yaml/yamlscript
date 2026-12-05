---
title: YS Dot Chaining
talk: 0
---

One of the most powerful features of YS is the ability to chain function calls
together.
Functions are chained together using the `.` operator.

Here are some examples:

```yaml
x.5                 # -> (nth x 5)
x.abc               # -> (get+ x 'abc)
x.foo()             # -> (foo x)
x.foo(abc 123)      # -> (foo x abc 123)
x.foo(abc _ 123)    # -> (foo abc x 123)
x.foo(abc 123 _)    # -> (foo abc 123 x)
x.foo(_ _ _)        # -> (foo x x x)
x.?                 # -> (truey? x)
x.!                 # -> (falsey? x)
x.++                # -> (inc x)
x.--                # -> (dec x)
x.#                 # -> (count x)
x.#?                # -> (not (empty? x))
x.#!                # -> (empty? x)
x.#++               # -> (inc (count x))
x.#--               # -> (dec (count x))
x.@                 # -> (deref x)
x.>                 # -> (DBG x)
x.abc.5.foo(22).#++ # -> (inc (count (foo (nth (get+ x 'abc) 5) 22)))
x.>.abc.>.foo()     # -> (foo (DBG (get+ (DBG x) 'abc)))
```

The `get+` looks up a key in a map (like the `get` function in Clojure) but
given `x.y` looks for the string key `"y"` or the keyword `:y` or the symbol
`'y` in the map `x`.

Instead of needing to write `(:y x)` or `(get x "y")` or `(get x 'y)` depending
on the type of the key, you can just write `x.y`.

When `.` is used to call a function, the value of the LHS is passed as the first
argument to the function on the RHS.
When this is not the desired behavior, you can use `_` to indicate the position
that the value should be passed as.

Some core functions like `take` and `drop` (when called used the `.` operator)
will automatically put the collection argument as the second argument.

With a negative count, `take` and `drop` work from the end of the collection
when they are called with the `.` operator:

```yaml
x.take(-2)          # -> (take-last 2 x)
x.drop(-2)          # -> (drop-last 2 x)
```

To pass the items of a collection as the arguments of a function, call it
with `(*)`:

```yaml
x.mul(*)            # -> (apply mul x)
```


## Colon Calls

A function call with no extra arguments can be written with `:` instead of
`.` and `()`:

```yaml
x:foo               # -> (foo x)
x.abc:foo:bar       # -> (bar (foo (get+ x 'abc)))
```

A colon call can also take arguments in parentheses.
The left side is always passed as the first argument, to the function
exactly as it was named.
The `.` call form can instead pick a variant of the function that moves the
left side to where it usually belongs:

```yaml
x.take(5)           # -> (+take x 5)  works for either argument order
x:take(5)           # -> (take x 5)
5:take(x)           # -> (take 5 x)
x:foo(1 2):bar      # -> (bar (foo x 1 2))
```

Use `:` with arguments when you know the argument order and want the plain
function call.
Empty parentheses are an error: write `x:foo` or `x.foo()`.
The `_` placeholder is also an error in a colon call: write `x.foo(1 _)`.

The `:` has the same precedence as `.`, so a chain binds tighter than any
other operator: `a:b + c.d():e` is `(a:b) + (c.d():e)`.


## Splitting a Chain Across Lines

A long chain can be continued on the next line before a `.`:

```yaml
say: x.abc:foo
  .bar(1):baz
```

It can also be continued before a colon call, as long as that colon call is
followed directly by more of the chain:

```yaml
say: x.abc:foo
  :bar:baz          # -> (say (baz (bar (foo (get+ x 'abc)))))
say: x.abc:foo
  :bar.baz(1)       # -> (say (baz (bar (foo (get+ x 'abc))) 1))
```

A lone `:bar` is a keyword, not a call.
Write `.bar()` to continue a chain with a single call:

```yaml
say: x:foo :bar     # -> (say (foo x) :bar)
say: x:foo
  .bar()            # -> (say (bar (foo x)))
```
