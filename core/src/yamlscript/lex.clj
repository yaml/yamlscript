;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.lex library defines the regex parts that are used to match
;; YS ysexpr tokens.
;;
;; It defines an `re` function that takes a regex template and expands the
;; interpolations to create a regex pattern. The tokens shared with the
;; portable runtime come from yamlscript.re (the defs here alias them so
;; that the template resolver finds them in this namespace).

(ns yamlscript.lex
  (:require
   [clojure.string :as str]
   [yamlscript.common]
   [yamlscript.re :as portable])
  (:refer-clojure :exclude [char quot]))

(defn re
  "Expand regex template variables without regex lookaround."
  [rgx]
  (loop [rgx (str rgx)]
    (if (re-find #"\$[a-zA-Z]" rgx)
      (recur
        (str/replace rgx #"\$[a-zA-Z]+"
          (fn [match]
            (str (var-get
                   (resolve
                     (symbol
                       (str "yamlscript.lex/" (subs match 1)))))))))
      (re-pattern rgx))))

(def char
  "A character literal token.
   Clojure uses a single backslash for escaping character literals.
   YS uses a double backslash for escaping character literals.
   Example: \\x or \\newline"
  #"(?x)(?:
    \\\\
    (?:
      newline |
      space |
      tab |
      formfeed |
      backspace |
      return |
      .
    ))")
(def ccom #"(?:;.*(?:\n|\z))")             ; Clojure comment
(def ignr #"(?x)
            (?:                            # Ignorables
              |                              # Empty
              \#\!.*\n? |                    # hashbang line
              [\s,]+    |                    # whitespace, commas,
            )")
#_(def spec #"(?:~@|[~@`^])")                ; Special token
(def spec #"(?:\@)")                       ; Special token
(def quot #"(?:\\')")                      ; Quote token
(def dotx #"(?x)                           # Dot special operator
            (?:\.
              (?:
                \( |
                \?{1,2} |
                \!{1,2} |
                \+\+ |
                \-\- |
                [\#\@] |
                \$(?:\B|\z) |
                \>\>\> |
                \>
              )
            )")
(def dotn #"(?:\.-?\d+)")                  ; Dot operator followed by number
(def ukey #"(?:\w+(?:_\w+)+)")             ; Word with _ allowed

;; Numeric literal tokens for code mode (shared tokens live in yamlscript.re)

(def inum portable/inum)
(def ibig portable/ibig)
(def hnum portable/hnum)
(def onum portable/onum)
(def rnum portable/rnum)
(def bnum portable/bnum)
(def fnum portable/fnum)
(def fbig portable/fbig)
(def snum portable/snum)
(def xnum portable/xnum)
;; Maybe a number token
(def mnum (re #"(?x)
                (?:
                  $xnum
                  (?:\.[0-9])?
                  [^\:\.\,\s\]\}\)]*       # Rest of malformed token
                )
              "))

(comment
  (re-find mnum "1.2.a.3.4.5")
  (re-find fnum "42.0")
  )

(def xsym #"(?:[=!]~~?)")                  ; Special operator token

;; Operator symbol token
(def osym #"(?x)
            (?:
              => |
              // |
              \*\* |
              [=<>!]= |
              \%{1,2} |
              [&|]{2,3} |
              [=!]~~? |
              \.{1,3} |
              [-+*/<>]
            )")

(def anon #"(?:\\\()")                     ; Anonymous fn start token
(def sett #"(?:\\\{)")                     ; Set start token
(def narg #"(?:[_%]\d+)")                  ; Numbered argument token
(def regx #"(?x)(?:                        # Regular expression
            /                                # opening slash
            (?:
              \\. |                          # Escaped first char
              [^\\\/\n\s]                   # Non-space first char
            )
            (?:
              \\. |                          # Escaped char
              [^\\\/\n]                      # Any other char
            )*/                              # Ending slash
            )")
(def dstr #"(?x)(?:
            \"(?:                          # Double quoted string
              \\. |                          # Escaped char
              [^\\\"]                        # Any other char
            )*\"                             # Ending quote
            )")
(def sstr #"(?x)(?:
            '(?:                           # Single quoted string
              '' |                           # Escaped single quote
              [^']                           # Any other char
            )*'                              # Ending quote
            )")
(def icom (re #"(?:\\$dstr)"))             ; Inline comment token
(def pnum #"(?:\d+)")                      ; Positive integer
(def alph portable/alph)                       ; Alpha
(def anum portable/anum)                       ; Alphanumeric
(def symw portable/symw)                       ; Symbol word
(def vsym (re #"(?:\$$symw|\$\B)"))         ; Variable lookup symbol
(def ssym (re #"(?:\$\$|\$\#|\$)"))        ; Special symbols
(def keyw portable/keyw)                       ; Keyword token
(def jsym #"(?:~\w+)")                     ; Java interop symbol
                                           ; Dot operator word with _ allowed
(def dots (re #"(?:\.$ukey)"))
                                           ; Clojure symbol
(def csym #"(?:[-a-zA-Z0-9_*+?!<=>$]+)")
(def ysym (re #"(?:$symw[+?!]?|_)"))       ; YS symbol token
(def splt (re #"(?:$ysym\*)"))             ; Splat symbol
(def asym (re #"(?:\*$symw)"))             ; Alias symbol
(def dsym (re #"(?:$symw=)"))              ; YS symbol with default
(def nspc (re #"(?:$symw(?:\:\:$symw)+)")) ; Namespace symbol
(def fsym (re #"(?:(?:$nspc|$symw)/$ysym)"))  ; Fully qualified symbol
(def psym (re #"(?:(?:$fsym|$ysym|$jsym)\()"))   ; Symbol followed by paren
                                           ; Colon calls
(def ksym (re #"(?x)
                (?:
                  (?:
                    (?: \$ )? [a-zA-Z_] [-a-zA-Z0-9_]* |
                    [-+]? [0-9]+ (?: \.[0-9]+)? |
                    [\)\]\}] |
                    \.
                      (?:
                        [a-zA-Z0-9]+ (?: _ [a-zA-Z0-9]+ )+ |
                        \d+ |
                        \# |
                        \-\- |
                        \+\+ |
                        \?\?? |
                        \!\!?
                      )
                  )
                  (?:
                    \.?
                    \:
                    (?:
                    (?:
                      [a-zA-Z] [-a-zA-Z0-9]*
                      (?: :: [a-zA-Z] [-a-zA-Z0-9]*)*
                    ) /
                  )?
                  (?:
                      ~? [a-zA-Z_] [-a-zA-Z0-9_]* [+?!]?
                    )
                  )+
                  \*?
                )"))

;; Pair key for def/let call
(def defk (re #"(?x)
                (?:
                  (
                    (?:
                      \[.*\] |
                      \{.*\} |
                      $symw  |
                      _
                    )
                    .*?
                  )
                  \ +
                  ((?:
                    \|\|\|? |
                    [-+*/.] |
                    \*\*
                  )?)
                  =
                )"))  ;;"

(def dfnk (re #"(?:^(defn-?) +($ysym)(?:\((.*)\))?$)")) ; Pair key for defn call
(def afnk (re #"(?:^(fn)( +$ysym)?(?:\((.*)\))?$)"))    ; Pair key for a fn call

; Balanced parens
(def bpar #"(?x)
            (?:\(
              [^)(]*(?:\(
                [^)(]*(?:\(
                  [^)(]*(?:\(
                    [^)(]*(?:\(
                      [^)(]*(?:\(
                        [^)(]*
                      \)[^)(]*)*
                    \)[^)(]*)*
                  \)[^)(]*)*
                \)[^)(]*)*
              \)[^)(]*)*
            \))
          ")

(comment
  )
