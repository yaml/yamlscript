;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.runtime namespace builds the SCI contexts that evaluate
;; the Clojure emitted by the YAMLScript compiler: one context per major
;; version this build supports (see yamlscript.version/supported-majors),
;; made of the shared parts below plus that major's yamlscript.vN.runtime
;; config. eval-string selects the context of the stream's major version.

(ns yamlscript.runtime
  (:require
   [yamlscript.imports :as imports]
   ;; The yamlscript.* stdlib namespaces resolve these backend libraries
   ;; lazily (so that limited Clojure runtimes can load them), but the ys
   ;; runtime must have them AOT compiled into the native binaries, so
   ;; require them eagerly here:
   [babashka.http-client]
   [babashka.process]
   [clj-yaml.core]
   [clojure.data.json]
   [flatland.ordered.map]
   ,
   [clojure.java.io :as io]
   [clojure.math]
   [clojure.pprint]
   [clojure.set]
   [clojure.string :as str]
   [clojure.tools.cli]
   [clojure.walk]
   ; [clojure.zip]
   [sci.core :as sci]
   [sci.ctx-store :as sci-store]
   [yamlscript.externals :as externals]
   [ys.v0]
   [ys.v1]
   [yamlscript.common :as common]
   [yamlscript.debug]
   [yamlscript.deps :as deps]
   [yamlscript.engine :as engine]
   [yamlscript.version :as version]
   [yamlscript.manifest :as manifest]
   [yamlscript.re :as re]
   [yamlscript.util :as util]
   [yamlscript.v0.runtime]
   [yamlscript.v1.runtime]
   [yamlscript.clj]
   [yamlscript.csv]
   [yamlscript.dwim]
   [yamlscript.ext]
   [yamlscript.fs]
   [yamlscript.http]
   [yamlscript.io]
   [yamlscript.ipc]
   [yamlscript.json]
   [yamlscript.pods]
   [yamlscript.pprint]
   [yamlscript.std]
   [yamlscript.taptest]
   [yamlscript.yaml]
   [yamlscript.bridge])
  (:import
   [java.net InetAddress UnknownHostException]))

;; The version of this ys build (its track, v0 or v1):
(def ys-version version/version)

(def ARGS (sci/new-dynamic-var 'ARGS [] {:ns engine/main-ns}))
(def ARGV (sci/new-dynamic-var 'ARGV [] {:ns engine/main-ns}))
(def CWD (sci/new-dynamic-var 'CWD nil {:ns engine/main-ns}))
(def DIR (sci/new-dynamic-var 'DIR nil {:ns engine/main-ns}))
(def INC (sci/new-dynamic-var 'INC [] {:ns engine/main-ns}))
(def RUN (sci/new-dynamic-var 'RUN {} {:ns engine/main-ns}))

;; The SCI engine configs of the major versions this build supports (see
;; yamlscript.v0.runtime): :major, :manifest (the portable config from
;; yamlscript.vN.manifest), :namespaces, :aliases and :auto-use.
(def configs
  (select-keys {0 yamlscript.v0.runtime/config
                1 yamlscript.v1.runtime/config}
    version/supported-majors))

(defn config
  "The SCI engine config of a major version this build supports."
  [major]
  (or (get configs major)
    (util/die (str "v" major " is not supported by this ys"))))

;; Define the clojure.core namespace that is referenced into all namespaces
;; of a major's context. The exported vars come from that major's manifest
;; config so the SCI runtime and ys.vN/init (babashka, JVM Clojure) always
;; expose the same set.
(defn clojure-core-ns [major]
  (let [{exports :refers extras-syms :sci-core-extras}
        (:manifest (config major))

        core {;; Runtime variables
              '_ engine/_
              'ARGS ARGS
              'ARGV ARGV
              'CWD CWD
              'DIR DIR
              'ENV engine/ENV
              'FILE engine/FILE
              'INC INC
              'PUN engine/PUN
              'RUN RUN
              'VERSION (version/version-of major)

              ;; clojure.core functions overridden by YS
              'load (sci/copy-var yamlscript.bridge/load-file nil)
              'use (sci/copy-var yamlscript.bridge/use nil)}

        ;; clojure.core functions not added by SCI
        extras (-> (ns-publics 'clojure.core)
                 (select-keys extras-syms)
                 (update-vals #(sci/copy-var* %1 nil)))

        ;; The manifest exports (ys.vN.std, ys.vN.dwim, condf, debug fns...)
        refers (reduce
                 (fn [m [ns-sym syms]]
                   (let [publics (ns-publics ns-sym)
                         publics (if (= :all syms)
                                   publics
                                   (select-keys publics syms))]
                     (merge m (update-vals publics
                                #(sci/copy-var* %1 nil)))))
                 {} exports)]
    (merge core extras refers)))

(def cli-namespace
  (sci/copy-ns clojure.tools.cli (sci/create-ns 'cli)))

(defn- unsupported-require-deps [& _]
  (throw
    (ex-info "clojurestar.deps is unavailable under the ys runtime" {})))

(defmacro guarded-require-deps [& _]
  '(clojurestar.deps/require-deps*))

;; The stub that lets `ys -T clj+` output (emitted for every major) run
;; under the ys runtime, so it is part of every context.
(def clojurestar-deps-namespace
  (let [target (sci/create-ns 'clojurestar.deps)]
    {'require-deps
     (sci/copy-var guarded-require-deps target {:name 'require-deps})
     'require-deps*
     (sci/copy-var unsupported-require-deps target
       {:name 'require-deps*})}))
(def math-namespace
  (sci/copy-ns clojure.math (sci/create-ns 'math)))
(def set-namespace
  (sci/copy-ns clojure.set (sci/create-ns 'set)))
(def str-namespace
  (sci/copy-ns clojure.string (sci/create-ns 'str)))
(def walk-namespace
  (sci/copy-ns clojure.walk (sci/create-ns 'walk)))
;; The standard library namespaces are copied into SCI three times: the
;; yamlscript.* implementations (macro expansions of the stdlib macros
;; resolve those directly) and the ys.v0.* and ys.v1.* layers that user
;; code names (see yamlscript.layer). The display names stay the short
;; module names so errors and printed vars read as before.
(def layer-displays
  '{clj clj
    csv csv
    debug nil
    dwim nil
    ext ys.ext
    fs fs
    http http
    io io
    ipc ipc
    json json
    pods pods
    pprint pprint
    std std
    taptest ys.taptest
    util nil
    yaml yaml
    ys nil})

(defn- copy-namespace
  "SCI copies of the public vars of a host namespace."
  [ns-sym display]
  (let [sci-ns (sci/create-ns (or display ns-sym))]
    (update-vals (ns-publics ns-sym) #(sci/copy-var* %1 sci-ns))))

(defn- stdlib-namespaces
  "SCI copies of the stdlib namespaces under prefix (yamlscript, ys.v0...)."
  [prefix]
  (into {}
    (for [[layer display] layer-displays
          :let [ns-sym (symbol (str prefix "." layer))]]
      [ns-sym (copy-namespace ns-sym display)])))

(def base-namespaces
  (stdlib-namespaces 'yamlscript))

(def layer-namespaces
  (apply merge
    (map #(stdlib-namespaces (manifest/umbrella %1))
      version/supported-majors)))

;; The SCI copies of the host namespaces that user code can reach.
(def host-namespaces
  (merge
    base-namespaces
    layer-namespaces
    {'clojure.tools.cli cli-namespace
     'clojure.math math-namespace
     'clojure.set set-namespace
     'clojure.string str-namespace
     'clojure.walk walk-namespace}))

;; No-op ys.v0 and ys.v1 namespaces so that code compiled with `ys -T clj`
;; (which starts with `(ns main (:require ys.vN))` and `(ys.vN/init)`) also
;; runs under the ys runtime, where everything is already set up. Each
;; carries its own track's VERSION.
(def umbrella-namespaces
  (into {}
    (for [major version/supported-majors]
      [(manifest/umbrella major)
       {'init (fn [& _] nil)
        'VERSION (version/version-of major)}])))

(defn namespaces
  "The SCI namespaces of a major's context: the shared ones plus the
  config's own namespaces."
  [major]
  (merge
    {'main {}
     'clojure.core (clojure-core-ns major)}

    ;; The stdlib implementations and their per version layers
    base-namespaces
    layer-namespaces
    umbrella-namespaces

    ;; SCI-runtime-only namespaces
    {'clojurestar.deps clojurestar-deps-namespace}
    (:namespaces (config major))))

(defn load-fn
  "The SCI load fn of a major's context: load a bundled public module of
  that major or delegate to the source loader."
  [major]
  (let [modules (:modules (:manifest (config major)))]
    (fn [{:keys [ctx namespace] :as options}]
      (if-let [target (get modules namespace)]
        (do
          (sci/add-namespace! ctx namespace (host-namespaces target))
          {:file (str "<built-in:" namespace ">")})
        (deps/load-fn options)))))

(defn classes-map
  "Build SCI class lookup entries from fully qualified class symbols."
  [class-symbols]
  (loop [[class-symbol & class-symbols] class-symbols
         m '{}]
    (if class-symbol
      (let [symbol (-> class-symbol
                     str
                     (str/replace #".*\." "")
                     symbol)
            class (eval class-symbol)]
        (recur class-symbols (assoc m
                               symbol class
                               class-symbol class)))
      m)))

(def classes
  (classes-map
    '[clojure.lang.Atom
      clojure.lang.Fn
      clojure.lang.Keyword
      clojure.lang.Numbers
      clojure.lang.Range
      clojure.lang.Seqable
      clojure.lang.Sequential
      clojure.lang.Symbol

      java.io.File

      java.lang.Boolean
      java.lang.Byte
      java.lang.Character
      java.lang.Class
      java.lang.Double
      java.lang.Error
      java.lang.Exception
      java.lang.Float
      java.lang.Integer
      java.lang.Long
      java.lang.Math
      java.lang.Number
      java.lang.Object
      java.lang.Process
      java.lang.Runtime
      java.lang.String
      java.lang.System
      java.lang.Thread
      java.lang.Throwable

      java.math.BigDecimal
      java.math.BigInteger

      java.security.MessageDigest

      java.util.regex.Pattern]))

(declare eval-string)

(defn init-context
  "A new SCI context for a major version."
  [major]
  (let [ctx (sci/init
              {:namespaces (namespaces major)
               ;; The config's aliases (core for clojure.core) hold in
               ;; every namespace of the context:
               :ns-aliases (:aliases (config major))
               :classes classes
               :features #{:clj}
               :load-fn (load-fn major)})]
    (doseq [sym (:hidden-core (:manifest (config major)))]
      (sci/eval-string* ctx
        (str "(ns-unmap 'clojure.core '" sym ")")))
    (sci/intern ctx 'clojure.core 'eval-string
      (fn [& args] (apply eval-string args)))
    ctx))

(defn fresh-contexts
  "A new context for every supported major, keyed by major."
  []
  (into {}
    (map (fn [major] [major (init-context major)]))
    version/supported-majors))

;; One context per supported major, all built at load time so that the
;; native image bakes them in.
(def contexts (atom (fresh-contexts)))

(defn context
  "The context of a major version this build supports."
  [major]
  (or (get @contexts major)
    (util/die (str "v" major " is not supported by this ys"))))

(reset! engine/sci-ctx (context version/api-version))
(reset! yamlscript.global/input-hook (fn [] @sci/in))
(reset! yamlscript.global/output-hook (fn [] @sci/out))
(reset! yamlscript.global/error-hook (fn [] @sci/err))

(defn- normalize-os
  "Return the stable YS name for the host operating system."
  [os-name]
  (let [os-name (str/lower-case (or os-name ""))]
    (cond
      (str/includes? os-name "linux") "linux"
      (str/includes? os-name "mac") "macos"
      (str/includes? os-name "windows") "windows"
      :else "unknown")))

(defn- normalize-arch
  "Return the stable YS name for the host architecture."
  [arch]
  (let [arch (str/lower-case (or arch ""))]
    (case arch
      ("amd64" "x86_64") "x86_64"
      ("aarch64" "arm64") "aarch64"
      (if (seq arch) arch "unknown"))))

(defn- get-hostname
  "Return the system hostname when it can be determined."
  []
  (or
    (try
      (not-empty (.getHostName (InetAddress/getLocalHost)))
      (catch UnknownHostException _ nil)
      (catch SecurityException _ nil))
    (not-empty (System/getenv "HOSTNAME"))
    (not-empty (System/getenv "COMPUTERNAME"))))

(defn get-runtime-info
  "Return runtime version and platform information for YS code of a
  major version (the stream's by default)."
  ([] (get-runtime-info (engine/stream-major)))
  ([major]
   {:args (common/get-cmd-args)
    :arch (normalize-arch (System/getProperty "os.arch"))
    :bin (common/get-cmd-bin)
    :hostname (get-hostname)
    :os (normalize-os (System/getProperty "os.name"))
    :pid (common/get-cmd-pid)
    :versions {:clojure "1.12.0"
               ;; TODO Add graalvm and other versions
               :sci (->>
                      (io/resource "SCI_VERSION")
                      slurp
                      str/trim-newline)
               :yamlscript (version/version-of major)}
    :yspath (common/get-cmd-path)}))

(defn- eval-expression-documents
  "Evaluate the documents of a `ys -e` stream, applying the major's
  umbrella import (`use v0`, `use v1`) to the documents marked
  :auto-use before their first expression."
  [ctx auto-use documents]
  (sci-store/with-ctx ctx
  (sci/binding [sci/ns engine/main-ns]
    (reduce
      (fn [_ {:keys [code] :as document}]
        (let [reader (sci/reader code)]
          (loop [result nil]
            (let [form (sci/parse-next ctx reader)]
              (if (= :sci.core/eof form)
                result
                (do
                  (when (and (:auto-use document)
                          (imports/expression-imports? form))
                    (sci/eval-form ctx (list 'use auto-use)))
                  (recur (sci/eval-form ctx form))))))))
      nil documents))))

(defn eval-string
  "Evaluate generated Clojure code in the SCI context of the stream's
  major version."
  ([clj]
   (eval-string clj @sci/file))

  ([clj file]
   (eval-string clj file []))

  ([clj file args]
   (eval-string clj file args nil))

  ([clj file args documents]
   (sci/alter-var-root sci/out (constantly *out*))
   (sci/alter-var-root sci/err (constantly *err*))
   (sci/alter-var-root sci/in (constantly *in*))

   (let [major (engine/stream-major)
         ctx (context major)
         clj (str/trim-newline clj)
         file (common/abspath (or file "NO-NAME"))]
     (reset! engine/sci-ctx ctx)
     (if (= "" clj)
       ""
       (sci/binding
        [sci/in *in*
         sci/out *out*
         sci/err *err*
         sci/file file
         ARGS (vec
                (map #(cond
                        (re-matches re/xnum %1)
                        (read-string (str/replace %1 #"^([-+]?)0o"
                                       (str "$1" "0")))
                        ,
                        (re-matches re/keyw %1)
                        (keyword (subs %1 1))
                        :else %1)
                  args))
         ARGV args
         RUN (get-runtime-info major)
         CWD (str (yamlscript.fs/cwd))
         DIR (common/dirname file)
         engine/ENV (into {} (System/getenv))
         engine/FILE file
         INC (common/get-yspath file)]
         (let [result (if (seq documents)
                        (eval-expression-documents
                          ctx (:auto-use (config major)) documents)
                        (:val (sci/eval-string+
                                ctx clj {:ns engine/main-ns})))]
           (externals/unload-pods)
           (shutdown-agents)
           result))))))

(comment
  )
