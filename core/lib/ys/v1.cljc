;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v1 namespace makes code compiled by a v1 `ys -T clj` (and the
;; other code targets) runnable by plain Clojure runtimes like babashka,
;; JVM Clojure, jolt and glojure. Compiled v1 programs start with:
;;
;;   (ns main (:require ys.v1))
;;   (ys.v1/init)
;;
;; The setup itself lives in yamlscript.init, shared with ys.v0; this
;; namespace adds the v1 version, the v1 manifest (the runtime surface,
;; see yamlscript.v1.manifest, where the v1 differences land) and
;; requires the ys.v1.* layers (see yamlscript.layer).

(ns ys.v1
  (:require
   [yamlscript.init :as base]
   [yamlscript.v1.manifest :as manifest]
   [ys.v1.clj]
   [ys.v1.csv]
   [ys.v1.debug]
   [ys.v1.dwim]
   [ys.v1.ext]
   [ys.v1.http]
   [ys.v1.io]
   [ys.v1.ipc]
   [ys.v1.json]
   [ys.v1.pods]
   [ys.v1.pprint]
   [ys.v1.std]
   [ys.v1.util]
   [ys.v1.yaml]
   [ys.v1.ys]))

;; The layers some runtimes cannot load (fs, taptest):
(base/require-optional manifest/config)

(def VERSION "1.0.0-alpha.1")

(defn init
  "Set up the calling namespace to run YS v1 compiled code."
  ([] (init nil))
  ([opts] (base/init manifest/config VERSION opts)))

(comment
  )
