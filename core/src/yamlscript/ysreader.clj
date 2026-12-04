;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.ysreader is responsible for reading YS expression nodes
;; (YAML scalar nodes with the :expr key) into a set of Clojure AST nodes.

(ns yamlscript.ysreader
  (:require
   [clojure.string :as str]
   [clojure.walk :as walk]
   [yamlscript.ast :as ast :refer
    [Bln Chr Form Key Lst Nil Num
     QSym Qts Rgx Spc Splat Str Sym Tok Tup Vec]]
   [yamlscript.common]
   [yamlscript.engine :as engine]
   [yamlscript.lex :as re]
   [yamlscript.references :as references]
   [yamlscript.debug :as debug]
   [yamlscript.util :as util])
  (:refer-clojure :exclude [Map Set read-string]))

(defn is-clojure-comment?
  "We match Clojure style line comments (starting with `;`) as tokens and then
  error on them, because YS does not support them. YS used to support them in
  very early versions, but YAML comment syntax was a more natural fit for YS.
  We might make use of the semicolon in the future, but for now we error on
  them."
  [token] (re-matches re/ccom (str token)))

(defn is-inline-comment?
  "YAML doesn't support comments in the middle of a multi-line scalar. YS
  supports a them in code mode using a syntax that consists of a backslash
  followed by a double quoted string. (Hard to show a clear example in this
  double quoted docstring)"
  [token] (re-matches re/icom (str token)))

(defn is-character?
  "A character literal token. YS uses a double backslash for character literals,
  whereas Clojure uses a single backslash. This is because backslash is YS's
  escape character for various things like anonymous functions."
  [token]
  (let [token (str token)]
    (or
      (re-matches re/char token)
      (and (= 3 (count token))
        (= "\\\\" (subs token 0 2))))))

(defn is-keyword?
  "YS keywords are stricter than Clojure keywords. They still start with a
  colon, but then only allow alphanumeric words separated by a single hyphen."
  [token] (re-matches re/keyw (str token)))

(defn is-namespace?
  "YS namespace tokens are simple words separated by '::'. Clojure uses '.' but
  the dot is used for the dot chaining operator in YS so that wouldn't work
  for namespace names."
  [token]
  (re-matches re/nspc (str token)))

(defn is-narg?
  "A numbered argument found inside an anonymous function. YS uses _1, _2 and
  so on. Legacy %N forms are recognized only to report a migration error."
  [token]
  (re-matches re/narg (str token)))

(defn is-bad-number?
  "YS will be greedy when lexing tokens that start with a digit like '1A2B'.
  That would be lexed as a single token and then error on it as a bad number."
  [token]
  (and
    (re-matches re/mnum (str token))
    (not (re-matches re/xnum (str token)))))

(defn is-number?
  "A valid number token including integers, floats, ratios, radix, hex, octal,
  big ints and floats and special numbers like .inf, .NaN, etc."
  [token] (re-matches re/xnum (str token)))

(defn is-dot-num?
  "A dot operator followed by a number is used for list indexing and needs to be
  lexed as a single token."
  [token] (re-matches re/dotn (str token)))

(defn is-dot-sym?
  "A dot operator followed by a symbol is used for map key lookup and needs to
  be lexed as a single token."
  [token] (re-matches re/dots (str token)))

(defn is-dot-special?
  "A dot operator followed by certain punctuation characters is used for special
  operations like .++, .--, .?, .!!, etc."
  [token] (re-matches re/dotx (str token)))

(defn is-operator?
  "Infix operator tokens like +, -, *, /, %, %%, **, ==, !=, >, >=, <, <=, &&,
  ||, &&&, ||| etc."
  [token]
  (let [t (str token)]
    (and
      (or (= t "<=")
          (= t ">=")
          (re-matches re/osym t))
      (not= t "&"))))

(defn is-colon-calls?
  "A colon chain call token like a:b is short for a.b()."
  [token] (re-matches re/ksym (str token)))

(defn is-quote?
  "Return true when token is the YAMLScript quote token."
  [token] (re-matches re/quot (str token)))

(defn is-special?
  "Return true when token is a special reader token."
  [token] (re-matches re/spec (str token)))

(defn is-clojure-symbol?
  "Return true when token is accepted as a raw Clojure symbol."
  [token] (re-matches re/csym (str token)))

(defn is-regex?
  "Return true when token is a regular-expression literal."
  [token]
  (re-matches re/regx (str token)))

(defn is-string?
  "Return true when token is a double-quoted string literal."
  [token]
  (re-matches re/dstr (str token)))

(defn is-single?
  "Return true when token is a single-quoted string literal."
  [token]
  (re-matches re/sstr (str token)))

(defn is-fq-symbol?
  "Return true when token is a namespace-qualified YS symbol."
  [token]
  (re-matches re/fsym (str token)))

(defn is-alias-symbol?
  "Return true when token names a YAML alias reference."
  [token]
  (re-matches re/asym (str token)))

(defn is-symbol?
  "Return true when token is any supported YAMLScript symbol form."
  [token]
  (or
    (re-matches re/fsym (str token))
    (re-matches re/ysym (str token))
    (re-matches re/vsym (str token))
    (re-matches re/ssym (str token))
    (re-matches re/asym (str token))
    (re-matches re/splt (str token))))

(defn is-default-symbol?
  "Return true when token is an argument symbol with a default marker."
  [token]
  (re-matches re/dsym (str token)))

(defn is-colon-paren?
  "Return true when token is a colon call marked as taking paren arguments."
  [token]
  (let [token (str token)]
    (and (str/starts-with? token ":")
      (re-matches re/psym (subs token 1)))))

(defn is-symbol-paren?
  "Return true when token is a symbol immediately followed by an open paren."
  [token]
  (re-matches re/psym (str token)))

(def re-tokenize
  (re/re
    #"(?x)
    (?:
      $ccom |                 # Clojure comment
      $icom |                 # Inline comment
      \*(?:\([^)]*\)|[^\s,\]\}\)(])+ | # Expression reference
                              # Symbols and operators
      $ksym |                   # Colon chain calls
      $quot |                   # Quote token
      $keyw |                   # Keyword token
      $psym |                   # Symbol followed by paren
      $fsym |                   # Fully qualified symbol
      $nspc |                   # Namespace symbol
      $mnum |                   # Maybe a numeric literal token
      $char |                   # Character token
      $regx |                   # Regex token
      $xsym |                   # Special operators (=~ etc)
      $dsym |                   # Symbol with default
      $vsym |                   # Variable lookup symbol
      $ssym |                   # Special symbols
      $asym |                   # Alias symbol
      $splt |                   # Splat symbol
      $csym |                   # Clojure symbol
      $narg |                   # Numbered argument token
      $dotn |                   # Dot operator followed by number
      $dots |                   # Dot operator word with _ allowed
      $spec |                   # Special token
      $dotx |                   # Special dot operators  # 22
      $osym |                   # Operator symbol token
      $anon |                   # Anonymous fn start token
      $sett |                   # Set start token
      $dstr |                 # Double quoted string token
      $sstr |                 # Single quoted string token
                              # Other tokens
      [\)\]\}]\* |             # Collection or call splat ending
      .                         # Single character tokens
    )"))

(comment
  (re-seq re-tokenize "5.1.1.:x")
  (re-matches re/mnum "5.1.1.:x")
  (def regexes
    [re/ccom re/icom re/ksym re/quot re/spec re/char re/keyw re/psym re/fsym
     re/nspc re/mnum re/regx re/xsym re/dsym re/vsym re/ssym re/asym re/splt
     re/csym re/narg re/dotn re/dots re/dotx re/osym re/anon re/sett re/dstr
     re/sstr])
  (map-indexed
    (fn [i v] (prn [i v])
      (let [rgx (re-pattern (str "^" v))
            result (re-find rgx "5.inc()")]
        (when result (prn result) (util/die 123))))
    regexes)
  )

(defn split-colon-calls
  "Expand a colon-call token into dot-call token pieces."
  [token]
  (let [splat? (str/ends-with? token "*")
        token (if splat? (subs token 0 (dec (count token))) token)
        tokens (str/split token #":")
        [token1 token2 & xtokens] tokens
        [start tokens]
        (cond
          (re-find #"\.$" token1)
          [[(-> token1 butlast str/join) "." (str ":" token2)]
           xtokens]

          (and (str/starts-with? token1 ".")
            (str/includes? token1 "_"))
          [["." (subs token1 1)] (vec (rest tokens))]

          :else
          [[token1] (vec (rest tokens))])
        start (mapv #(if (re-find #"_." %1) (str \" %1 \") %1) start)]
    (let [result (reduce
                   #(conj %1 "." (str %2 "(") ")")
                   start
                   tokens)]
      (if splat?
        (update result (dec (count result)) str "*")
        result))))

(defn get-special-expansion
  "Return special expansion for the current context."
  [token]
  (let [expanded
        (condp = token
          ".("   ". call("
          ".@"   ". deref( )"
          ".$"   ". last( )"
          ".#"   ". count( )"
          ".?"   ". truey?( )"
          ".!"   ". falsey?( )"
          ".??"  ". boolean( )"
          ".!!"  ". not( )"
          ".--"  ". dec+( )"
          ".++"  ". inc+( )"
          ".>"   ". DBG( )"
          ".>>>" ". DBG( )"
          (util/die "Unsupported dot special operation: " token))]
    (str/split expanded #" ")))

(defn re-lex-tokens
  "Reprocess lex tokens for YAMLScript parsing."
  [tokens]
  (reduce (fn [acc token]
            (cond
              (= token "+++")
              (util/die "Invalid symbol: '+++'")
              ,
              (is-colon-calls? token)
              (vec (concat acc (re-lex-tokens (split-colon-calls token))))
              ,
              (is-dot-special? token)
              (vec (concat acc (re-lex-tokens (get-special-expansion token))))
              ,
              :else
              (conj acc token)))
    []
    tokens))

(defn- colon-paren-pieces
  "Return the dot-call pieces of a colon-calls token whose last call takes
  the paren arguments that follow it, or nil when the token doesn't end in a
  call. The last piece is marked with a leading colon, like ':b('."
  [token]
  (let [pieces (split-colon-calls token)
        size (count pieces)]
    (when (and (>= size 3)
            (= ")" (peek pieces))
            (str/ends-with? (nth pieces (- size 2)) "("))
      (conj (subvec pieces 0 (- size 2))
        (str ":" (nth pieces (- size 2)))))))

(defn- join-colon-chains
  "Rewrite keyword tokens that continue a chain into dot-call tokens. In
  'a:b :c:d' and 'a:b :c.d' the ':c' is a colon call on 'a:b', because it is
  glued to more of a chain. A lone ':c' stays a keyword.

  Also join a colon call to a paren glued after it. In 'a:b(c)' the call
  becomes the marked token ':b(' and takes the arguments in the parens."
  [raw]
  (let [raw (vec raw)
        size (count raw)
        chains? (fn [index]
                  (let [token (nth raw index)
                        following (nth raw (inc index) "")
                        previous (last (remove str/blank? (take index raw)))]
                    (and (is-keyword? token)
                      (or (is-keyword? following)
                        (str/starts-with? following "."))
                      previous
                      (not (or (#{"(" "[" "{" ","} previous)
                             (str/ends-with? previous "(")
                             (is-operator? previous)
                             (re-matches re/osym previous))))))]
    (loop [index 0, in-chain false, acc []]
      (if (>= index size)
        acc
        (let [token (nth raw index)
              paren? (= "(" (nth raw (inc index) ""))
              pieces (when (and paren? (is-colon-calls? token))
                       (colon-paren-pieces token))]
          (cond
            (and (is-keyword? token) (or in-chain (chains? index)))
            (if paren?
              (recur (+ index 2) false
                (conj acc "." (str token "(")))
              (recur (inc index) true
                (conj acc "." (str (subs token 1) "(") ")")))
            ,
            pieces
            (recur (+ index 2) false (into acc pieces))
            ,
            :else
            (recur (inc index) false (conj acc token))))))))

(defn lex-tokens
  "Lex tokens into YAMLScript tokens."
  [expr]
  (let [raw (vec (re-seq re-tokenize expr))
        _ (doseq [[index token] (map-indexed vector raw)]
            (let [previous (last (remove str/blank? (take index raw)))
                  following (nth raw (inc index) "")
                  trailing (when (re-matches #"[0-9]+[/*]" token)
                             (subs token (dec (count token))))
                  operator (or trailing
                             (when (and (#{"/" "*" "+" "-" "**"} token)
                                     previous
                                     (not (or (#{"(" "[" "{"} previous)
                                            (str/ends-with? previous "("))))
                               token)
                             (when (and (re-matches #"\*[0-9]+" token)
                                     previous
                                     (re-matches #"[0-9]+" previous)) "*"))]
              (when (and operator
                      (or trailing
                        (re-matches #"\*[0-9]+" token)
                        (not (str/blank? following))
                        (not (str/blank? (nth raw (dec index) "")))))
                (util/die "Binary operator '" operator
                  "' must be surrounded by whitespace"))))
        raw (join-colon-chains raw)
        raw (map-indexed
              (fn [index token]
                (if (and (str/starts-with? token "*")
                      (> (count token) 1)
                      (not (and (= token "**")
                             (pos? index) (< (inc index) (count raw))
                             (str/blank? (nth raw (dec index)))
                             (str/blank? (nth raw (inc index))))))
                  (references/parse-reference token)
                  token)) raw)
        tokens (->> raw
                 (remove #(and (string? %1)
                            (or (str/blank? %1)
                              (= "," %1)
                              (re-matches re/ignr %1))))
                 re-lex-tokens)]
    ;; XXX Might be too hot of a path to check here:
    (if (System/getenv "YS_SHOW_LEX")
      (debug/WWW tokens)
      tokens)))

(declare read-form yes-expr read-colon-call)

(defn- conj-seq
  "Append one grouped sequence part to an accumulated form."
  [coll part & xs]
  (apply conj
    (cond-> coll
      (seq part)
      (conj (Form (yes-expr part))))
    xs))

(defn- qf
  "Quote a form unless it already represents quoted syntax."
  [form]
  (condf form
    :Sym (let [sym (-> form :Sym str)]
           (if (re-find #"^\$\w" sym)
             (Sym (subs sym 1))
             (QSym (:Sym form))))
    :Lst (update-in form [:Lst]
           (fn [list]
             (vec (map #(if (= {:Sym '_} %1)
                          (Sym '_)
                          %1) list))))
    form))

(defn fix-dot-chain
  "Normalize dot-chain forms before grouping them."
  [expr]
  (if-lets [list (or (get-in expr [0 :Lst]) expr)
            _ (= (first list) {:Sym '_dot_})]
    (let [dots (vec (rest list))
          splat (:Splat (peek dots))
          dots (if splat (conj (pop dots) splat) dots)
          node {:dot dots}]
      [(if splat (Splat node) node)])
    expr))

(def sep (Sym '.))

(defn group-dots
  "Group dot-chain token forms into a single dot AST node."
  [forms]
  (fix-dot-chain
    (if (>= (count forms) 3)
      (loop [[a b c :as xs] forms, grp [], acc []]
        (cond
          (empty? xs)
          (conj-seq acc grp)
          ,
          (and c (= sep b) (not= a sep) (not= c sep))
          (recur
            (drop 3 xs)
            [a b (qf c)]
            (conj-seq acc grp))
          ,
          (and b (= sep a) (seq grp))
          (recur
            (drop 2 xs)
            (conj grp a (qf b))
            acc)
          ,
          :else
          (recur
            (rest xs)
            []
            (conj-seq acc grp a))))
      forms)))

(def ^:private operator-levels
  "Infix operator precedence levels, from tightest to loosest binding. The dot
  operator and colon calls bind tighter than all of these and are grouped by
  group-dots."
  [["**"]
   ["=~" "!~" "=~~" "!~~"]
   ["*" "/" "//" "%" "%%"]
   ["+" "-"]
   [".." "..."]
   ["<" ">" "<=" ">=" "=" "==" "!="]
   ["&&" "&&&"]
   ["||" "|||"]])

(def ^:private operator-level
  "Map of operator name to its precedence level number."
  (into {}
    (for [[level ops] (map-indexed vector operator-levels)
          op ops]
      [op level])))

(def ^:private range-level (operator-level ".."))

(def ^:private chain-operators
  "Operators where a run of the same operator is a single variadic call."
  #{"+" "-" "*" "/" "||" "|||" "&&" "&&&" "**" "=" "==" ">" ">=" "<" "<="})

(defn- operator-name
  "Return the name of a symbol form, or nil for any other form."
  [form]
  (when (map? form)
    (some-> form :Sym str)))

(defn infix-expr?
  "True when forms are operands separated by infix operators that have a
  precedence level."
  [expr]
  (let [num (count expr)]
    (and (odd? num)
      (>= num 3)
      (every? true?
        (map-indexed
          (fn [i form]
            (= (odd? i)
              (boolean (operator-level (operator-name form)))))
          expr)))))

(defn- infix-call
  "Map the operator of an infix call to its function."
  [[op & args]]
  (vec (cons (or (ast/operators op) op) args)))

(def ^:private comparison-level (operator-level "<"))

(def ^:private equality-operators
  "Comparison operators that can't be mixed with the relational ones."
  #{"=" "==" "!="})

(defn- simple-form?
  "True for a form that is safe to evaluate more than once."
  [form]
  (and (map? form)
    (boolean
      (some #(contains? form %1)
        [:Sym :QSym :Int :Num :Flt :Str :Key :Chr :Bln :Nil]))))

(defn- comparison-chain
  "Build a comparison chain from relational or equality operators, so that
  'a < b <= c' means 'a < b and b <= c'. A run of the same chain operator is
  one variadic call. When an operand shared by two calls is not a simple form,
  the operands are bound first so that each one is evaluated only once."
  [ops operands]
  (let [ops (vec ops)
        operands (vec operands)
        bind? (some #(and (or (not= (ops (dec %1)) (ops %1))
                            (not (chain-operators (operator-name (ops %1)))))
                       (not (simple-form? (operands %1))))
                (range 1 (count ops)))
        args (if bind?
               (mapv #(if (simple-form? %1) %1 (Sym (gensym "operand__")))
                 operands)
               operands)
        calls (reduce
                (fn [calls [i op]]
                  (if (and (= op (first (peek calls)))
                        (chain-operators (operator-name op)))
                    (conj (pop calls) (conj (peek calls) (args (inc i))))
                    (conj calls [op (args i) (args (inc i))])))
                []
                (map-indexed vector ops))
        chain (vec (cons (Sym 'and) (map #(Lst (infix-call %1)) calls)))]
    (if bind?
      [(Sym 'let)
       (Vec (vec (mapcat #(when (not= %1 %2) [%1 %2]) args operands)))
       (Lst chain)]
      chain)))

(defn- group-infix
  "Group an infix expression into nested calls by operator precedence. Splits
  on the loosest operators and recurses into the operands between them. A run
  of the same chain operator becomes one variadic call. Relational and equality
  operators become a comparison chain when they are mixed or not variadic,
  but relational operators can't be mixed with equality operators. Otherwise
  operators of the same level group left to right."
  [expr]
  (let [level (->> expr
                (keep #(operator-level (operator-name %1)))
                (apply max))
        parts (partition-by
                #(= level (operator-level (operator-name %1)))
                expr)
        operands (map #(if (= 1 (count %1))
                         (first %1)
                         (Lst (group-infix %1)))
                   (take-nth 2 parts))
        ops (map first (take-nth 2 (rest parts)))]
    (when (and (= level range-level) (> (count ops) 1))
      (util/die "Range operator '" (:Sym (first ops))
        "' can't be chained, use parentheses"))
    (when (and (= level comparison-level)
            (apply not=
              (map #(boolean (equality-operators (operator-name %1))) ops)))
      (util/die
        "Can't mix relational and equality operators, use parentheses"))
    (if (and (= level comparison-level)
          (> (count ops) 1)
          (or (apply not= ops)
            (not (chain-operators (operator-name (first ops))))))
      (comparison-chain ops operands)
      (infix-call
        (reduce
          (fn [call [op operand]]
            (if (and (= op (first call))
                  (chain-operators (operator-name op)))
              (conj call operand)
              [op (Lst (infix-call call)) operand]))
          [(first ops) (first operands) (second operands)]
          (map vector (rest ops) (drop 2 operands)))))))

(defn yes-expr
  "Build an infix yes-expression list from expression forms."
  [expr]
  (fix-dot-chain
    (cond
      (= (count expr) 3)
      (let [[a op b] expr]
        (if (is-operator? (:Sym op))
          (let [op (or (ast/operators op) op)] [op a b])
          expr))
      ,
      (and (> (count expr) 3)
        (->> expr
          (partition 2)
          (map second)
          (apply = sep)))
      (->> expr
        (cons nil)
        (partition 2)
        (map second)
        (cons (ast/operators sep)))
      ,
      (infix-expr? expr) (group-infix expr)
      ,
      :else expr)))

(defn anon-fn-arg-list
  "Infer an anonymous function argument vector from body usage."
  [node]
  (let [args (atom {})
        maxn (atom 0)]
    (walk/prewalk
      #(if (map? %1)
         (let [[[key val]] (seq %1)
               val (str val)]
           (if (and (= :Sym key) (re-matches #"_\d+" val))
             (let [n (parse-long (subs val 1))]
               (swap! args assoc n true)
               (swap! maxn max n))
             %1))
         %1)
      node)
    (map
      #(if (get @args %1)
         (Sym (str "_" %1))
         (Sym "_"))
      (range 1 (inc @maxn)))))

(defn read-anon-fn
  "Read anon fn tokens into AST form."
  [[_ & tokens]]
  (loop [tokens tokens
         list []]
    (when (not (seq tokens))
      (util/die "Unexpected end of input"))

    (if (= (first tokens) ")")
      (let [form (-> list group-dots yes-expr)
            form (if (and (= 1 (count form))
                       (:Rgx (first form)))
                   [(Sym 're-find) (first form) (Sym '_1)]
                   form)
            form (walk/prewalk-replace {{:Sym '_} {:Sym '_1}} form)
            args (anon-fn-arg-list form)
            expr (Lst [(Sym 'fn) (Vec [(Sym "&") (Vec args)]) (Form form)])]
        [expr (rest tokens)])
      (let [[form tokens] (read-form tokens)]
        (recur tokens (conj list form))))))

(defn read-list
  "Read list tokens into AST form."
  [[_ & tokens] type end sym]
  (loop [tokens tokens
         list []]
    (when (not (seq tokens))
      (util/die "Unexpected end of input"))

    (let [token (first tokens)
          splat? (= token (str end "*"))]
      (if (or (= token end) splat?)
        (let [list (if (= type Lst)
                   (let [list (group-dots list)
                         forms (yes-expr list)]
                     (if sym
                       (if (not= list forms)
                         [sym (Form forms)]
                         (cons sym forms))
                       forms))
                   (group-dots list))
              node (type list)]
          [(if splat? (Splat node) node) (rest tokens)])
        (let [[form tokens] (read-form tokens)]
          (recur tokens (if form (conj list form) list)))))))

(def ^:private string-escape-re
  #"\\[\\bfnrt\"]|:\\ | \\#")

(def ^:private string-escapes
  {"\\\\" "\\"
   ":\\ " ": "
   " \\#" " #"
   "\\b" "\b"
   "\\f" "\f"
   "\\n" "\n"
   "\\r" "\r"
   "\\t" "\t"
   "\\\"" "\""})

(defn str-unescape
  "Unescape YAMLScript double-quoted string content."
  [s]
  (str/replace s string-escape-re string-escapes))

(defn read-dq-string
  "Read a double-quoted string token into an AST form."
  [string]
  (let [build-xstr @yamlscript.engine/build-xstr]
    (-> string
      (subs 1 (dec (count string)))
      str-unescape
      (#(hash-map :xstr %))
      build-xstr)))

(defn sstr-unescape
  "Unescape YAMLScript single-quoted string content."
  [s]
  (-> s
    (str/replace ":\\ " ": ")
    (str/replace " \\#" " #")))

(defn read-sq-string
  "Read a single-quoted string token into an AST form."
  [string]
  (-> string
    (subs 1 (dec (count string)))
    sstr-unescape
    (str/replace #"''" "'")
    Str))

(declare read-form)

(comment
  (read-string "\\\\Inf / \\\\-Inf")
  )
(defn read-scalar
  "Read one scalar token into an AST form."
  [[token & tokens]]
  (cond
    (map? token) [token tokens]

    (is-clojure-comment? token)
    (util/die "Clojure style comments are not allowed: '" token "'.")

    (is-inline-comment? token) [nil tokens]
    (= "nil" token) [(Nil) tokens]
    (= "true" token) [(Bln token) tokens]
    (= "false" token) [(Bln token) tokens]
    (is-narg? token)
    (if (str/starts-with? token "%")
      (util/die "Invalid anonymous function argument '" token
        "'. Use '_" (subs token 1) "' instead.")
      (let [n (parse-long (subs token 1))
            _ (when (or (<= n 0) (> n 20))
                (util/die "Invalid numbered argument: " token))]
        [(Sym token) tokens]))
    (is-bad-number? token) (util/die "Invalid number: " token)
    (is-number? token) (let [token (str/replace token #"^([-+]?)0o"
                                     (str "$1" "0"))
                             slash-pair (re-pattern (str "\\\\" "\\\\"))
                             token (str/replace token slash-pair "##")]
                         [(Num token) tokens])
    (is-dot-num? token) (let [tokens (cons (subs token 1) tokens)]
                          [{:Sym "."} tokens])
    (is-dot-sym? token) (let [tokens (cons (Sym (subs token 1)) tokens)]
                          [{:Sym "."} tokens])
    (is-quote? token) (let [[value tokens] (read-form tokens)]
                        [(Tup [(Tok "'") value]) tokens])
    (is-special? token) (let [[value tokens] (read-form tokens)]
                          [(Tup [(Tok token) value]) tokens])
    (is-alias-symbol? token) [(Lst [(Sym '_**) (Qts (subs token 1))]) tokens]
    (is-operator? token) [(Sym token) tokens]
    (= "&" (str token)) [(Sym token) tokens]
    (is-string? token) [(read-dq-string token) tokens]
    (is-single? token) [(read-sq-string token) tokens]
    (is-keyword? token) [(Key (subs token 1)) tokens]
    (is-character? token) [(Chr (subs token 2)) tokens]
    (is-regex? token) [(Rgx (subs token 1 (dec (count token)))) tokens]

    (is-fq-symbol? token)
    (let [sym (str/replace token #"::" ".")]
      [(Sym sym) tokens])

    (is-symbol? token) [(Sym token) tokens]

    (is-default-symbol? token)
    (let [[value tokens] (read-form tokens)
          token (subs token 0 (-> token count dec))]
      [(Sym token value) tokens])

    (is-clojure-symbol? token)
    (util/die "Invalid symbol: '" token "'")

    (is-namespace? token) [(Spc token) tokens]
    :else (util/die "Unexpected token: '" token "'")))

(defn read-form
  "Read form tokens into AST form."
  [tokens]
  (let [token (first tokens)
        [token tokens sym]
        (cond
          (is-colon-paren? token)
          (let [sym (subs token 1 (-> token count dec))
                sym (str/replace sym #"::" ".")]
            ["(:" (cons "(" (rest tokens)) (Sym sym)])
          ,
          (is-symbol-paren? token)
          (let [sym (subs token 0 (-> token count dec))
                sym (str/replace sym #"::" ".")]
            ["(" (cons "(" (rest tokens)) (Sym sym)])
          ,
          :else
          [token tokens nil])]
    (case token
      "(:" (read-colon-call tokens sym)
      "\\(" (read-anon-fn tokens)
      "(" (read-list tokens Lst ")" sym)
      "[" (read-list tokens Vec "]" nil)
      "{" (read-list tokens ast/MapNode "}" nil)
      "\\{" (read-list tokens ast/SetNode "}" nil)
      ,   (read-scalar tokens))))

(defn- read-colon-call
  "Read a colon call with paren arguments, like the ':b(c)' in 'a:b(c)'.
  The call is marked so that the left side of the chain is always passed as
  the first argument, to the function exactly as it was named."
  [tokens sym]
  (let [[node tokens] (read-list tokens Lst ")" sym)]
    (when (= 1 (count (:Lst node)))
      (util/die "Colon call ':" (:Sym sym) "()' needs arguments, use ':"
        (:Sym sym) "' or '." (:Sym sym) "()'"))
    [(assoc node :colon true) tokens]))

(defn read-forms
  "Read forms tokens into AST form."
  [tokens]
  (loop [tokens tokens
         forms []]
    (if (seq tokens)
      (let [[form tokens] (read-form tokens)
            forms (if form (conj forms form) forms)]
        (recur tokens forms))
      forms)))

(defn read-string
  "Read string tokens into AST form."
  [string]
  (let [forms (-> string
                lex-tokens
                read-forms)
        num (count forms)]
    (case num
      0 nil
      1 (first forms)
      2 (vec forms)
      (let [forms (group-dots forms)
            expr (vec (yes-expr forms))]
        (if (= expr forms)
          (if (= 1 (count expr))
            (first expr)
            expr)
          (Form expr))))))

(comment
  )
