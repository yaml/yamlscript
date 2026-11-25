;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.cli library compiles into the `ys` command line binary for
;; YS.

(ns yamlscript.cli
  (:gen-class)
  (:require
   [babashka.fs :as fs]
   [babashka.process :refer [check process]]
   [clj-yaml.core :as yaml]
   [clojure.data.csv :as csv]
   [clojure.data.json :as json]
   [clojure.java.io :as io]
   [clojure.pprint :as pp]
   [clojure.set :as set]
   [clojure.string :as str]
   [clojure.stacktrace]
   [clojure.tools.cli :as cli]
   [yamlscript.common]
   [yamlscript.global :as global :refer [env]]
   [yamlscript.compiler :as compiler]
   [yamlscript.engine :as engine]
   [yamlscript.runtime :as runtime]
   [yamlscript.util.install :as util]
   [yamlscript.util.compile :as build]
   [yamlscript.util-platform :as util-platform]
   [yamlscript.version :as version])
  (:refer-clojure))

(def yamlscript-version version/version)

(def testing (atom false))

;; ----------------------------------------------------------------------------
(defn in-repl []
  (some #(and
           (= "clojure.main$repl" (.getClassName ^StackTraceElement %1))
           (= "doInvoke" (.getMethodName ^StackTraceElement %1)))
    (.getStackTrace (Thread/currentThread))))

(defn exit [n]
  (if (or (in-repl) @testing)
    (str "*** exit " n " ***")
    (System/exit n)))

(defn err [e]
  (let [prefix @engine/error-msg-prefix
        msg (if (instance? Throwable e)
              (:cause (Throwable->map e))
              e)]
    (engine/reset-error-msg-prefix!)
    (binding [*out* *err*]
      (print prefix)
      (if (and (:stack-trace @engine/opts) (instance? Throwable e))
        (do
          (clojure.stacktrace/print-stack-trace e)
          (flush))
        (println (str/replace msg "java.lang.Exception: " "")))))
  (exit 1))

(defn todo [s & _]
  (err (str "--" s " not implemented yet.")))

;; ----------------------------------------------------------------------------
;; Data output formats for --load:
(def to-fmts #{"json" "yaml" "csv" "tsv" "edn"})
;; Code targets for --compile:
(def to-code-fmts build/targets)

(def stages
  {"parse" true
   "compose" true
   "resolve" true
   "build" true
   "transform" true
   "construct" true
   "print" true})

;; See https://clojure.github.io/tools.cli/#clojure.tools.cli/parse-opts
(def cli-options
  [;
   ["-e" "--eval YSEXPR"
    "Evaluate a YS expression
                             multiple -e values are joined by newline"
    :default []
    :update-fn conj
    :multi true]
   ["-l" "--load"
    "Output the (compact) JSON of YS evaluation"]
   ["-f" "--file FILE"
    "Explicitly indicate input file"]

   ["-c" "--compile"
    "Compile YS to source or an artifact"]

   ["-p" "--print"
    "Print the final evaluation result value"]
   ["-o" "--output FILE"
    "Output file for --load or --compile"]
   ["-s" "--stream"
    "Output all results from a multi-document stream"]

   ["-T" "--to FORMAT"
    (str "Output format for --load:\n"
      "                             json, yaml, csv, tsv, edn\n"
      "                           or target for --compile:\n"
      "                             bb, clj, clj+, bin, go, dir, lib, so,\n"
      "                             dylib, dll, h, js, html, wasm, serve")
    :validate
    [#(or (contains? to-fmts %1) (build/code-target? %1))
     (str "must be one of:\n"
       "  json, yaml, csv, tsv, edn (for --load)\n"
       "  bb, clj, clj+, bin, go, dir, lib, so, dylib, dll, h, js, html,"
       " wasm, serve (for --compile)")]]
   ["-J" "--json"
    "Output (pretty) JSON for --load"]
   ["-Y" "--yaml"
    "Output YAML for --load"]
   ["-U" "--unordered"
    "Mappings don't preserve key order (faster)"]

   ["-m" "--mode MODE"
    "Add a mode tag: code, data, or bare (for -e)"
    :validate
    [#(some #{%1} ["c" "code", "d" "data", "b" "bare"])
     (str "must be one of: c, code, d, data, b or bare")]]
   ["-C" "--clojure"
    "Treat input as Clojure code"]

   #_["-R" "--repl"
      "Start an interactive YS REPL"]
   #_["-N" "--nrepl"
      "Start a new nREPL server"]
   #_["-K" "--kill"
      "Stop the nREPL server"]

   ["-d" nil
    "Debug all compilation stages"
    :id :debug-stage
    :update-fn (fn [_] stages)]
   ["-D" "--debug-stage STAGE"
    "Debug a specific compilation stage:
                             parse, compose, resolve, build,
                             transform, construct, print
                           can be used multiple times"
    :default {}
    :update-fn #(if (= "all" %2) stages (assoc %1 %2 true))
    :multi true
    :validate
    [#(or (contains? stages %1) (= %1 "all"))
     (str "must be one of: "
       (str/join ", " (keys stages))
       " or all")]]
   ["-S" "--stack-trace"
    "Print full stack trace for errors"]
   ["-x" "--xtrace"
    "Print each expression before evaluation"]

   [nil "--install"
    "Install the libys shared library"]
   [nil "--upgrade"
    "Upgrade both ys and libys"]
   [nil "--install-m2"
    "Install the ys.v0 jars into ~/.m2"]

   [nil "--version"
    "Print version and exit"]
   ["-h" "--help"
    "Print this help and exit"]])

(defn do-error [errs]
  (let [errs (if (> (count errs) 1)
               (apply list "Error(s):" errs)
               errs)]
    (println (str (str/join "\n* " errs) "\n")))
  (exit 1))

(declare add-ys-mode-tag)

(defn run-installer [command]
  (util/run-installer (util-platform/context) command yamlscript-version))

(defn do-version []
  (println (str "YS (YAMLScript) " yamlscript-version)))

(def help-heading (str "
ys - The YS Command Line Tool - v" yamlscript-version "

Usage: ys [<option...>] [<file>]

Options:

"))

(defn do-help [help]
  (let [help (str/replace help #"^" help-heading)
        help (str/replace help #"\[\]" "  ")
        help (str/replace help #"\{\}" "  ")
        ;; Insert blank lines in help text
        help (str/replace help #"\n  (-[cmpTd])" "\n\n  $1")
        help (str/replace help #"\n  (.*--version)" "\n\n  $1")
        help (str/replace help #"\n  (.*--install)" "\n\n  $1")
        help (str/replace help #"    ([A-Z])" #(second %1))]
    (println help)))

(defn add-ecode-mode-tag
  "When we use 'ys -e' we don't want to require the leading !ys-0 (or
   !ys-1) tag. We can assume code mode (and the build's YS version) by
   default.
   We need to check if -m was used or if there is already a tag."
  [opts ecode]
  (let [mode (:mode opts)
        code (str/join ""
               [(cond
                  (or
                    (re-find #"(?m)^---\s" ecode)
                    (re-find
                      #"(?m)^(?:---\s+)?!(?:yamlscript/v0|YS-v0|ys-\d)"
                      ecode)
                    (:clojure opts))
                  ""
                  (or (= "c" mode) (= "code" mode))
                  (str "--- !" version/default-tag "\n")
                  (or (= "d" mode) (= "data" mode))
                  (str "--- !" version/default-tag ":\n")
                  (or (= "b" mode) (= "bare" mode))
                  "---\n"
                  (:load opts)
                  ""
                  :else
                  (str "--- !" version/default-tag "\n"))
                ecode])
        code (if (or (:clojure opts)
                   (re-find #"^---(?:[ \n]|$)" code))
               code
               (str "---\n" code))]
    code))

(defn get-code [opts]
  (let [file (get opts :file)
        f-code (when file
                 (str
                   (if (= "-" file)
                     (slurp *in*)
                     (slurp file))
                   "\n"))
        e-code (when (seq (:eval opts))
                 (str
                   (->> opts
                     :eval
                     (str/join "\n")
                     (#(if (not (re-find #"\n" %1))
                         (cond
                           (re-find #"^\.[\w\$]" %1)
                           (str (if (:stream opts)
                                  "stream()"
                                  "stream().last()") %1)
                           ,
                           (re-find #"^\:\w" %1)
                           , (str (if (:stream opts)
                                    "stream()"
                                    "stream().last()")
                               (str/replace %1 #"^:([-\w]+)" ".$1()"))
                           :else %1)
                         %1))
                     (add-ecode-mode-tag opts))
                   "\n"))
        opts (if (and e-code f-code)
               (assoc opts :load true)
               opts)
        _ (or e-code f-code
            (binding [*out* *err*]
              (println "Warning: No input found.")))
        code (str f-code e-code)
        file (or file "NO-NAME")]
    [code file (:load opts)
     (when e-code (count (re-seq #"\n" (or f-code ""))))]))

(defn compile-code [code opts]
  (if (:clojure opts)
    code
    (try
      (if (seq (:debug-stage opts))
        (compiler/compile-with-options code (:on-document opts))
        (compiler/compile code (:on-document opts)))
      (catch Exception e
        (engine/reset-error-msg-prefix! "Compile error: ")
        (err e)))))

(defn get-compiled-code [opts]
  (let [[code file load expression-line] (get-code opts)
        documents (atom [])
        opts (if (and expression-line (not (:compile opts))
                   (not (:clojure opts)))
               (assoc opts :on-document
                 #(swap! documents conj
                    (assoc % :auto-use (>= (:source-line %) expression-line))))
               opts)
        code (if code (compile-code code opts) "")]
    [code file load @documents]))

(def json-options
  {:escape-unicode false
   :escape-js-separators false
   :escape-slash false
   :key-fn (fn [x]
             (let [t (type x)]
               (if (contains? #{clojure.lang.Symbol
                                Double
                                Float
                                Integer
                                Long
                                String} t)
                 (str x)
                 (if (= t clojure.lang.Keyword)
                   (subs (str x) 1)
                   (throw (Exception.
                            (str "Unsupported key type '" t "'\n"
                              "Key = '" x "'")))))))})

(defn clojure-format [clojure formatter]
  (let [out (try
              (:out
               (check
                 (process {:in clojure
                           :out :string
                           :err *err*}
                   formatter)))
              (catch Exception e
                (engine/reset-error-msg-prefix!
                  (str "Compiler formatter error in '" formatter "':\n"))
                (err e)))]
    out))

(defn pretty-clojure [code]
  (str/trimr
    (let [code (compiler/pretty-format code)]
      (if (env "YS_FORMATTER")
        (let [formatter (env "YS_FORMATTER")]
          (if formatter
            (clojure-format code formatter)
            code))
        code))))

;; The -T bb/clj/clj+ headers are templates. {{ns}} is the umbrella
;; namespace (ys.v0 or ys.v1) and {{version}} that track's version; they
;; are filled in for the YS version of the compiled stream.
(def ys-header
  (str
    "(ns main (:require {{ns}}))\n"
    "({{ns}}/init)\n"))

;; The ys.v0 dependency that babashka can't provide as a builtin.
;; Keep the version in sync with v0/project.clj.
(def data-json-version "2.4.0")

;; Under babashka, use the ys.vN jar and its one non-builtin dependency
;; straight from ~/.m2 when they are there (no dependency resolution, no
;; java needed); otherwise fall back to add-deps, which fetches them from
;; Clojars (and shells out to java to do so).
(def ys-bb-header
  (str
    "(when (System/getProperty \"babashka.version\")\n"
    "  (let [m2 (str (System/getProperty \"user.home\")"
    " \"/.m2/repository/\")\n"
    "        jars [(str m2 \"org/yamlscript/{{ns}}/"
    "{{version}}/{{ns}}-{{version}}.jar\")\n"
    "              (str m2 \"org/clojure/data.json/"
    data-json-version "/data.json-" data-json-version ".jar\")]]\n"
    "    (if (every? #(.exists (java.io.File. %)) jars)\n"
    "      ((requiring-resolve 'babashka.classpath/add-classpath)\n"
    "       (clojure.string/join java.io.File/pathSeparator jars))\n"
    "      ((requiring-resolve 'babashka.deps/add-deps)\n"
    "       '{:deps {org.yamlscript/{{ns}} {:mvn/version \""
    "{{version}}\"}}}))))\n"))

;; Under JVM Clojure, resolve the ys.vN dependency at runtime with
;; Clojure 1.12's add-libs unless it is already on the classpath. The
;; The find-ns check also makes this a no-op under the ys runtime, where
;; ys.vN is built in. Script execution (unlike the REPL) provides
;; neither the DynamicClassLoader context that add-libs requires nor a
;; *repl* true binding, and requires later in the file resolve through
;; Compiler/LOADER, which was fixed when the file load began. So: install
;; a DynamicClassLoader, run add-libs, then require ys.vN through that
;; loader; the (ns main ...) require below is then already satisfied.
;; The whole fallback is (eval '...) quoted data so that analyzers
;; without these classes (the ys SCI runtime) and older Clojure versions
;; never see the interop forms (add-libs itself needs 1.12+).
(def ys-clj-header
  (str
    "(when-not (or (System/getProperty \"babashka.version\")\n"
    "              (System/getProperty \"jolt.version\"))\n"
    "  (or (find-ns '{{ns}})\n"
    "      (try (require '{{ns}}) true (catch Exception _ false))\n"
    "      (eval\n"
    "        '(let [t (Thread/currentThread)\n"
    "               cl (clojure.lang.DynamicClassLoader.\n"
    "                    (.getContextClassLoader t))]\n"
    "           (.setContextClassLoader t cl)\n"
    "           (with-bindings"
    " {(requiring-resolve 'clojure.core/*repl*) true}\n"
    "             ((requiring-resolve 'clojure.repl.deps/add-libs)\n"
    "              '{org.yamlscript/{{ns}} {:mvn/version \""
    "{{version}}\"}}))\n"
    "           (with-bindings {clojure.lang.Compiler/LOADER cl}\n"
    "             (require '{{ns}})\n"
    ;; The ys.vN backend libraries load lazily, which would resolve
    ;; through the original loader at run time and miss the add-libs
    ;; jars; load them here while the loader is bound:
    "             (doseq [lib '[flatland.ordered.map clj-yaml.core\n"
    "                           clojure.data.json clojure.data.csv\n"
    "                           babashka.process babashka.http-client]]\n"
    "               (try (require lib) (catch Throwable _))))))))\n"))

;; Resolve the ys.vN dependency through the dialect-neutral clojurestar.deps
;; API shared by compatible Clojure runtimes.
(def ys-clj-plus-header
  (str
    "(ns main (:require [clojurestar.deps :refer [require-deps]]))\n"
    "(when-not (find-ns '{{ns}})\n"
    "  (require-deps\n"
    "    [\"mvn:org.yamlscript/{{ns}}@{{version}}/{{ns}}\" :as {{ns}}]))\n"
    "({{ns}}/init)\n"))

(defn render-header
  "Fill a -T header template in for a YS major version."
  [template major]
  (-> template
    (str/replace "{{ns}}" (build/ys-ns major))
    (str/replace "{{version}}" (version/version-of major))))

(defn to-code-headers
  "The -T headers for a YS major version."
  [major]
  {"bb" (render-header (str ys-bb-header ys-header) major)
   "clj" (render-header (str ys-clj-header ys-header) major)
   "clj+" (render-header ys-clj-plus-header major)})

(defn stream-major
  "The YS major version of the stream just compiled."
  []
  (build/stream-major @global/stream-version))

(defn v0-bb-script?
  "Is the compiled output an executable babashka script file?"
  [opts]
  (boolean
    (and (:output opts)
      (= "bb" (:to opts)))))

(defn compiled-output [opts clojure]
  (if-let [deps-header (get (to-code-headers (stream-major)) (:to opts))]
    (str
      (when (v0-bb-script? opts)
        "#!/usr/bin/env bb\n")
      deps-header
      "\n" clojure)
    clojure))

(defn do-compile [opts args]
  (try
    (let [ctx (util-platform/context)
          _ (build/check-outputs! ctx opts)
          [code file _] (get-compiled-code opts)
          clojure (pretty-clojure code)]
      (if (build/gloat-targets (:to opts))
        (build/compile! ctx opts
          (build/gloat-source clojure (stream-major)) file (stream-major))
        (build/write-source! ctx opts (str (compiled-output opts clojure) "\n")))
      (flush)
      (System/exit 0))
    (catch Exception e (err e))))

(def line (str (str/join (repeat 80 "-")) "\n"))

(defn do-run [opts args]
  (try
    (let [[code file load documents] (get-compiled-code opts)
          _ (when (env "YS_SHOW_COMPILE")
              (eprint (str line (pretty-clojure code) "\n" line)))
          result (runtime/eval-string code file args documents)
          results (if (and (:stream opts) (or load
                                            (seq (:eval opts))))
                    @engine/stream-values
                    [result])]
      (if (:print opts)
        (pp/pprint result)
        (when (and load (not (= "" code)))
          (doall
            (for [result (remove nil? results)]
              (case (:to opts)
                "yaml" (println
                         (str
                           (when (> (count results) 1) "---\n")
                           (str/trim-newline
                             (yaml/generate-string
                               result
                               :dumper-options {:flow-style :block}))))
                "json" (json/pprint result json-options)
                "csv"  (println
                         (with-open [s (java.io.StringWriter.)]
                           (csv/write-csv s result :separator \,)
                           (str s)))
                "tsv"  (println
                         (with-open [s (java.io.StringWriter.)]
                           (csv/write-csv s result :separator \tab)
                           (str s)))
                "edn"  (pp/pprint result)
                ,      (println (json/write-str result json-options))))))))
    (catch Exception e
      (engine/reset-error-msg-prefix! "Error: ")
      (err e))))

(defn do-repl [opts]
  (todo "repl" opts))

(defn do-nrepl [opts args]
  (todo "nrepl" opts args))

(defn do-connect [opts args]
  (todo "connect" opts args))

(defn do-kill [opts args]
  (todo "kill" opts args))

(defn elide-empty [opts & keys]
  (reduce
    (fn [opts key]
      (if (empty? (key opts))
        (dissoc opts key)
        opts))
    opts keys))

(def env-opts
  #{:unordered :print :stack-trace :xtrace})

(defn do-default [opts args help]
  (if (or
        (:file opts)
        (seq (apply dissoc
               (elide-empty opts :eval :debug-stage)
               env-opts))
        (seq args))
    (do-run opts args)
    (do-help help)))

(defn mutex [opts keys]
  (let [omap (reduce #(if (%2 opts)
                        (assoc %1 %2 true)
                        %1) {} keys)]
    (when (> (count omap) 1)
      (let [[first second] (seq omap)
            first (str "--" (name (key first)))
            second (str "--" (name (key second)))]
        (str "Options " first " and " second
          " are mutually exclusive.")))))

(defn mutex1 [opts opt keys]
  (let [omap (reduce #(if (%2 opts)
                        (assoc %1 %2 true)
                        %1) {} keys)]
    (when (and (opt opts) (> (count omap) 0))
      (let [[second] (seq omap)
            first (str "--" (name opt))
            second (str "--" (name (key second)))]
        (str "Options " first " and " second
          " are mutually exclusive.")))))

(defn k2o [k]
  (str "--" (name k)))

(defn needs [opts opt keys]
  (when (and (opt opts) (not (some opts keys)))
    (let [first (str "--" (name opt))]
      (str "Option " first " requires "
        (if (= 1 (count keys))
          (k2o (clojure.core/first keys))
          " one of ...")))))

(def all-opts
  #{:run :load :eval
    :compile
    :print :output :stream
    :to :json :yaml :edn :unordered
    :mode :clojure
    ;:repl :nrepl :kill
    :debug-stage :stack-trace :xtrace
    :install :upgrade :install-m2
    :version :help})

(def action-opts
  #{:run :load :compile :install :upgrade :install-m2
    :repl :nrepl :kill
    :version :help})

(def eval-action-opts
  #{:run :load :compile})

(def format-opts
  #{:to :json :yaml :edn})

(def repl-opts
  #{:repl :nrepl :kill})

(def info-opts
  #{:version :help})

(defn to-code-conflict
  "A code target --to value conflicts with data output options."
  [opts]
  (when (build/code-target? (:to opts))
    (some
      (fn [key]
        (when (key opts)
          (str "Options --to=" (:to opts) " and --" (name key)
            " are mutually exclusive.")))
      [:clojure :load :json :yaml :edn :print])))

(defn validate-opts [opts]
  (let [opts (elide-empty opts :eval :debug-stage)]
    (or
      (some #(mutex1 opts % (set/difference all-opts #{% :stack-trace}))
        [:install :upgrade :install-m2])
      (mutex opts action-opts)
      (mutex opts format-opts)
      (mutex1 opts :help (set/difference all-opts #{:help}))
      (mutex1 opts :version (set/difference all-opts #{:version}))
      (mutex1 opts :mode (set/union info-opts repl-opts))
      (mutex1 opts :eval (set/difference action-opts eval-action-opts))
      (needs opts :mode #{:eval})
      (mutex1 opts :print (set/difference action-opts #{:run}))
      (mutex1 opts :to (set/difference action-opts #{:load :compile}))
      (to-code-conflict opts))))

(defn looks-like-expr [file]
  (when (and
          (string? file)
          (re-find #"(?:^(?:\ |(?:_?[.:]\w))|\ $|\(|:\ )" file))
    (if (fs/exists? file)
      (err (str "'" file "' looks like an expression,\n"
             "but is also the name of a file. Use --eval or -e."))
      true)))

(defn alpha-gate-error
  "The alpha gate message for these options, or nil. --help and --version
  work in every build, with or without YS_USE_UNSTABLE_VERSION."
  [opts]
  (when-not (or (:help opts) (:version opts))
    (version/alpha-gate-error)))

(defn do-main [opts args help error errs]
  (if error
    (do-error [(str "Error: " error)])
    (if (seq errs)
      (do-error errs)
      (if-let [error (alpha-gate-error opts)]
        (do-error [(str "Error: " error)])
        (condp #(%1 %2) opts
          :help (do-help help)
          :version (do-version)
          :install (run-installer :install)
          :upgrade (run-installer :upgrade)
          :install-m2 (run-installer :install-m2)
          :run (do-run opts args)
          :compile (do-compile opts args)
          :load (do-run opts args)
          :repl (do-repl opts)
          :connect (do-connect opts args)
          :kill (do-kill opts args)
          :nrepl (do-nrepl opts args)
          (do-run opts args))))))

(defn get-opts [argv]
  (let [orig argv
        file (first argv)
        [filed argv] (if (and file
                           (not (re-find #"^-." file))
                           (fs/exists? file)
                           (fs/regular-file? file))
                       [file (conj (rest argv) "--" file)]
                       [nil argv])
        [args argv] (split-with #(not= "--" %1) argv)
        [argv is--] (if (= "--" (first argv))
                      [(rest argv) true]
                      [argv false])
        options (cli/parse-opts args cli-options)
        {opts :options
         args :arguments
         help :summary
         errs :errors} options
        args (concat args argv)
        opts (if-not (seq orig) (assoc opts :help true) opts)
        error (validate-opts opts)
        opts (if (env "YS_FORMAT") (assoc opts :to (env "YS_FORMAT")) opts)
        opts (if (env "YS_LOAD") (assoc opts :load true) opts)
        opts (if (:json opts) (assoc opts :to "json") opts)
        opts (if (:yaml opts) (assoc opts :to "yaml") opts)
        opts (if (:edn opts) (assoc opts :to "edn") opts)
        opts (if (and (not (:mode opts)) (seq (:eval opts)))
               (assoc opts :mode "code") opts)

        opts (if (env "YS_OUTPUT")
               (assoc opts :output (env "YS_OUTPUT")) opts)
        out (:output opts)
        opts (if (env "YS_STREAM")
               (assoc opts :stream (env "YS_STREAM")) opts)
        opts (if (and
                   out (not (:compile opts))
                   (re-find #"\.(?:yml|yaml|json|csv|tsv|edn)$" out)
                   (not (:to opts)))
               (let [to (str/replace out #".*\.(\w+)$" "$1")
                     to (if (= "yml" to) "yaml" to)]
                 (assoc opts :to to))
               opts)
        ;; A data format --to implies --load; a code target --to implies
        ;; --compile:
        opts (if (contains? to-fmts (:to opts))
               (assoc opts :load true) opts)
        opts (if (build/code-target? (:to opts))
               (assoc opts :compile true) opts)
        opts (if (env "YS_PRINT") (assoc opts :print true) opts)
        opts (if (and (env "YS_PRINT_EVAL")
                   (seq (:eval opts))) (assoc opts :print true) opts)
        opts (if (env "YS_STACK_TRACE") (assoc opts :stack-trace true) opts)
        opts (if (env "YS_UNORDERED") (assoc opts :unordered true) opts)
        opts (if (env "YS_XTRACE") (assoc opts :xtrace true) opts)

        is-e (seq (:eval opts))
        [arg1 arg2] args
        [opts args] (if (and
                          (not (seq (:eval opts)))
                          (looks-like-expr arg1))
                      (let [opts (assoc opts
                                   :eval [arg1]
                                   :mode (or (:mode opts) "code")
                                   :load true
                                   :to (or (:to opts) "yaml"))
                            args (rest args)
                            [opts args] (if (and arg2
                                              (not is--)
                                              (not (re-find #"^-" arg2)))
                                          [(assoc opts :file arg2) (rest args)]
                                          [opts args])
                            file (or (:file opts)
                                   (when is-- "-"))
                            opts (if file
                                   (assoc opts :file file)
                                   opts)]
                        [opts args])
                      [opts args])
        file (:file opts)
        file (cond
               file file
               (and (seq (:eval opts)) (not is-e) (not is--)) "-"
               filed filed)
        [file args] (if file
                      [file args]
                      (if (and (not is--)
                            (seq args)
                            (not (re-find #"^-." (first args))))
                        [(first args) (rest args)]
                        [nil args]))
        file (or file
               (and (not (seq (:eval opts))) (or (:load opts) (:compile opts)) "-"))
        opts (if file (assoc opts :file file) opts)
        opts (build/resolve-options opts)
        args (if filed (rest args) args)
        args (vec args)
        error (or error
                (when (some opts [:install :upgrade :install-m2])
                  (or (validate-opts opts)
                      (when (or file (seq args))
                        "Installation commands do not accept file arguments."))))]
    (when (env "YS_SHOW_OPTS")
      (println (yaml/generate-string{:opts opts :args args})))
    [opts args error errs help]))

(comment
  (take 2 (get-opts [".foo" "bar" "baz"]))
  (take 2 (get-opts [".foo"]))
  #__)

(defn -main [& argv]
  (engine/reset-env nil)
  (let [[opts args error errs help]
        (try (get-opts argv)
          (catch Exception e
            [{} [] (.getMessage e) nil nil]))
        out (:output opts)]
    (reset! engine/opts opts)
    (if (and out (not (:compile opts)) (not error) (empty? errs))
      (with-open [out (io/writer out)]
        (binding [*out* out]
          (do-main opts args help error errs)))
      (do-main opts args help error errs))))

(comment
  )
