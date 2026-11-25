;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v0.debug namespace is the YS v0 layer over yamlscript.debug.
;; See yamlscript.layer. Definitions that differ in v0 go below inherit!.

(ns ys.v0.debug
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.debug]))

(layer/inherit! 'ys.v0.debug 'yamlscript.debug)
