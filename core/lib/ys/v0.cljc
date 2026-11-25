;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v0 namespace makes code compiled by `ys -T clj` (and the other
;; code targets) runnable by plain Clojure runtimes like babashka, JVM
;; Clojure, jolt and glojure. Compiled v0 programs start with:
;;
;;   (ns main (:require ys.v0))
;;   (ys.v0/init)
;;
;; The setup itself lives in yamlscript.init, shared with ys.v1; this
;; namespace adds the v0 version, the v0 manifest (the runtime surface,
;; see yamlscript.v0.manifest) and requires the ys.v0.* layers (see
;; yamlscript.layer).

(ns ys.v0
  (:require
   [yamlscript.init :as base]
   [yamlscript.v0.manifest :as manifest]
   [ys.v0.clj]
   [ys.v0.csv]
   [ys.v0.debug]
   [ys.v0.dwim]
   [ys.v0.ext]
   [ys.v0.http]
   [ys.v0.io]
   [ys.v0.ipc]
   [ys.v0.json]
   [ys.v0.pods]
   [ys.v0.pprint]
   [ys.v0.std]
   [ys.v0.util]
   [ys.v0.yaml]
   [ys.v0.ys]))

;; The layers some runtimes cannot load (fs, taptest):
(base/require-optional manifest/config)

(def VERSION "0.3.7")

(defn init
  "Set up the calling namespace to run YS v0 compiled code."
  ([] (init nil))
  ([opts] (base/init manifest/config VERSION opts)))

(comment
  )
