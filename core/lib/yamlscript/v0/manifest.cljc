;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The runtime surface of YS v0: what ys.v0/init refers into user code,
;; the public modules, the umbrella import and the automatic aliases.
;; It is the shared yamlscript.manifest data rewritten to the ys.v0.*
;; layers, with no v0 specific edits.

(ns yamlscript.v0.manifest
  (:require [yamlscript.manifest :as base]))

(def config
  (base/defaults 0))

(comment
  )
