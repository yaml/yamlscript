;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.ys namespace is the standard library's bridge to the YS
;; compiler and runtime. Under the ys runtime the real implementations are
;; installed into the hooks below. Under plain Clojure runtimes (babashka,
;; JVM Clojure) the compiler-dependent functions die with a clear message,
;; while the portable ones use plain Clojure implementations.

(ns yamlscript.ys
  (:require
   [clojure.string :as str]
   [yamlscript.common :refer [get-yspath]]
   [yamlscript.global :as global]
   [yamlscript.manifest :as manifest]
   [yamlscript.imports :as imports]
   [yamlscript.re :as re]
   [yamlscript.util :as util])
  (:refer-clojure
   :exclude [compile
             eval
             load-file
             use]))

(def hooks
  "Implementation hooks installed by the ys runtime."
  (atom {}))

(defn- layered
  "Rewrite yamlscript.* names to the layers of the umbrella that init set
  up (ys.v0 or ys.v1); unchanged before any init."
  [form]
  (manifest/layered @global/umbrella form))

(defn configured-modules []
  (when-let [value (System/getenv "YS_MODULES")]
    (into #{}
      (map #(if (str/starts-with? %1 "ys.")
              (symbol %1)
              (symbol (str "ys." %1))))
      (remove str/blank? (str/split value #"[,\s]+")))))

(defn check-module-access! [module]
  (when-let [allowed (configured-modules)]
    (when-not (allowed module)
      (util/die (str module " is disabled by YS_MODULES")))))

(defn- hook [key & args]
  (if-let [f (get @hooks key)]
    (apply f args)
    (util/die
      (str "ys/" (name key) " requires the ys runtime "
        "(not available in this Clojure runtime)"))))

(defn compile [code]
  (hook :compile code))

(defn eval
  ([ys-code] (hook :eval ys-code))
  ([ys-code file stream-mode] (hook :eval ys-code file stream-mode)))

(defn eval-stream [ys-code]
  (hook :eval-stream ys-code))

(defn load-file [ys-file]
  (check-module-access! 'ys.fs)
  (hook :load-file ys-file))

(defn load-url [url]
  (check-module-access! 'ys.http)
  (hook :load-url url))

(defn- default-load-pod [args]
  (let [load-pod (requiring-resolve 'babashka.pods/load-pod)]
    (apply load-pod args)))

(defn load-pod [& args]
  (check-module-access! 'ys.pods)
  (if-let [f (get @hooks :load-pod)]
    (f args)
    (default-load-pod args)))

(defn unload-pods []
  (check-module-access! 'ys.pods)
  (when-let [f (get @hooks :unload-pods)]
    (f)))

(defn- default-def-vars [ns m force]
  (let [ns (condf ns
             #(instance? clojure.lang.Namespace %1) ns
             string? (create-ns (symbol ns))
             symbol? (create-ns ns)
             (util/die (str "Invalid namespace for set-vars: '" ns "'")))]
    (reduce-kv
      (fn [_ k v]
        (let [key (condf k
                    string? k
                    keyword? (name k)
                    symbol? (name k)
                    (util/die (str "Invalid key for set-vars: '" k "'")))
              key (str/replace key #"_" "-")
              _ (when-not (re-matches re/symw key)
                  (util/die (str "Invalid key for set-vars: '" key "'")))
              key (symbol key)]
          (when (and (not force)
                  (ns-resolve ns key))
            (util/die
              (str "Variable '" key
                "' already defined in namespace '" (ns-name ns) "'")))
          (intern ns key v)))
      nil m)
    nil))

(defn +def-vars
  ([ns m]
   (+def-vars ns m false))
  ([ns m force]
   (let [m (dissoc m "_" '_)]
     (if-let [f (get @hooks :+def-vars)]
       (f ns m force)
       (default-def-vars ns m force)))))

(defmacro def-vars-from-map [ns m]
  `(let [[m# ns#] (if (~m "+")
                    [(dissoc ~m "+") (symbol (~m "+"))]
                    [~m ~ns])]
     (+def-vars ns# m#)))

(def source-options #{:path :file :url :from})
(def selection-options #{:as :get :all :none :not})
(def use-options (into source-options selection-options))

(defn- use-option-value [option args pred description]
  (let [value (second args)]
    (when-not (and value (pred value))
      (util/die (str "Invalid 'use' option '" option
                  "': expected " description)))
    value))

(defn- use-option-symbols [option args]
  (let [[symbols more] (split-with (complement keyword?) (rest args))]
    (when-not (and (seq symbols) (every? symbol? symbols))
      (util/die (str "Invalid 'use' option '" option
                  "': expected at least one symbol")))
    [symbols more]))

(defn- validate-use-options [options]
  (when (and (:none options) (some options [:get :all :not]))
    (util/die "Invalid 'use' options: ':none' cannot be combined with "
      "':get', ':all', or ':not'"))
  (when (and (:get options) (:all options))
    (util/die "Invalid 'use' options: ':get' cannot be combined with ':all'"))
  (when (and (:get options) (:not options))
    (util/die "Invalid 'use' options: ':get' cannot be combined with ':not'"))
  options)

(defn- parse-use-args [args]
  (loop [args (seq args) options {}]
    (if-not args
      (validate-use-options options)
      (let [option (first args)]
        (when-not (and (keyword? option) (use-options option))
          (util/die (str "Invalid 'use' option '" option "'")))
        (when (contains? options option)
          (util/die (str "Duplicate 'use' option '" option "'")))
        (cond
          (source-options option)
          (let [value (use-option-value option args string? "one string")]
            (when-let [[source] (:source options)]
              (util/die (str "Invalid 'use' option '" option
                          "': source option '" source "' is already set")))
            (recur (nnext args) (assoc options :source [option value])))

          (= option :as)
          (let [alias (use-option-value
                        option args
                        #(and (symbol? %1) (nil? (namespace %1)))
                        "one symbol")]
            (recur (nnext args) (assoc options option alias)))

          (some #{option} [:get :not])
          (let [[symbols more] (use-option-symbols option args)]
            (when (and (= option :not) (some namespace symbols))
              (util/die
                "Invalid 'use' option ':not': expected plain symbols"))
            (recur (seq more) (assoc options option (vec symbols))))

          :else
          (recur (next args) (assoc options option true)))))))

(defn- resolve-bb-add-classpath []
  (try
    (clojure.core/require 'babashka.classpath)
    (resolve 'babashka.classpath/add-classpath)
    (catch Throwable _ nil)))

(defn- add-jvm-load-path [path]
  (try
    (clojure.core/eval
      (read-string
        (str
          "(let [thread (Thread/currentThread) "
          "loader (clojure.lang.DynamicClassLoader. "
          "(.getContextClassLoader thread)) "
          "file (java.io.File. " (pr-str path) ")] "
          "(.addURL loader (.toURL (.toURI file))) "
          "(.setContextClassLoader thread loader))")))
    true
    (catch Throwable _ false)))

(defn- add-load-paths [paths]
  (let [add-load-path (resolve 'add-load-path)
        add-classpath (when-not add-load-path
                        (resolve-bb-add-classpath))]
    (doseq [path paths]
      (cond
        add-load-path (add-load-path path)
        add-classpath (add-classpath path)
        (add-jvm-load-path path) nil
        :else
        (util/die "This Clojure runtime cannot load modules from paths")))))

(defn- resolve-require-deps []
  (try
    (clojure.core/require 'clojurestar.deps)
    (resolve 'clojurestar.deps/require-deps*)
    (catch Throwable error
      (if (some resolve
            '[*glojure-version* *jolt-version* *gobb-version*])
        (throw error)
        nil))))

(defn- load-required-namespace [require-deps options coordinate]
  (let [loader-name (gensym "ys-use-loader-")
        loader-ns (create-ns loader-name)
        loader-alias (gensym "module-")]
    (try
      (binding [*ns* loader-ns]
        (require-deps options [coordinate :as loader-alias]))
      (if-let [loaded-ns (get (ns-aliases loader-ns) loader-alias)]
        (ns-name loaded-ns)
        (util/die
          (str "Unable to determine dependency namespace for '"
            coordinate "'")))
      (finally
        (remove-ns loader-name)))))

(defn- coordinate-namespace [module coordinate]
  (if-let [[_ namespace-name]
           (re-matches #"mvn:[^/@]+/[^/@]+@[^/]+/([^/]+)" coordinate)]
    (symbol namespace-name)
    module))

(defn- load-classpath-dependency [module coordinate]
  (let [module (coordinate-namespace module coordinate)]
    (try
      (clojure.core/require module)
      module
      (catch Throwable _
        (util/die
          (str "Portable 'use :from' cannot acquire dependencies in this "
            "runtime; put namespace '" module "' on the classpath"))))))

(defn- load-portable-module [target module options]
  (check-module-access! module)
  (let [[kind spec] (or (:source options) [:yspath (get-yspath *file*)])]
    (if-let [host-namespace
             (and (= kind :yspath) (get (layered manifest/modules) module))]
      (do
        (binding [*ns* target]
          (clojure.core/require host-namespace)
          (when-not (and (:preserve-aliases options)
                      (contains? (ns-aliases target) module))
            (clojure.core/alias module host-namespace)))
        host-namespace)
      (let [loaded-module
            (case kind
              :yspath
              (do
                (add-load-paths spec)
                (clojure.core/require module)
                module)

              :path
              (do
                (add-load-paths [spec])
                (clojure.core/require module)
                module)

              :file
              (do
                (when (str/ends-with? spec ".ys")
                  (util/die
                    "Portable 'use :file' does not support .ys files"))
                (when-not (or (str/ends-with? spec ".clj")
                            (str/ends-with? spec ".cljc"))
                  (util/die
                    (str "Invalid 'use' option ':file': expected a .clj or "
                      ".cljc file")))
                (clojure.core/load-file spec)
                module)

              :url
              (do
                (when-not (str/starts-with? spec "https://")
                  (util/die
                    "Invalid 'use' option ':url': expected an HTTPS URL"))
                (load-string (slurp spec))
                module)

              :from
              (let [dependency-options
                    (cond-> {}
                      (get global/ENV "YS_MAVEN_REPOSITORY")
                      (assoc :mvn/local-repo
                        (get global/ENV "YS_MAVEN_REPOSITORY"))

                      (get global/ENV "YS_GITLIBS_DIR")
                      (assoc :gitlibs/dir
                        (get global/ENV "YS_GITLIBS_DIR")))]
                (if-let [require-deps (resolve-require-deps)]
                  (load-required-namespace
                    require-deps dependency-options spec)
                  (load-classpath-dependency module spec))))
            module
            (cond
              (not= kind :from) module
              (imports/short-module? module) loaded-module
              (= loaded-module module) module
              :else
              (util/die
                (str "Dependency namespace '" loaded-module
                  "' does not match use module '" module "'")))]
        (when-not (find-ns module)
          (util/die (str "Namespace not found: " module)))
        module))))

(defn- select-portable-vars [module options]
  (when-let [alias (:as options)]
    (clojure.core/alias alias module))
  (when-let [symbols (:get options)]
    (let [only (mapv #(if (namespace %1)
                        (symbol (namespace %1))
                        %1)
                 symbols)
          rename (into {}
                   (keep #(when-let [old (namespace %1)]
                            [(symbol old) (symbol (name %1))]))
                   symbols)]
      (refer module :only only :rename rename)))
  (when (or (:all options) (:not options))
    (refer module :exclude (vec (:not options)))))

(defn- selects-vars? [options]
  (some options [:get :all :none :not]))

(defn- clear-portable-std [target]
  (let [stds #{'yamlscript.std (layered 'yamlscript.std)}]
    (doseq [[sym var] (ns-refers target)
            :when (stds (some-> var meta :ns ns-name))]
      (ns-unmap target sym))))

(defn normalize-use-forms [forms]
  (imports/normalize-use-forms forms (layered manifest/modules)))

(defn- portable-use [ns forms]
  (when-not (seq forms)
    (util/die "use requires at least one form"))
  (doseq [form forms]
    (if-let [major (manifest/umbrella-major (first form))]
      (let [config (manifest/config major)]
        (when-let [imports (seq (imports/umbrella-imports
            (into #{} (filter #(find-ns (get (:modules config) %1))
                        (:umbrella-modules config)))
            (ns-aliases ns) (configured-modules)))]
          (portable-use ns imports)))
      (let [module (first form)
            options (assoc
                      (imports/with-short-from-alias
                        module (parse-use-args (rest form)))
                      :preserve-aliases (:umbrella (meta form)))
            loaded-module (load-portable-module ns module options)]
        (binding [*ns* ns]
          (when (and (= module 'ys.std) (selects-vars? options))
            (clear-portable-std ns))
          (select-portable-vars loaded-module options)))))
  nil)

(defn +use [ns forms]
  (let [forms (normalize-use-forms forms)]
    (if-let [f (get @hooks :+use)]
      (f ns forms)
      (portable-use ns forms))))

(defmacro use [& forms]
  `(+use *ns* '~forms))

(comment
  )
