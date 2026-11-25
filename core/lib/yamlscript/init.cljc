;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.init namespace holds the runtime setup shared by the ys.v0 and
;; ys.v1 umbrella namespaces. Code compiled by `ys -T clj` (and the other
;; code targets) starts with one of:
;;
;;   (ns main (:require ys.v0))    (ns main (:require ys.v1))
;;   (ys.v0/init)                  (ys.v1/init)
;;
;; and each umbrella's init calls (yamlscript.init/init config VERSION opts)
;; with the config map of its major version (see yamlscript.v0.manifest and
;; yamlscript.v1.manifest). init refers the YS standard library into the
;; calling namespace (silently replacing any clojure.core mappings, so no
;; replace warnings), installs the YS runtime functions, adds the automatic
;; aliases and binds the YS runtime variables. Nothing in here is version
;; specific; the configs and the umbrellas carry the differences.
;;
;; The standard library lives in yamlscript.* with thin ys.v0.* and ys.v1.*
;; layers on top (see yamlscript.layer). Each umbrella requires its own
;; layers and init refers from them, so user code and user visible
;; names only ever mention the layers.
;;
;; Under the SCI ys runtime the umbrellas are shadowed by no-op stubs.
;; Under the Glojure ys runtime init detects the native runtime and is a
;; no-op, so the same compiled code runs identically in both.
;;
;; Namespaces some runtimes lack (see manifest/optional-nses) load via
;; guarded requires.

(ns yamlscript.init
  (:require
   [clojure.string :as str]
   [yamlscript.common :as common]
   [yamlscript.global :as global]
   [yamlscript.manifest :as manifest]
   [yamlscript.re :as re]
   [yamlscript.util :as util]))

(defn require-optional
  "Load what this runtime can provide of the config's optional layers
  (see manifest/optional-nses). The umbrellas call this at load time."
  [config]
  (doseq [ns-sym (:optional-nses config)]
    (util/catching (require ns-sym) nil)))

(defn- refer-exports
  "Refer every export of the config into the target namespace. Symbols
  are ns-unmapped first so clojure.core shadows replace silently. (Needs
  glojure newer than 0.6.8, where ns-unmap was broken.)"
  [target config]
  (doseq [sym (manifest/exported-syms (:refers config))]
    (ns-unmap target sym))
  (doseq [sym (:hidden-core config)]
    (ns-unmap target sym))
  (doseq [[ns-sym syms] (:refers config)]
    (when (find-ns ns-sym)
      (if (= :all syms)
        (refer ns-sym)
        (refer ns-sym :only (vec syms)))))
  ;; The YS runtime overrides clojure.core load and use with YS versions.
  (doseq [sym (:runtime-overrides config)]
    (ns-unmap target sym))
  (refer (:ys-ns config)
    :only '[load-file use] :rename '{load-file load}))

(defn- refer-runtime-vars [target config]
  (doseq [sym (:runtime-vars config)]
    (ns-unmap target sym))
  (refer 'yamlscript.global :only (vec (:runtime-vars config))))

(defn- refer-auto-aliases
  "Add the config's automatic aliases to the target namespace. An alias
  the namespace already has is kept, so init stays idempotent."
  [target config]
  (doseq [[alias-sym ns-sym] (:auto-aliases config)
          :when (and (find-ns ns-sym)
                  (not (contains? (ns-aliases target) alias-sym)))]
    (alias alias-sym ns-sym)))

(defn- coerce-args
  "Coerce command line arguments the way the ys runtime does."
  [args]
  (vec
    (map #(cond
            (re-matches re/xnum %1)
            (read-string (str/replace %1 #"^([-+]?)0o"
                           (str "$1" "0")))
            ,
            (re-matches re/keyw %1)
            (keyword (subs %1 1))
            :else %1)
      args)))

(defn- normalize-os [os-name]
  (let [os-name (str/lower-case (or os-name ""))]
    (cond
      (str/includes? os-name "linux") "linux"
      (str/includes? os-name "mac") "macos"
      (str/includes? os-name "windows") "windows"
      :else "unknown")))

(defn- normalize-arch [arch]
  (let [arch (str/lower-case (or arch ""))]
    (case arch
      ("amd64" "x86_64") "x86_64"
      ("aarch64" "arm64") "aarch64"
      (if (seq arch) arch "unknown"))))

(defn- get-hostname []
  (or
    #?(:glj nil
       :default
       (util/catching
         (not-empty (.getHostName (java.net.InetAddress/getLocalHost)))
         nil))
    (not-empty (System/getenv "HOSTNAME"))
    (not-empty (System/getenv "COMPUTERNAME"))))

(defn- get-runtime-info [version]
  {:args (util/catching (common/get-cmd-args) [])
   :arch (normalize-arch (System/getProperty "os.arch"))
   :bin (util/catching (common/get-cmd-bin) nil)
   :hostname (get-hostname)
   :os (normalize-os (System/getProperty "os.name"))
   :pid (util/catching (common/get-cmd-pid) nil)
   :versions {:clojure #?(:glj (str "glojure " *glojure-version*)
                          :default (clojure-version))
              :yamlscript version}
   :yspath (util/catching (common/get-cmd-path) nil)})

(defn- set-var! [v value]
  (alter-var-root v (constantly value)))

(defn- bind-runtime-vars [version]
  (let [file (if (and *file* (not= *file* "NO_SOURCE_PATH"))
               (common/abspath *file*)
               (common/abspath "NO-NAME"))
        argv (vec (or *command-line-args* []))]
    (set-var! #'global/ARGS (coerce-args argv))
    (set-var! #'global/ARGV argv)
    (set-var! #'global/CWD (common/cwd))
    (set-var! #'global/DIR (common/dirname file))
    (set-var! #'global/ENV (into {} (System/getenv)))
    (set-var! #'global/FILE file)
    (set-var! #'global/INC (common/get-yspath file))
    (set-var! #'global/RUN (get-runtime-info version))
    (set-var! #'global/VERSION version)
    (global/reset-env nil)))

(defn init
  "Set up the calling namespace to run YS compiled code. The umbrella
  namespace (ys.v0 or ys.v1) passes the config map of its major version,
  its VERSION and the opts given to its init; opts :v is the version of
  the ys that compiled the code, which only warns on a mismatch."
  [config version opts]
  (when-not (find-ns 'yamlscript.glojure-runtime)
    (let [target *ns*]
      (reset! global/manifest config)
      (reset! global/umbrella (:umbrella config))
      (refer-exports target config)
      (refer-runtime-vars target config)
      (refer-auto-aliases target config)
      (bind-runtime-vars version)
      (when-let [v (:v opts)]
        (when (not= v version)
          (binding [*out* *err*]
            (println (str "WARNING: code compiled by ys " v
                       " running with " (:umbrella config) " "
                       version)))))))
  nil)

(comment
  )
