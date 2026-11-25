;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.manifest namespace is the single source of truth for what
;; the YS runtime injects into user code. It is consumed by
;; yamlscript.init/init (for babashka and JVM Clojure), by yamlscript.runtime
;; (for the SCI contexts inside the ys binary) and by the Glojure runtime.
;; It is data plus the few functions that read it.
;;
;; The namespaces are named by their yamlscript.* implementation. User code
;; only ever sees the ys.v0.* and ys.v1.* layers over them (see
;; yamlscript.layer). `defaults` rewrites the shared data below into the
;; config map of one major version, and yamlscript.v0.manifest and
;; yamlscript.v1.manifest hold those maps (edited where a major differs)
;; in their `config` var, which `config` here looks up by name, so that
;; shared code can read the surface of a major version without depending
;; on its umbrella.

(ns yamlscript.manifest)

;; The standard library namespaces that exist as ys.v0.X and ys.v1.X
;; layers over yamlscript.X.
(def layers
  '[clj csv debug dwim ext fs http io ipc json pods pprint std taptest
    util yaml ys])

(defn umbrella
  "The umbrella namespace symbol of a major version: ys.v0, ys.v1."
  [major]
  (symbol (str "ys.v" major)))

(defn- rewrite [names form]
  (cond
    (symbol? form) (get names form form)
    (vector? form) (mapv #(rewrite names %1) form)
    (seq? form) (apply list (map #(rewrite names %1) form))
    (map? form) (into {} (map (fn [[k v]]
                                [(rewrite names k) (rewrite names v)]))
                  form)
    :else form))

(defn layered
  "Rewrite every yamlscript.X layer namespace symbol in form to the
  umbrella's ys.vN.X. A nil umbrella leaves form alone."
  [umbrella form]
  (if umbrella
    (rewrite
      (into {}
        (map (fn [layer]
               [(symbol (str "yamlscript." layer))
                (symbol (str umbrella "." layer))]))
        layers)
      form)
    form))

;; Namespaces whose vars are referred into the user's namespace.
;; :all means every public var. Order matters: later wins on conflict.
(def refers
  '[[yamlscript.std :all]
    [yamlscript.dwim :all]
    [yamlscript.util [condf]]
    [yamlscript.debug [DBG PPP TTT WWW XXX YYY ZZZ]]])

;; Runtime variables. yamlscript.init/init refers these from yamlscript.global and
;; binds them; the ys runtime provides SCI dynamic vars of the same names.
(def runtime-vars
  '[_ ARGS ARGV CWD DIR ENV FILE INC PUN RUN VERSION])

;; clojure.core functions that SCI does not provide but babashka and JVM
;; Clojure do. The ys runtime adds these to its clojure.core; yamlscript.init/init
;; leaves them alone.
(def sci-core-extras
  '[abs infinite? parse-double parse-long parse-uuid random-uuid NaN?])

;; Host clojure.core functions that are not part of the YS core surface.
(def hidden-core
  '[compile file-seq flush line-seq load-file load-reader newline
    pr prn printf println read-line slurp spit])

;; clojure.core functions overridden by the ys runtime with YS behavior.
(def runtime-overrides
  '[load use])

;; Namespaces that some Clojure runtimes lack (glojure bundles neither
;; the clojure.* ones nor the babashka.fs backend that yamlscript.fs and
;; yamlscript.taptest pull in). The umbrellas require them via a guarded
;; loop and only refer exports from the ones that loaded.
(def optional-nses
  '[clojure.java.io
    clojure.math
    clojure.pprint
    clojure.set
    clojure.tools.cli
    yamlscript.fs
    yamlscript.taptest])

;; Public modules provided by the YS runtime. They are loaded only by an
;; explicit use. The values are their internal host namespaces.
(def modules
  '{ys.std     yamlscript.std
    ys.clj     yamlscript.clj
    ys.ys      yamlscript.ys
    ys.cli     clojure.tools.cli
    ys.csv     yamlscript.csv
    ys.ext     yamlscript.ext
    ys.fs      yamlscript.fs
    ys.http    yamlscript.http
    ys.io      yamlscript.io
    ys.ipc     yamlscript.ipc
    ys.json    yamlscript.json
    ys.math    clojure.math
    ys.pods    yamlscript.pods
    ys.pprint  yamlscript.pprint
    ys.set     clojure.set
    ys.str     clojure.string
    ys.walk    clojure.walk
    ys.yaml    yamlscript.yaml
    ys.taptest yamlscript.taptest})

(defn exported-syms
  "Return the set of symbols that init refers into the user namespace
  for a (layered) refers vector. Namespaces this runtime could not load
  contribute nothing."
  [refers]
  (into #{}
    (mapcat (fn [[ns-sym syms]]
              (when (find-ns ns-sym)
                (if (= :all syms)
                  (keys (ns-publics ns-sym))
                  syms))))
    refers))

;; The per major version configs. Each key holds the data above rewritten
;; for that major (see `defaults`), plus:
;;
;;   :umbrella-modules  the public modules that the umbrella import
;;                      (`use: v0`, `use: v1`) aliases to their short names
;;   :auto-aliases      the aliases every user namespace starts with
;;                      (alias symbol to namespace symbol)
;; The config maps are found by name rather than through a registry that
;; the yamlscript.vN.manifest namespaces fill when they load: the Glojure
;; AOT build snapshots var values and runs no load time side effects, so
;; such a registry is empty inside a Gloat binary.
(defn config
  "The config map of a major version: the config var of its
  yamlscript.vN.manifest namespace. Dies when that namespace cannot load
  (a v0 only runtime asked for v1)."
  [major]
  (let [ns-sym (symbol (str "yamlscript.v" major ".manifest"))]
    (or (try
          (when-not (find-ns ns-sym)
            (require ns-sym))
          (some-> (ns-resolve ns-sym 'config) deref)
          (catch Exception _ nil))
      (throw
        (ex-info (str "v" major " is not supported by this runtime")
          {:major major})))))

(defn umbrella-major
  "The major version an umbrella import names (v0 and ys.v0 give 0),
  or nil for any other module symbol."
  [module]
  (when (symbol? module)
    (when-let [[_ major] (re-matches #"(?:ys\.)?v(\d+)" (str module))]
      (read-string major))))

(defn defaults
  "The config map of a major version derived from the shared data:
  every yamlscript.X layer name rewritten to the umbrella's ys.vN.X.
  yamlscript.vN.manifest holds this map, edited where vN differs."
  [major]
  (let [umbrella (umbrella major)
        layered* (fn [form] (layered umbrella form))]
    {:major major
     :umbrella umbrella
     :refers (layered* refers)
     :modules (layered* modules)
     :optional-nses (layered* optional-nses)
     :ys-ns (layered* 'yamlscript.ys)
     :runtime-vars runtime-vars
     :hidden-core hidden-core
     :runtime-overrides runtime-overrides
     :sci-core-extras sci-core-extras
     :umbrella-modules (set (keys modules))
     :auto-aliases {}}))

(comment
  )
