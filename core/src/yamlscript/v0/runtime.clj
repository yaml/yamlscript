;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The SCI engine's config for YS v0: the portable surface from
;; yamlscript.v0.manifest plus the SCI only namespaces that v0 user code
;; reaches without a use. yamlscript.runtime builds one SCI context per
;; major version from these configs.

(ns yamlscript.v0.runtime
  (:require
   [babashka.pods]
   [babashka.pods.sci]
   [java-time.api]
   [sci.core :as sci]
   [yamlscript.v0.manifest :as manifest]))

(def babashka-pods-ns
  (sci/copy-ns babashka.pods (sci/create-ns 'babashka.pods)))
(def babashka-pods-sci-ns
  (sci/copy-ns babashka.pods.sci (sci/create-ns 'babashka.pods.sci)))
(def java-time-namespace
  (sci/copy-ns java-time.api (sci/create-ns 'java-time.api)))

;; SCI namespaces of the v0 context beyond the shared ones:
(def namespaces
  {'babashka.pods babashka-pods-ns
   'babashka.pods.sci babashka-pods-sci-ns
   'java-time java-time-namespace})

;; Namespace symbols that name another namespace of the context:
(def aliases
  '{core clojure.core})

(def config
  {:major 0
   :manifest manifest/config
   :namespaces namespaces
   :aliases aliases
   ;; The umbrella import that `ys -e` code starts with:
   :auto-use 'v0})

(comment
  )
