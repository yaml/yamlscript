;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.global namespace owns the mutable runtime state used by the YS
;; standard library. It is portable Clojure with no compiler or SCI
;; dependencies, so it works under the ys runtime, babashka, and JVM Clojure.
;; The ys runtime redirects the hook atoms below at its SCI counterparts.

(ns yamlscript.global)

(def stream-anchors_ (atom {}))
(def doc-anchors_ (atom {}))
(def stream-values (atom []))
(def opts (atom {}))

;; The YS major version selected by the first ys tag of the stream being
;; compiled (0 for !ys-0, 1 for !ys-1), or nil before a tag is seen.
(def stream-version (atom nil))

;; The umbrella namespace (ys.v0 or ys.v1) whose init set up this
;; process, for the portable Clojure runtimes; nil under the ys runtime.
(def umbrella (atom nil))

;; The config map of that umbrella's major version (see
;; yamlscript.manifest/config); nil before any init.
(def manifest (atom nil))

;; Runtime variables. Under the ys runtime these are shadowed by SCI dynamic
;; vars of the same names; under plain Clojure runtimes ys.v0/init binds them.
(def ^:dynamic _ nil)
(def ^:dynamic ARGS [])
(def ^:dynamic ARGV [])
(def ^:dynamic CWD nil)
(def ^:dynamic DIR nil)
(def ^:dynamic ENV nil)
(def ^:dynamic FILE nil)
(def ^:dynamic INC [])
(def ^:dynamic PUN nil)
(def ^:dynamic RUN {})
(def ^:dynamic VERSION nil)

(def env {})

(def input-hook
  (atom (fn [] *in*)))
(def output-hook
  (atom (fn [] *out*)))
(def error-hook
  (atom (fn [] *err*)))

(defn current-input []
  (@input-hook))

(defn current-output []
  (@output-hook))

(defn current-error []
  (@error-hook))

(defn update-env
  "Update env in the current context."
  [m]
  (let [m (reduce-kv
            (fn [m k v] (if v (assoc m k v) (dissoc m k)))
            env m)]
    (alter-var-root #'env (constantly m))))

(defn reset-env
  "Reset env to its initial state."
  [m]
  (let [m (or m (into {} (System/getenv)))]
    (alter-var-root #'env (constantly m))))

(defn- default-set-underscore [v]
  (alter-var-root #'_ (constantly v)))

(defn- environ-updater [m]
  (fn [env]
    (if (empty? m)
      (reduce dissoc env (keys env))
      (reduce-kv
        (fn [env k v]
          (if v
            (assoc env k v)
            (dissoc env k)))
        env m))))

(defn- default-update-environ [m]
  (alter-var-root #'ENV (environ-updater m)))

;; The ys runtime resets these hooks to SCI-aware implementations.
(def underscore-hook (atom default-set-underscore))
(def environ-hook (atom default-update-environ))

(defn set-underscore
  "Set underscore in the current context."
  [v]
  (@underscore-hook v))

(defn update-environ
  "Update environ in the current context."
  [m]
  (@environ-hook m))

(defn make-environ-updater
  "Build the ENV update fn for a given map. Used by runtime hooks."
  [m]
  (environ-updater m))

(comment
  )
