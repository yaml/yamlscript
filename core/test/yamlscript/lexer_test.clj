;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.lexer-test
  (:require
   [clojure.test :refer [deftest is]]
   [yamlscript.lexer :as lexer]))

(deftest tokenize-token-kinds
  (doseq [[expr want]
          [["a + b * c" ["a" " " "+" " " "b" " " "*" " " "c"]]
           ["foo(bar :baz)" ["foo(" "bar" " " ":baz" ")"]]
           ["a.b.c(d).3" ["a" "." "b" "." "c(" "d" ")" ".3"]]
           ["x:y:z" ["x:y:z"]]
           ["ns::a/b(1)" ["ns::a/b(" "1" ")"]]
           ["-1.5e3 0x1F 2r101" ["-1.5e3" " " "0x1F" " " "2r101"]]
           ["\\\\a + \\\\newline" ["\\\\a" " " "+" " " "\\\\newline"]]
           ["s =~ /a b/" ["s" " " "=~" " " "/a b/"]]
           ["\\(%1 + _)" ["\\(" "%1" " " "+" " " "_" ")"]]
           ["\\{:a 1}" ["\\{" ":a" " " "1" "}"]]
           ["f(xs*)" ["f(" "xs*" ")"]]
           ["'it''s' \"a\\\"b\"" ["'it''s'" " " "\"a\\\"b\""]]
           ["a || b &&& c" ["a" " " "||" " " "b" " " "&&&" " " "c"]]
           ["x.++ .-- y" ["x" ".++" " " ".--" " " "y"]]
           ["a\nb" ["a" "b"]]]]
    (is (= want (lexer/tokenize expr)) expr)))

(deftest tokenize-nested-interpolation
  (doseq [[expr want]
          [["say(\"x $(\"y\" * 3) z\")"
            ["say(" "\"x $(\"y\" * 3) z\"" ")"]]
           ["\"a $f(g(\")\")) b\" c"
            ["\"a $f(g(\")\")) b\"" " " "c"]]
           ["\"a $(b \"c $(d 'e)') f\") g\""
            ["\"a $(b \"c $(d 'e)') f\") g\""]]
           ["\"a \\$(\" b"
            ["\"a \\$(\"" " " "b"]]]]
    (is (= want (lexer/tokenize expr)) expr)))

(deftest dq-string
  (is (lexer/dq-string? "\"abc\""))
  (is (lexer/dq-string? "\"x $(\"y\" * 3) z\""))
  (is (not (lexer/dq-string? "\"abc\" \"def\"")))
  (is (not (lexer/dq-string? "'abc'"))))

(deftest interpolation-parts
  (is (= [[:text "a "] [:symbol "$b"] [:text " "] [:braced "${c}"]
          [:text " "] [:called "$d(e \"(\")"] [:text " "]
          [:form "$(f 'x)' g)"] [:text " \\$h $ $("]]
         (lexer/interpolation-parts
           "a $b ${c} $d(e \"(\") $(f 'x)' g) \\$h $ $(")))
  (is (= [[:form "$(f(g(h(i(j(k(1)))))))"]]
         (lexer/interpolation-parts "$(f(g(h(i(j(k(1)))))))")))
  (is (= [[:text "plain"]]
         (lexer/interpolation-parts "plain"))))
