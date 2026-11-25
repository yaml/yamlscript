;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.bridge
  (:require
   [yamlscript.imports :as imports]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [sci.core :as sci]
   [sci.ctx-store :as sci-store]
   [yamlscript.common :refer [abspath dirname]]
   [yamlscript.manifest :as manifest]
   [yamlscript.compiler]
   [yamlscript.externals :as externals]
   [yamlscript.engine :as engine]
   [yamlscript.lex :as re]
   [yamlscript.util :as util]
   [yamlscript.version :as version]
   [yamlscript.ys])
  (:refer-clojure
   :exclude [compile
             eval
             load-file
             use]))

(defn compile [code]
  (yamlscript.compiler/compile code))

(defn +def-vars
  ([ns m]
   (+def-vars ns m false))
  ([ns m force]
   (let [m (dissoc m "_" '_)
         ns
         (condf ns
           #(= (type %1) clojure.lang.Namespace) ns
           #(= (type %1) sci.lang.Namespace) ns
           string? (engine/create-ns (symbol ns))
           symbol? (engine/create-ns ns)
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
                   (engine/resolve key))
             (util/die
               (str "Variable '" key
                 "' already defined in namespace '" (engine/ns-name ns) "'")))
           (engine/intern ns key v)))
       nil m)
     nil)))

(defmacro def-vars-from-map [ns m]
  `(let [[m# ns#] (if (~m "+")
                    [(dissoc ~m "+") (symbol (~m "+"))]
                    [~m ~ns])]
     (yamlscript.ys/+def-vars ns# m#)))

(defn eval
  ([ys-code] (yamlscript.bridge/eval ys-code "EVAL" false))
  ([ys-code file stream-mode]
   (let [stream @engine/stream-values
         _ (reset! engine/stream-values [])
         clj-code (yamlscript.bridge/compile ys-code)
         value (sci/binding
                [sci/in *in*
                 sci/out *out*
                 sci/err *err*
                 sci/file file
                 engine/FILE file]
                 (sci/eval-string+ @engine/sci-ctx clj-code))
         value (if stream-mode
                 @engine/stream-values
                 (:val value))
         _ (reset! engine/stream-values stream)]
     value)))

(defn eval-stream [ys-code]
  (yamlscript.bridge/eval ys-code "EVAL" true))

(defn load-file [ys-file]
  (yamlscript.ys/check-module-access! 'ys.fs)
  (let [ys-file (abspath ys-file (dirname @sci/file))]
    (if (.exists (io/as-file ys-file))
      (externals/load-file-ys ys-file)
      (die (str "File not found: " ys-file)))))

(defn load-pod [& args]
  (yamlscript.ys/check-module-access! 'ys.pods)
  (externals/load-pod args))

(defn unload-pods []
  (yamlscript.ys/check-module-access! 'ys.pods)
  (externals/unload-pods))

(defn +use [ns forms]
  (when (not (seq forms))
    (die "use requires at least one form"))
  (reduce (fn [_ form]
            (let [module (first form)
                  args (rest form)]
              (if-let [major (manifest/umbrella-major module)]
                (let [_ (when-not (some #{major} version/supported-majors)
                          (util/die (str "v" major
                                      " is not supported by this ys")))
                      config (manifest/config major)
                      ctx (try (sci-store/get-ctx)
                            (catch Throwable _ @engine/sci-ctx))
                      aliases (:val (sci/eval-string+ ctx
                                      "(ns-aliases *ns*)" {:ns ns}))]
                  (when-let [imports (seq (imports/umbrella-imports
                                           (:umbrella-modules config)
                                           aliases
                                           (yamlscript.ys/configured-modules)))]
                    (+use ns imports)))
                (externals/use-module ns module args))))
    nil forms)
  nil)

(defmacro use [& forms]
  `(yamlscript.ys/+use *ns* '~forms))

;; Give the portable ys.v0 stdlib the real compiler-backed implementations.
(reset! yamlscript.ys/hooks
  {:compile compile
   :eval eval
   :eval-stream eval-stream
   :load-file load-file
   :load-url (fn [url] (externals/load-url nil url))
   :load-pod (fn [args] (externals/load-pod args))
   :unload-pods externals/unload-pods
   :+use +use
   :+def-vars +def-vars})

(comment
  )
