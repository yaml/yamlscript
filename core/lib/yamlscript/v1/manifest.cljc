;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The runtime surface of YS v1: what ys.v1/init refers into user code,
;; the public modules, the umbrella import and the automatic aliases.
;; It is the shared yamlscript.manifest data rewritten to the ys.v1.*
;; layers. Every v1 difference is an edit of that map here, so that the
;; engines stay version neutral.

(ns yamlscript.v1.manifest
  (:require [yamlscript.manifest :as base]))

;; What v1 changes from the shared defaults:
;;
;; - The umbrella import (`use: v1`, automatic for `ys -e` code) aliases
;;   only std, str and math. Every other public module (json, yaml, fs,
;;   io, http, ipc, cli, csv, pods, pprint, set, walk, taptest...) needs
;;   its own use.
;; - Every user namespace starts with the `core` alias for clojure.core.
(def config
  (assoc (base/defaults 1)
    :umbrella-modules '#{ys.std ys.str ys.math}
    :auto-aliases '{core clojure.core}))

(comment
  )
