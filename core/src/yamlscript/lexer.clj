;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.lexer library splits a YS expression string into raw token
;; strings, and splits an interpolated string into its parts.
;;
;; The first section defines a few matcher combinators.
;; The rest of the file is the token grammar, written with them.
;;
;; A grammar element is a map with a :run function, plus what is known about
;; how it starts: the :first characters it can start with (or :all) and
;; whether it can match the :empty string.
;; The :run function takes a vector of characters and a position.
;; It returns the position after the text it matched, or nil.
;;
;; Elements never backtrack into a `star`, `plus`, `opt` or `rep`, so a rule
;; that needs a different split says so with an explicit `alt`.

(ns yamlscript.lexer
  (:refer-clojure :exclude [cat char chars quot]))


;;-----------------------------------------------------------------------------
;; Matcher combinators
;;-----------------------------------------------------------------------------

(defn- elem [run heads empty]
  {:run run :first heads :empty empty})

(defn- lit
  "Match a literal character or string."
  [x]
  (let [want (vec (str x))
        size (count want)
        [c1 c2] want]
    (elem
      (case size
        1 (fn [cs pos]
            (when (= c1 (nth cs pos nil))
              (inc pos)))
        2 (fn [cs pos]
            (when (= c1 (nth cs pos nil))
              (when (= c2 (nth cs (inc pos) nil))
                (+ pos 2))))
        (fn [cs pos]
          (loop [i 0]
            (if (= i size)
              (+ pos i)
              (when (= (nth want i) (nth cs (+ pos i) nil))
                (recur (inc i)))))))
      #{c1} false)))

(defn- matcher
  "Turn a grammar element into a matcher. Characters and strings are
  literals. A plain function is a rule that is defined later."
  [x]
  (cond
    (map? x) x
    (fn? x) (elem x :all true)
    :else (lit x)))

(defn- run
  "Run a grammar element at a position."
  [x cs pos]
  ((:run x) cs pos))

(defn- class-set
  "Expand a character class like 'a-zA-Z_' into a set of characters.
  A '-' that is first or last stands for itself."
  [spec]
  (let [spec (vec (str spec))
        size (count spec)]
    (loop [i 0 acc #{}]
      (cond
        (>= i size) acc
        (and (< (+ i 2) size) (= \- (nth spec (inc i))))
        (recur (+ i 3)
          (into acc
            (map clojure.core/char
              (range (int (nth spec i)) (inc (int (nth spec (+ i 2))))))))
        :else (recur (inc i) (conj acc (nth spec i)))))))

(defn chars
  "Match one character that is in the class."
  [spec]
  (let [cset (class-set spec)]
    (assoc
      (elem
        (fn [cs pos]
          (when (contains? cset (nth cs pos nil))
            (inc pos)))
        cset false)
      :class cset)))

(defn none
  "Match one character that is not in the class."
  [spec]
  (let [cset (conj (class-set spec) nil)]
    (assoc
      (elem
        (fn [cs pos]
          (when-not (contains? cset (nth cs pos nil))
            (inc pos)))
        :all false)
      :class-not cset)))

(defn- join-heads [a b]
  (if (or (= :all a) (= :all b)) :all (into a b)))

(defn cat
  "Match each element in sequence."
  [& xs]
  (let [ms (mapv matcher xs)
        fs (mapv :run ms)
        size (count fs)
        [f1 f2 f3 f4] fs
        [heads empty] (loop [ms ms heads #{}]
                        (if (empty? ms)
                          [heads true]
                          (let [m (first ms)
                                heads (join-heads heads (:first m))]
                            (if (:empty m)
                              (recur (rest ms) heads)
                              [heads false]))))]
    (elem
      (case size
        1 f1
        2 (fn [cs pos]
            (when-let [pos (f1 cs pos)]
              (f2 cs pos)))
        3 (fn [cs pos]
            (when-let [pos (f1 cs pos)]
              (when-let [pos (f2 cs pos)]
                (f3 cs pos))))
        4 (fn [cs pos]
            (when-let [pos (f1 cs pos)]
              (when-let [pos (f2 cs pos)]
                (when-let [pos (f3 cs pos)]
                  (f4 cs pos)))))
        (fn [cs pos]
          (loop [i 0 pos pos]
            (if (= i size)
              pos
              (when-let [end ((nth fs i) cs pos)]
                (recur (inc i) end))))))
      heads empty)))

(defn alt
  "Match the first element that matches (ordered choice)."
  [& xs]
  (let [ms (mapv matcher xs)
        fs (mapv :run ms)
        size (count fs)
        [f1 f2 f3 f4] fs]
    (elem
      (case size
        0 (fn [cs pos] nil)
        1 f1
        2 (fn [cs pos]
            (or (f1 cs pos) (f2 cs pos)))
        3 (fn [cs pos]
            (or (f1 cs pos) (f2 cs pos) (f3 cs pos)))
        4 (fn [cs pos]
            (or (f1 cs pos) (f2 cs pos) (f3 cs pos) (f4 cs pos)))
        (fn [cs pos]
          (loop [i 0]
            (when (< i size)
              (or ((nth fs i) cs pos)
                (recur (inc i)))))))
      (reduce join-heads #{} (map :first ms))
      (boolean (some :empty ms)))))

(defn rep
  "Match an element from 'low' to 'high' times, as many as possible."
  [low high x]
  (let [m (matcher x)
        f (:run m)]
    (elem
      (fn [cs pos]
        (loop [n 0 pos pos]
          (let [end (when (< n high) (f cs pos))]
            (if (and end (> end pos))
              (recur (inc n) end)
              (when (>= n low) pos)))))
      (:first m) (or (zero? low) (:empty m)))))

(defn opt
  "Match an element zero or one time."
  [x]
  (let [m (matcher x)
        f (:run m)]
    (elem
      (fn [cs pos]
        (or (f cs pos) pos))
      (:first m) true)))

(defn star
  "Match an element zero or more times. A character class is matched in a
  loop of its own, since that is most of what a scanner does."
  [x]
  (let [m (matcher x)
        f (:run m)
        cset (:class m)
        cnot (:class-not m)]
    (elem
      (cond
        cset (fn [cs pos]
               (loop [pos pos]
                 (if (contains? cset (nth cs pos nil))
                   (recur (inc pos))
                   pos)))
        cnot (fn [cs pos]
               (loop [pos pos]
                 (if (contains? cnot (nth cs pos nil))
                   pos
                   (recur (inc pos)))))
        :else (fn [cs pos]
                (loop [pos pos]
                  (let [end (f cs pos)]
                    (if (and end (> end pos))
                      (recur end)
                      pos)))))
      (:first m) true)))

(defn plus
  "Match an element one or more times."
  [x]
  (let [m (matcher x)]
    (cat m (star m))))

(defn ahead
  "Match nothing, and only when the element matches here."
  [x]
  (let [f (:run (matcher x))]
    (elem
      (fn [cs pos]
        (when (f cs pos)
          pos))
      #{} true)))

(defn nope
  "Match nothing, and only when the element does not match here."
  [x]
  (let [f (:run (matcher x))]
    (elem
      (fn [cs pos]
        (when-not (f cs pos)
          pos))
      #{} true)))

(def ^:private eof
  "Match nothing, and only at the end of the input."
  (elem
    (fn [cs pos]
      (when (>= pos (count cs))
        pos))
    #{} true))

(defn dispatch
  "Like `alt`, but pick the elements to try by looking at the next
  character, using what each element knows about how it starts."
  [& xs]
  (let [ms (mapv matcher xs)
        pick (fn [c]
               (:run
                 (apply alt
                   (filter #(or (:empty %1)
                              (= :all (:first %1))
                              (contains? (:first %1) c))
                     ms))))
        heads (reduce into #{} (filter set? (map :first ms)))
        table (zipmap heads (map pick heads))
        other (pick nil)]
    (elem
      (fn [cs pos]
        ((get table (nth cs pos nil) other) cs pos))
      :all false)))


;;-----------------------------------------------------------------------------
;; Token grammar
;;-----------------------------------------------------------------------------

(def ^:private space " \t\n\u000B\f\r")    ; Whitespace characters

(def any   (none "\n\r\u0085  ")) ; Any character but a line ending
(def alph  (chars "a-zA-Z"))               ; Alpha
(def anum  (chars "a-zA-Z0-9"))            ; Alphanumeric
(def digit (chars "0-9"))                  ; Digit
(def word  (chars "a-zA-Z0-9_"))           ; Word character
(def sign  (opt (chars "-+")))             ; Optional number sign

;; Symbols

(def symw  (cat alph (star anum) (star (cat \- (plus anum)))))
(def keyw  (cat \: symw))                  ; Keyword
(def ysym  (alt (cat symw (opt (chars "+?!"))) \_))
(def nspc  (cat symw (plus (cat "::" symw))))
(def fsym  (cat symw (star (cat "::" symw)) \/ ysym))  ; Qualified symbol
(def jsym  (cat \~ (plus word)))           ; Java interop symbol
(def psym  (cat (alt fsym ysym jsym) \())   ; Symbol followed by paren
(def dsym  (cat symw \=))                  ; Symbol with default
(def vsym  (alt (cat \$ symw)              ; Variable lookup symbol
             (cat \$ (nope word))))
(def ssym  (alt "$$" (cat \$ \#) \$))        ; Special symbols
(def asym  (cat \* symw))                  ; Alias symbol
(def splt  (cat ysym \*))                  ; Splat symbol
(def csym  (plus (chars "-a-zA-Z0-9_*+?!<=>$")))  ; Clojure symbol
(def narg  (cat (chars "_%") (plus digit)))       ; Numbered argument

;; Numbers

(def inum  (cat sign (alt \0 (cat (chars "1-9") (star digit)))))
(def fnum  (cat inum \. (plus digit) (opt (cat (chars "eE") inum))))
(def fbig  (alt (cat fnum \M) (cat inum (opt \.) \M)))
(def hnum  (cat sign "0x" (plus (chars "0-9a-fA-F"))))
(def onum  (cat sign "0o" (plus (chars "0-7"))))
(def rnum  (cat sign (plus digit) \/ (plus digit)))
(def bnum  (cat sign
             (alt (cat (chars "2-9") \r)
               (cat (chars "12") digit \r)
               (cat \3 (chars "0-6") \r))
             (plus anum)))
(def ibig  (cat inum \N))
(def snum  (cat "\\\\" (alt "Inf" "-Inf" "NaN")))
(def xnum  (alt fbig fnum hnum onum rnum bnum ibig inum snum))
(def mnum  (cat xnum                       ; Maybe a number
             (opt (cat \. digit))
             (star (none (str ":.,])}" space)))))  ; Rest of malformed token

;; Operators

(def xsym  (cat (chars "=!") \~ (opt \~))) ; Special operators (=~ etc)
(def osym  (alt "=>" "//" "**"             ; Operator symbol
             (cat (chars "=<>!") \=)
             (rep 1 2 \%)
             (rep 2 3 (chars "&|"))
             xsym
             (rep 1 3 \.)
             (chars "-+*/<>")))
(def dotn  (cat \. (opt \-) (plus digit))) ; Dot operator followed by number
(def ukey  (cat word                       ; Word with an inner underscore
             (star (cat (nope (cat \_ word)) word))
             \_ (plus word)))
(def dots  (cat \. ukey))                  ; Dot operator word with _ allowed
(def dotx  (cat \.                         ; Special dot operators
             (alt \( (rep 1 2 \?) (rep 1 2 \!) "++" "--" (chars "#@")
               (cat \$ (nope word)) ">>>" \>)))

;; Colon chain calls

(def kword (cat (chars "a-zA-Z_") (star (chars "-a-zA-Z0-9_"))))
(def kname (cat (opt \~) kword (opt (chars "+?!"))))
(def knsp  (cat alph (star (chars "-a-zA-Z0-9"))))
(def khead (alt (cat (opt \$) kword)
             (cat sign (plus digit) (opt (cat \. (plus digit))))
             (chars ")]}")
             (cat \.
               (alt (cat (plus anum) (plus (cat \_ (plus anum))))
                 (plus digit) \# "--" "++" (rep 1 2 \?) (rep 1 2 \!)))))
(def kcall (cat (opt \.) \:
             (alt (cat knsp (star (cat "::" knsp)) \/ kname)
               kname)))
(def ksym  (cat khead (plus kcall) (opt \*)))

;; Strings

(declare code form dstr)

(defn- nested-code [cs pos] (run code cs pos))
(defn- nested-form [cs pos] (run form cs pos))
(defn- nested-dstr [cs pos] (run dstr cs pos))

;; A doubled quote is taken as an escaped quote only when another quote
;; follows it, since otherwise it has to end the string.

(def sstr  (cat \'                         ; Single quoted string
             (star (alt (cat "''" (ahead (cat (star (none "'")) \')))
                     (none "'")))
             \'))

(def fstr  (cat \"                         ; Double quoted string, flat
             (star (alt (cat \\ any) (none "\\\"")))
             \"))

;; A double quoted string can hold code in '$(...)' and '$name(...)', and
;; that code can hold parens and strings to any depth. The string ends at the
;; first quote that is not inside such code.
;;
;; The token is text that is still escaped, so a string inside the code is
;; written either bare ("...") or with escaped quotes (\"...\").

(def epair (alt (cat \\ any) (none "\"")))     ; One escaped string character
(def estr  (cat "\\\""                         ; String with escaped quotes
             (star (alt (cat "\\\\" epair)
                     (cat (nope "\\\"") epair)))
             "\\\""))
(def code  (cat \(                             ; Balanced parens, escaped
             (star (alt nested-code nested-dstr estr sstr "\\\\"
                     (none "()\"")))
             \)))
(def dstr  (cat \"                             ; Double quoted string
             (star (alt (cat \\ any)
                     (cat \$ (opt symw) code)
                     (none "\\\"")))
             \"))

;; Other tokens

(def ccom  (cat \; (star any) (alt \newline eof)))    ; Clojure comment
(def icom  (cat \\ fstr))                  ; Inline comment
(def xref  (cat \*                         ; Expression reference
             (plus (alt (cat \( (star (none ")")) \))
                     (none (str ",])}(" space))))))
(def quot  "\\'")                          ; Quote token
(def char  (cat "\\\\"                     ; Character token
             (alt "newline" "space" "tab" "formfeed" "backspace" "return"
               any)))
(def regx  (cat \/                         ; Regular expression
             (alt (cat \\ any) (none (str "\\/" space)))
             (star (alt (cat \\ any) (none "\\/\n")))
             \/))
(def spec  \@)                             ; Special token
(def anon  "\\(")                          ; Anonymous fn start
(def sett  "\\{")                          ; Set start
(def ends  (cat (chars ")]}") \*))         ; Collection or call splat ending

;; The first rule that matches makes the token, so the order matters.

(def token
  (dispatch ccom icom xref
    ksym quot keyw psym fsym nspc mnum char regx xsym dsym vsym ssym asym
    splt csym narg dotn dots spec dotx osym anon sett
    dstr sstr
    ends any))

(defn tokenize
  "Split a YS expression string into a vector of raw token strings.
  Whitespace characters are tokens too, except for line endings."
  [expr]
  (let [cs (vec expr)
        size (count cs)
        token (:run token)]
    (loop [pos 0 tokens []]
      (if (>= pos size)
        tokens
        (if-let [end (token cs pos)]
          (recur (long end) (conj tokens (subs expr pos end)))
          (recur (inc pos) tokens))))))

(defn dq-string?
  "Return true when the whole string is one double quoted string token."
  [string]
  (let [cs (vec string)]
    (= (count cs) (run dstr cs 0))))


;;-----------------------------------------------------------------------------
;; String interpolation grammar
;;-----------------------------------------------------------------------------

;; These rules match the content of a string after it was unescaped.

(def form  (cat \(                         ; Balanced parens
             (star (alt nested-form nested-dstr sstr (none "()")))
             \)))

(def interpolation
  [[:braced (cat "${" symw \})]            ; ${name}
   [:called (cat \$ symw form)]            ; $name(...)
   [:symbol (cat \$ symw)]                 ; $name
   [:form (cat \$ form)]])                 ; $(...)

(defn- interpolation-at
  "Return the kind and end position of the interpolation at a position."
  [cs pos]
  (some (fn [[kind m]]
          (when-let [end (run m cs pos)]
            [kind end]))
    interpolation))

(defn interpolation-parts
  "Split the content of an interpolated string into a vector of [kind text]
  parts. The kinds are :text, :braced, :called, :symbol and :form. An
  escaped '\\$' is left in the text."
  [string]
  (let [cs (vec string)
        size (count cs)
        text (fn [parts from to]
               (if (< from to)
                 (conj parts [:text (subs string from to)])
                 parts))]
    (loop [pos 0 from 0 parts []]
      (if (>= pos size)
        (text parts from pos)
        (if-let [[kind end] (when (= \$ (nth cs pos))
                              (interpolation-at cs pos))]
          (recur (long end) (long end)
            (conj (text parts from pos) [kind (subs string pos end)]))
          (recur
            (if (and (= \\ (nth cs pos))
                  (= \$ (nth cs (inc pos) nil)))
              (+ pos 2)
              (inc pos))
            from parts))))))
