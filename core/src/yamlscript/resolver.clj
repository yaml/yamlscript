;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.resolver is responsible for tagging each node in the YAML
;; node tree.
;;
;; The tags used by YS are:
;;
;; YAML 1.2 Core Schema tags ('!!' -> 'tag:yaml.org,2002:'):
;; * !!map - YAML mapping
;; * !!seq - YAML sequence
;; * !!str - YAML string scalar
;; * !!int - YAML integer scalar
;; * !!float - YAML floating point scalar
;; * !!bool - YAML boolean scalar
;; * !!null - YAML null scalar
;;
;; Mode tags:
;; * ! - Toggle between code and data mode
;; * !!ys - Code mode
;;   * !code - Code mode (deprecated)
;; * !!ys: - Data mode
;;   * !data - Data mode (deprecated)
;; * !bare - Bare mode
;; * !clj - Raw Clojure code
;;
;; Method tags:
;; * !method - Call method on pair value
;; * !method* - Apply method on pair value sequence
;; * !method: - Call method on pair value & toggle mode
;; * !method*: - Apply method on pair value sequence & toggle mode
;;
;; Data mode node type keys:
;; * :map - YAML mapping
;; * :seq - YAML sequence
;; * :str - YAML string scalar
;; * :int - YAML integer scalar
;; * :flt - YAML floating point scalar
;; * :bln - YAML boolean scalar
;; * :nil - YAML null scalar
;;
;; Code mode (data mode tags, plus):
;; * :xmap - YS expression mapping - each pair creates form
;; * :fmap - YS forms mapping - every node is a form
;; * :cmap - YS code mapping - map where each node is a form
;; * :cseq - YS code sequence - seq where each node is a form
;; * :expr - YS expression scalar
;; * :xstr - YS expression string (w/ interpolation)
;;
;; The resolver transforms the keys of the YS special forms:
;;
;; * :def  - 'foo ='
;; * :defn - 'defn foo(...)'
;; # XXX Maybe :form should be :fexp??
;; * :form - 'foo(...) |' - key is entire form (so is value)
;; * :cmap - 'foo !: <block-map>'
;; * :cseq - 'foo !: <block-seq>'

(ns yamlscript.resolver
  (:require
   [clojure.set :as set]
   [clojure.string :as str]
   [yamlscript.common]
   [yamlscript.util :as util]
   [yamlscript.lex :as re])
  (:refer-clojure :exclude [resolve]))

(declare
  resolve-code-node
  resolve-code-value-node
  resolve-data-node
  resolve-data-node-top
  resolve-bare-node
  check-code-top-preamble-forms

  resolve-data-mapping
  resolve-data-sequence
  resolve-data-scalar
  resolve-data-alias

  resolve-code-value-mapping
  resolve-code-value-sequence

  resolve-bare-mapping
  resolve-bare-sequence
  resolve-bare-scalar)

(defn resolve-node
  "Resolve one composed node using the requested YAMLScript mode."
  [node mode]
  (case mode
    :bare (resolve-bare-node node)
    :data (resolve-data-node node)
    :data-top (resolve-data-node-top node)
    :code-value (resolve-code-value-node node)
    :code (resolve-code-node node)))

(defn resolve
  "Walk YAML tree and tag all nodes according to YS rules."
  [node]
  (let [mode (:+ node)
        node (dissoc node :+)]
    (case mode
      "code" (resolve-node (check-code-top-preamble-forms node) :code)
      "data" (resolve-node node :data-top)
      "bare" (resolve-node node :bare))))


;; ----------------------------------------------------------------------------
;; Generic helpers:
;; ----------------------------------------------------------------------------
(defn node-kind
  "Return the broad YAML node kind for a composed node."
  [node]
  (condf node
    :%  :map
    :%% :map
    :-  :seq
    :-- :seq
    :*  :ali
    :val))

(def re-int #"(?:0o[0-7]+|0x[0-9a-fA-F]+|[-+]?[0-9]+)")
(def re-float #"[-+]?(\.[0-9]+|[0-9]+(\.[0-9]*)?)([eE][-+]?[0-9]+)?")
(def re-bool #"(?:true|True|TRUE|false|False|FALSE)")
(def re-null #"(?:~|null|Null|NULL|)")
(def re-inf-nan #"(?:[-+]?(?:\.inf|\.Inf|\.INF)|\.nan|\.NaN|\.NAN)")
(def re-keyword re/keyw)
(def re-call-tag (re/re #"(?::?(?:$fsym|$ysym)\*?)+:?"))
#_(re-matches re-call-tag ":bar:zoo")

(defn check-double-colon-with-tag
  "Move a trailing double-colon mode marker onto the value tag."
  [key val]
  (let [key-text (:= key)
        val-tag (:! val)
        [key val] (if (and
                        key-text val-tag
                        (re-find #":$" key-text)
                        (re-find #"^\w" val-tag))
                    (if (re-find #":$" val-tag)
                      (util/die "Tag '!" val-tag
                        "' can't end with ':' after '::' key")
                      [(assoc key := (str/replace key-text #"\s*:$" ""))
                       (assoc val :! (str val-tag ":"))])
                    [key val])]
    [key val]))

;; Only called in data mode
(defn check-conditional-pair
  "Resolve :? pairs with truey semantics and :?? pairs with non-nil semantics."
  [key val]
  (let [key-text (:= key)]
    (if-let [suffix (when key-text (re-find #":\?\??$" key-text))]
      (if (:! val)
        (util/die "Can't specify tag on value of '" suffix "' pair")
        (let [key (assoc key := (str/replace key-text #"\s*:\?\??$" ""))
              key (assoc key :|? (if (= suffix ":??") :some :truey))
              ;; Mark value for code mode like check-mode-swap does
              val (assoc val :! "")]
          [key val]))
      (if (and key-text (re-find #":[!@#$%^&*_=+-/.,;~<>]$" key-text))
        (util/die (str
               "Invalid key suffix in '" key-text "'.\n"
               "Quote the key if you meant it as a string literal."))
        [key val]))))

(defn check-mode-swap
  "Detect data/code mode swaps encoded in mapping keys."
  [key val]
  (let [[key val] (check-double-colon-with-tag key val)
        key-text (:= key)]
    (if (and key-text (re-find #":$" key-text))
      (if (re-find #"::$" key-text)
        (let [key (assoc key := (str/replace key-text #"\s*::$" ""))]
          [key val])
        (if (:! val)
          (util/die "Can't specify tag on value of '::' pair")
          (let [key (assoc key := (str/replace key-text #"\s*:$" ""))
                val (assoc val :! "")]
            [key val])))
      [key val])))

(defn compact-code-key?
  "Return true when a plain mapping key starts with compact code syntax."
  [key-text]
  (and key-text
    (> (count key-text) 2)
    (str/starts-with? key-text "::")))

(defn compact-assignment-key?
  "Return true when a compact code key contains an assignment."
  [key-text]
  (and (compact-code-key? key-text)
    (re-matches re/defk (subs key-text 2))))

(defn die-compact-assignment
  "Reject a redundant compact assignment with its canonical spelling."
  [key-text]
  (util/die "Compact assignment '" key-text
    ":' is not allowed; use '" (subs key-text 2) ":' instead"))

(defn die-compact-code-pair
  "Reject compact code syntax outside a top-level data preamble."
  [key-text]
  (util/die "Compact code pair '" key-text
    ":' is only allowed in a data-mode preamble"))

(defn check-code-preamble-key
  "Reject data-preamble-only forms while resolving code mode."
  [key]
  (when-let [key-text (:= key)]
    (cond
      (= key-text ":")
      (util/die "Standalone '::' is only allowed in data mode")

      (compact-assignment-key? key-text)
      (die-compact-assignment key-text)

      (compact-code-key? key-text)
      (die-compact-code-pair key-text)))
  key)

(defn check-code-top-preamble-forms
  "Reject data-preamble-only forms at the top level of code mode."
  [node]
  (doseq [[key _] (partition 2 (or (:% node) (:%% node)))]
    (check-code-preamble-key key))
  node)

(defn check-data-compact-key
  "Reject compact code syntax that is not consumed by the preamble."
  [key]
  (when-let [key-text (:= key)]
    (when (compact-code-key? key-text)
      (if (compact-assignment-key? key-text)
        (die-compact-assignment key-text)
        (die-compact-code-pair key-text))))
  key)

(defn check-code-value-mode
  "Detect the code-value mode marker encoded in a mapping key."
  [key val]
  (let [key-text (:= key)
        base (when key-text
               (str/replace key-text #"\s*::$" ""))
        swap? (and key-text
                (re-find #"::$" key-text)
                (not (str/blank? base)))]
    (when (and swap?
            (not (contains? #{:map :seq} (node-kind val))))
      (util/die "Code-value mode requires a mapping or sequence"))
    [(if swap? (assoc key := base) key) val swap?]))

(defn check-yaml-core-tag
  "Validate an explicit YAML core tag against a scalar value."
  [tag value]
  (case tag
    :str :str
    :int (if (re-matches re-int value) :int :ERR)
    :flt (if (re-matches re-float value) :flt :ERR)
    :bln (if (re-matches re-bool value) :bln :ERR)
    :nil (if (re-matches re-null value) :nil :ERR)
    :map :map
    :seq :seq
    nil))

(defn resolve-plain-scalar
  "Infer the YAML core scalar type for an untagged plain scalar."
  [node]
  (let [val (:= node)]
    (condp re-matches val
      re-int :int
      re-float :flt
      re-inf-nan :flt
      re-bool :bln
      re-null :nil
      re-keyword :key
      :str)))

(defn tagp
  "Format an internal tag name for human-facing diagnostics."
  [tag]
  (when tag
    (str "!" (str/replace tag #"^tag:yaml.org,2002:" "!"))))


;; ----------------------------------------------------------------------------
;; Taggers for code mode pairs:
;; ----------------------------------------------------------------------------
(defn tag-str
  "Recognize the code-mode string-literal pair form."
  [[key val]]
  (when-lets [str (or (:xstr key) (:str key))
              _ (= "" (:expr val))]
    [{:str str} nil]))

(defn tag-fn
  "Recognize a code-mode anonymous fn pair key."
  [[{key :expr} val]]
  (when (and key (re-matches re/afnk key))
    [{:fn key} val]))

(defn tag-def
  "Recognize a code-mode definition pair key."
  [[{key :expr} val]]
  (when (and key (re-matches re/defk key))
    [{:def key} val]))

(defn tag-defn
  "Recognize a code-mode defn pair key."
  [[{key :expr} val]]
  (when (and key (re-matches re/dfnk key))
    [{:defn key} val]))

(defn tag-fmap
  "Recognize a code-mode mapping whose value is a form map."
  [[key val]]
  (when-lets [key-str (:expr key)
              _ (or
                  (re-find #" +%$" key-str)
                  (= "cond" key-str)
                  (re-matches #"cond[fp] .+" key-str)
                  (re-matches #"case .+" key-str))
              _ (contains? val :xmap)
              key (assoc key :expr (str/replace key-str #" +%$" ""))
              val (set/rename-keys val {:xmap :fmap})]
    [key val]))

(defn tag-form
  "Recognize a code-mode scalar key that represents a whole form."
  [[key val]]
  (when-lets [_ (contains? key :expr)
              _ (some val [:expr :str :xstr :xmap])]
    (let [key (if (re-find #" +\|$" (:expr key))
                {:form (assoc key :expr (str/replace (:expr key) #" +\|$" ""))}
                key)]
      [key val])))


;; ----------------------------------------------------------------------------
;; Dispatchers for code mode:
;; ----------------------------------------------------------------------------

(defn resolve-code-pair
  "Resolve one mapping pair while in code mode."
  [key val]
  (let [key-text (:= key)
        _ (when (compact-assignment-key? key-text)
            (die-compact-assignment key-text))
        ; assert key is scalar
        [key val code-value?] (check-code-value-mode key val)
        [key val] (if code-value?
                    [key val]
                    (check-mode-swap key val))
        pair [(resolve-code-node key)
              ((if code-value?
                 resolve-code-value-node
                 resolve-code-node) val)]]
    ((some-fn
       tag-str
       tag-fn
       tag-def
       tag-defn
       tag-fmap
       tag-form
       identity) pair)))

(defn resolve-code-mapping
  "Resolve a YAML mapping as a code-mode expression mapping."
  [node]
  (when (:%% node)
    (util/die "Flow mappings not allowed in code mode"))
  (let [anchor (:& node)
        node {:xmap (vec
                       (mapcat
                         (fn [[key val]] (resolve-code-pair key val))
                         (partition 2 (:% node))))}
        node (if anchor (assoc node :& anchor) node)]
    (if-lets [[key val] (:xmap node)
              key-str (:expr key)
              _ (re-matches re/dfnk key-str)]
      {:defn [key val]}
      node)))

(defn resolve-code-sequence
  "Reject plain YAML sequences in code mode."
  [_]
  (util/die "Sequences (block and flow) not allowed in code mode"))

(def plus-esc #"^\+\ *[\`\!\@\#\%\&\*\-\{\[\|\:\'\"\,\?\>]")
(def colon-esc #"^:[\`\!\@\#\%\&\*\{\[\|\'\"\?\>]")
(defn resolve-code-scalar
  "Resolve a scalar as a code-mode expression or string."
  [node type style]
  (if type
    (set/rename-keys node {style type})
    (let [val (style node)]
      (case style
        := (let [ ;; Remove leading escape character from value
                 node (if (or (re-find plus-esc val)
                              (re-find colon-esc val))
                        (assoc node := (subs val 1))
                        node)]
             (set/rename-keys node {style :expr}))
        :$ (set/rename-keys node {style :xstr})
        :' (set/rename-keys node {style :str})
        :| (set/rename-keys node {style :xstr})
        :> (util/die "Folded scalars not allowed in code mode")
        ,  (util/die "Scalar has unknown style")))))

(defn resolve-code-alias
  "Resolve an alias reference while in code mode."
  [node]
  (set/rename-keys node {:* :Ali}))

(defn resolve-code-node
  "Resolve nodes recursively in 'yaml' mode"
  [node]
  (let [kind (node-kind node)
        tag (:! node)
        style (some #(when (%1 node) %1) [:= :$ :' :| :>])
        value (get node style)
        node (dissoc node :!)
        check (fn [type value]
                (let [type (check-yaml-core-tag type value)]
                  (if (= type :ERR)
                    (util/die "Invalid value for code mode scalar with tag "
                      (tagp tag) ": '" value "'")
                    type)))]

    (cond
      (nil? tag)
      (case kind
        :val (resolve-code-scalar node nil style)
        :map (resolve-code-mapping node)
        :seq (resolve-code-sequence node)
        :ali (resolve-code-alias node))
      ,
      ;; !clj is handled specially here, marking the node with :clj (raw Clojure
      ;; code) instead of a function call. In v1 we should use something else
      ;; like !!clj or !:clj.
      (and (= tag "clj") (= :val kind))
      (resolve-code-scalar node :clj style)
      ,
      (some #{"" "data"} [tag])
      (case kind
        :map (resolve-data-mapping node)
        :seq (resolve-data-sequence node)
        :val (resolve-data-node node)
        :ali (resolve-data-alias node))
      ,
      (= "bare" tag)
      (case kind
        :map (resolve-bare-mapping node)
        :seq (resolve-bare-sequence node)
        :val (resolve-bare-node node))
      ,
      (and tag (re-matches re-call-tag tag))
      (if (str/ends-with? tag ":")
        (assoc (resolve-data-node node) :! (subs tag 0 (dec (count tag))))
        (assoc (resolve-code-node node) :! tag))
      ,
      (re-find #"^tag:yaml.org,2002:" tag)
      (case kind
        :map (if (= tag "tag:yaml.org,2002:map")
               (resolve-bare-mapping node)
               (util/die "Invalid tag for code mode mapping: " (tagp tag)))
        :seq (if (= tag "tag:yaml.org,2002:seq")
               (resolve-bare-sequence node)
               (util/die "Invalid tag for code mode sequence: " (tagp tag)))
        :val (case tag
               "tag:yaml.org,2002:str"
               (resolve-bare-scalar node :str style)
               "tag:yaml.org,2002:int"
               (resolve-bare-scalar node (check :int value) style)
               "tag:yaml.org,2002:float"
               (resolve-bare-scalar node (check :flt value) style)
               "tag:yaml.org,2002:bool"
               (resolve-bare-scalar node (check :bln value) style)
               "tag:yaml.org,2002:null"
               (resolve-bare-scalar node (check :nil value) style)
               "tag:yaml.org,2002:map"
               (util/die "Invalid tag for code mode scalar: " (tagp tag))
               "tag:yaml.org,2002:seq"
               (util/die "Invalid tag for code mode scalar: " (tagp tag))))
      ,
      :else (util/die "Invalid tag for code mode node: " (tagp tag)))))

;; ----------------------------------------------------------------------------
;; Dispatchers for code-value mode:
;; ----------------------------------------------------------------------------

(defn resolve-code-value-mapping
  "Resolve a mapping with data keys and code values."
  [node]
  (resolve-data-mapping node :code-value))

(defn resolve-code-value-sequence
  "Resolve a sequence whose elements are code values."
  [node]
  (let [sequence
        {:seq (map resolve-code-value-node
                (or (:- node) (:-- node)))}]
    (if-let [anchor (:& node)]
      (assoc sequence :& anchor)
      sequence)))

(defn resolve-code-value-node
  "Resolve collection structure as data and its values as code."
  [node]
  (let [kind (node-kind node)
        tag (:! node)
        node (dissoc node :!)]
    (cond
      (nil? tag)
      (case kind
        :val (resolve-code-node node)
        :map (resolve-code-value-mapping node)
        :seq (resolve-code-value-sequence node)
        :ali (resolve-code-alias node))
      ,
      (some #{"" "data"} [tag])
      (resolve-data-node node)
      ,
      (= "code" tag)
      (resolve-code-node node)
      ,
      (and tag (re-matches re-call-tag tag))
      (if (str/ends-with? tag ":")
        (assoc (resolve-data-node node) :! (subs tag 0 (dec (count tag))))
        (assoc (resolve-code-value-node node) :! tag))
      ,
      :else
      (resolve-code-node (assoc node :! tag)))))

;; ----------------------------------------------------------------------------
;; Dispatchers for data mode:
;; ----------------------------------------------------------------------------

(defn resolve-data-mapping
  "Resolve a YAML mapping while preserving data-mode shape."
  ([node]
   (resolve-data-mapping node :data))
  ([node value-mode]
   (let [nodes (or (:% node) (:%% node))
         merge (some #(re-matches #"<<\s*:?" %1)
                 (remove nil?  (map := (keys (apply hash-map nodes)))))
         default-resolver (case value-mode
                            :code-value resolve-code-value-node
                            :data resolve-data-node)
         mapping
         {:map
          (vec (mapcat
                 (fn [[key val]]
                   (let [_ (check-data-compact-key key)
                         [key val code-value?]
                         (check-code-value-mode key val)
                         okey key
                         conditional? (and (not code-value?)
                                        (when-let [text (:= key)]
                                          (re-find #":\?\??$" text)))
                         [key val] (if code-value?
                                     [key val]
                                     (check-conditional-pair key val))
                         [key val] (if code-value?
                                     [key val]
                                     (check-mode-swap key val))
                         key-str (:= key)
                         value-resolver (if code-value?
                                          resolve-code-value-node
                                          default-resolver)
                         [key val]
                         (cond
                           (and key-str (re-matches re/defk key-str))
                           [{:def key-str}
                            ((if code-value?
                               resolve-code-value-node
                               resolve-code-node) val)]
                           (and key-str
                             (re-matches #":.*[^-\w].*" key-str))
                           [(resolve-code-node key)
                            (cond
                              code-value?
                              (resolve-code-value-node val)
                              (str/ends-with? (:= okey) ":")
                              (resolve-data-node (dissoc val :!))
                              :else
                              (resolve-code-node val))]
                           :else
                           [(resolve-data-node key)
                            ((if conditional?
                               resolve-data-node
                               value-resolver) val)])
                         key (if (and key-str (= key-str "<<"))
                               {:key ":-<<"}
                               key)]
                     [key val]))
                 (partition 2 nodes)))}
         mapping (if-let [anchor (:& node)]
                   (assoc mapping :& anchor)
                   mapping)
         mapping (if merge (assoc mapping :! "+merge") mapping)]
     (with-meta mapping {:yamlscript/data true}))))

(defn resolve-data-sequence
  "Resolve a YAML sequence while preserving data-mode shape."
  [node]
  (let [sequence
        {:seq (map resolve-data-node
                (or (:- node) (:-- node)))}]
    (with-meta
      (if-let [anchor (:& node)]
        (assoc sequence :& anchor)
        sequence)
      {:yamlscript/data true})))

(defn resolve-data-scalar
  "Resolve a scalar according to data-mode YAML typing rules."
  [node type style]
  (set/rename-keys node {style type}))

(defn resolve-data-alias
  "Resolve an alias reference while in data mode."
  [node]
  (set/rename-keys node {:* :Ali}))

(defn resolve-data-node
  "Resolve nodes recursively in 'yaml' mode"
  [node]
  (let [kind (node-kind node)
        tag (:! node)
        style (some #(when (%1 node) %1) [:= :$ :' :| :>])
        value (get node style)
        node (dissoc node :!)
        check (fn [type value]
                (let [type (check-yaml-core-tag type value)]
                  (if (= type :ERR)
                    (util/die "Invalid value for data mode scalar with tag "
                      (tagp tag) ": '" value "'")
                    type)))]
    (cond
      (nil? tag)
      (case kind
        :val (resolve-data-scalar node
               (if (= style :=) (resolve-plain-scalar node) :str)
               style)
        :map (resolve-data-mapping node)
        :seq (resolve-data-sequence node)
        :ali (resolve-data-alias node))
      ,
      (some #{"" "code"} [tag])
      (case kind
        :map (resolve-code-mapping node)
        :seq (resolve-code-sequence node)
        :val (resolve-code-node node)
        :ali (resolve-code-alias node))
      ,
      (and tag (re-matches re-call-tag tag))
      (if (str/ends-with? tag ":")
        (assoc (resolve-code-node node) :! (subs tag 0 (dec (count tag))))
        (assoc (resolve-data-node node) :! tag))
      ,
      (= "bare" tag)
      (case kind
        :map (resolve-bare-mapping node)
        :seq (resolve-bare-sequence node)
        :val (resolve-bare-node node))
      ,
      (re-find #"^tag:yaml.org,2002:" tag)
      (case kind
        :map (if (= tag "tag:yaml.org,2002:map")
               (resolve-bare-mapping node)
               (util/die "Invalid tag for data mode mapping: " (tagp tag)))
        :seq (if (= tag "tag:yaml.org,2002:seq")
               (resolve-bare-sequence node)
               (util/die "Invalid tag for data mode sequence: " (tagp tag)))
        :val (case tag
               "tag:yaml.org,2002:str"
               (resolve-bare-scalar node :str style)
               "tag:yaml.org,2002:int"
               (resolve-bare-scalar node (check :int value) style)
               "tag:yaml.org,2002:float"
               (resolve-bare-scalar node (check :flt value) style)
               "tag:yaml.org,2002:bool"
               (resolve-bare-scalar node (check :bln value) style)
               "tag:yaml.org,2002:null"
               (resolve-bare-scalar node (check :nil value) style)
               (util/die "Invalid tag for data mode scalar: " (tagp tag))))
      ,
      :else (util/die "Invalid tag for data mode node: " (tagp tag)))))

(defn data-preamble-pair?
  "Return true when a mapping pair belongs to a data-mode preamble."
  [[key _]]
  (let [key-text (:= key)]
    (or
      (some #{":" "=>"} [key-text])
      (and key-text (re-matches re/defk key-text))
      (compact-code-key? key-text))))

(defn resolve-data-preamble-pair
  "Resolve one top-level data preamble pair as code."
  [[key val]]
  (let [key-text (:= key)]
    (cond
      (some #{":" "=>"} [key-text])
      (let [val (resolve-code-node val)]
        (or (:xmap val) [{:expr "=>"} val]))

      (compact-code-key? key-text)
      (resolve-code-pair (assoc key := (subs key-text 2)) val)

      :else
      (resolve-code-pair key val))))

(defn resolve-data-node-top
  "Resolve a top data-mode node, including its code preamble."
  [node]
  (if-let [nodes (or (:% node) (:%% node))]
    (let [node-key (if (:% node) :% :%%)
          pairs (mapv vec (partition 2 nodes))
          _ (doseq [[key _] pairs
                    :let [key-text (:= key)]
                    :when (compact-assignment-key? key-text)]
              (die-compact-assignment key-text))
          [preamble data] (split-with data-preamble-pair? pairs)]
      (if (seq preamble)
        (let [code (vec (mapcat resolve-data-preamble-pair preamble))
              data-node (assoc node node-key (vec (mapcat identity data)))
              data-map (:map (resolve-data-node data-node))]
          (with-meta
            {:map (vec (concat
                         [{:expr "=>"} {:xmap code}]
                         data-map))}
            {:yamlscript/data true}))
        (resolve-data-node node)))
    (if-lets [list (or (:- node) (:-- node))
              key-str (get-in list [0 :% 0 :=])
              _ (= "=>" key-str)
              [first & rest] list]
      {:seq (cons (resolve-code-mapping first)
              (map resolve-data-node rest))}
      (resolve-data-node node))))


;; ----------------------------------------------------------------------------
;; Dispatchers for bare mode:
;; ----------------------------------------------------------------------------
(defn resolve-bare-mapping
  "Resolve a mapping as ordinary YAML without YS code behavior."
  [node]
  (let [nodes (or (:% node) (:%% node))
        nodes2 (map-indexed
                 (fn [index item]
                   (if (and (even? index)
                         (= item {:= "<<"}))
                     {:key ":-<<"}
                     item))
                 nodes)
        merge (not= nodes nodes2)
        mapping {:map (vec (map resolve-bare-node nodes2))}
        mapping (if-let [anchor (:& node)]
                  (assoc mapping :& anchor)
                  mapping)
        mapping (if merge (assoc mapping :! "+merge") mapping)]
    mapping))

(defn resolve-bare-sequence
  "Resolve a sequence as ordinary YAML without YS code behavior."
  [node]
  (let [sequence
        {:seq (map resolve-bare-node
                (or (:- node) (:-- node)))}]
    (if-let [anchor (:& node)]
      (assoc sequence :& anchor)
      sequence)))

(defn resolve-bare-scalar
  "Resolve a scalar as ordinary YAML without YS code behavior."
  [node type style]
  (set/rename-keys node {style type}))

(defn resolve-bare-alias
  "Resolve an alias reference while in bare YAML mode."
  [node]
  (set/rename-keys node {:* :ali}))

(defn resolve-bare-node
  "Resolve nodes recursively in 'bare' mode"
  [node]
  (let [kind (node-kind node)
        tag (:! node)
        style (some #(when (%1 node) %1) [:= :$ :' :| :>])
        value (get node style)
        node (dissoc node :!)
        check (fn [type value]
                (let [type (check-yaml-core-tag type value)]
                  (if (= type :ERR)
                    (util/die "Invalid value for bare mode scalar with tag "
                      (tagp tag) ": '" value "'")
                    type)))]
    (cond
      (nil? tag)
      (case kind
        :val (resolve-bare-scalar node
               (if (= style :=) (resolve-plain-scalar node) :str)
               style)
        :map (resolve-bare-mapping node)
        :seq (resolve-bare-sequence node)
        :ali (resolve-bare-alias node))
      ,
      (re-find #"^tag:yaml.org,2002:" tag)
      (case kind
        :map (if (= tag "tag:yaml.org,2002:map")
               (resolve-bare-mapping node)
               (util/die "Invalid tag for bare mode mapping: " (tagp tag)))
        :seq (if (= tag "tag:yaml.org,2002:seq")
               (resolve-bare-sequence node)
               (util/die "Invalid tag for bare mode sequence: " (tagp tag)))
        :val (case tag
               "tag:yaml.org,2002:str"
               (resolve-bare-scalar node :str style)
               "tag:yaml.org,2002:int"
               (resolve-bare-scalar node (check :int value) style)
               "tag:yaml.org,2002:float"
               (resolve-bare-scalar node (check :flt value) style)
               "tag:yaml.org,2002:bool"
               (resolve-bare-scalar node (check :bln value) style)
               "tag:yaml.org,2002:null"
               (resolve-bare-scalar node (check :nil value) style)
               (util/die "Invalid tag for bare mode scalar: " (tagp tag))))
      ,
      :else (util/die "Invalid tag for bare mode node: " (tagp tag)))))

(comment
  )
