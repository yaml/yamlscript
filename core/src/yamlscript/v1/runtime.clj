;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The SCI engine's config for YS v1: the portable surface from
;; yamlscript.v1.manifest plus the SCI only namespaces that v1 user code
;; reaches without a use. Every v1 difference in the SCI context is an
;; edit here, so that yamlscript.runtime stays version neutral.

(ns yamlscript.v1.runtime
  (:require
   [yamlscript.v1.manifest :as manifest]))

(def config
  {:major 1
   :manifest manifest/config
   ;; v1 exposes no third party namespaces (babashka.pods, java-time...)
   ;; to user code. Fully qualified clojure.* names still resolve.
   :namespaces {}
   ;; The automatic aliases, from the portable manifest (core):
   :aliases (:auto-aliases manifest/config)
   ;; The umbrella import that `ys -e` code starts with:
   :auto-use 'v1})

(comment
  )
